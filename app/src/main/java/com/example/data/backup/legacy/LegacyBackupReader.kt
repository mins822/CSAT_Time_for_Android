package com.example.data.backup.legacy

import com.example.data.backup.BackupFormatConstants
import com.example.data.backup.BackupIntegrityStatus
import com.example.data.backup.BackupManifest
import com.example.data.backup.BackupManifestDomainEntry
import com.example.data.backup.BackupManifestFileEntry
import com.example.data.backup.BackupWarning
import com.example.data.backup.BackupZip
import com.example.data.backup.DomainEnvelope
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.domains.AppSettingsDomain
import com.example.data.backup.domains.MaterialsDomain
import com.example.data.backup.domains.MigrationQuarantineDomain
import com.example.data.backup.domains.PlannerDayDomain
import com.example.data.backup.domains.PlannerWeekDomain
import com.example.data.backup.domains.PlannerYearDomain
import com.example.data.backup.domains.ReservationGroupsDomain
import com.example.data.backup.domains.ReservationsDomain
import com.example.data.backup.domains.SoundLibraryDomain
import com.example.data.backup.domains.StudyPlansDomain
import com.example.data.backup.domains.StudyRecordsDomain
import com.example.data.backup.domains.SubjectsDomain
import com.example.data.backup.domains.TimerSettingsDomain
import com.example.data.backup.settings.SettingsKeyRegistry
import com.example.data.backup.stringOrNull
import com.example.data.repository.AppSettingsRepository
import com.example.ui.screens.timer.CsatTimerViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import java.util.Locale

/**
 * 구버전(v1~v3) 백업 ZIP을 읽기 전용으로 변환해 v4 가상 매니페스트 + 도메인 봉투로 제공하는 어댑터 (O-1).
 *
 * - 내보내기는 오직 v4 형식만 생성합니다.
 * - `csv/`, `snapshot/app.db`, `README.txt`, 내장 음원, 이미지 파일(`imageUri`)은 모두 무시합니다.
 */
object LegacyBackupReader {

    data class LegacyArchive(
        val manifest: BackupManifest,
        val envelopes: Map<String, DomainEnvelope>,
        val audioEntryMap: Map<String, String>,
        val integrityStatus: BackupIntegrityStatus,
        val integrityIssues: List<String>
    )

    private val NON_AUDIO_EXTENSIONS = setOf(
        "json", "txt", "csv", "db", "sqlite", "sqlite3", "db-wal", "db-shm", "wal", "shm",
        "png", "jpg", "jpeg", "webp", "gif", "bmp"
    )

    private val LEGACY_JSON_NAMES = setOf(
        "alarms_backup.json", "alarms.json", "settings_backup.json", "settings.json", "backup.json"
    )

    fun isLegacyArchive(handle: BackupZip.ArchiveHandle): Boolean {
        return handle.entryNames.any { path ->
            val fileName = path.substringAfterLast('/')
            fileName in LEGACY_JSON_NAMES || (path.startsWith("data/") && path.endsWith(".json"))
        }
    }

    fun read(handle: BackupZip.ArchiveHandle): LegacyArchive? {
        if (!isLegacyArchive(handle)) return null

        val legacyManifestObj = handle.readEntryBytes("manifest.json")?.let { bytes ->
            runCatching { JsonDataCodec.parseUtf8(bytes).takeIf { it.isJsonObject }?.asJsonObject }.getOrNull()
        }

        // 구버전 manifest 해시 검증 (존재할 경우)
        val issues = mutableListOf<String>()
        if (legacyManifestObj != null) {
            val filesObj = legacyManifestObj.getAsJsonObject("files")
            filesObj?.entrySet()?.forEach { (path, metaEl) ->
                if (!metaEl.isJsonObject) return@forEach
                val expectedHash = metaEl.asJsonObject.stringOrNull("sha256").orEmpty()
                if (expectedHash.isBlank()) return@forEach
                if (!handle.hasEntry(path)) {
                    issues.add("누락된 파일: $path")
                    return@forEach
                }
                val actualHash = handle.computeEntryHash(path)?.first.orEmpty()
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    issues.add("해시 불일치: $path")
                }
            }
        }

        val integrityStatus = when {
            legacyManifestObj == null -> BackupIntegrityStatus.NO_MANIFEST
            issues.isNotEmpty() -> BackupIntegrityStatus.HASH_MISMATCH_WARNING
            else -> BackupIntegrityStatus.VERIFIED
        }

        var alarmObj: JsonObject? = null
        var settingsObj: JsonObject? = null
        var legacyObj: JsonObject? = null
        val dataJson = linkedMapOf<String, JsonElement>()
        val audioEntryMap = linkedMapOf<String, String>()
        val usedAudioNames = linkedSetOf<String>()

        handle.entryNames.forEach { entryPath ->
            val lowerPath = entryPath.lowercase(Locale.ROOT)
            val fileName = entryPath.substringAfterLast('/')
            val lowerFile = fileName.lowercase(Locale.ROOT)
            val ext = lowerFile.substringAfterLast('.', "")

            when {
                lowerPath == "manifest.json" ||
                    lowerPath.startsWith("csv/") ||
                    lowerPath.startsWith("snapshot/") ||
                    lowerPath.startsWith("images/") ||
                    lowerFile == "readme.txt" -> return@forEach

                lowerFile == "alarms_backup.json" || lowerFile == "alarms.json" -> {
                    alarmObj = parseJsonObject(handle, entryPath)
                }

                lowerFile == "settings_backup.json" || lowerFile == "settings.json" -> {
                    settingsObj = parseJsonObject(handle, entryPath)
                }

                lowerFile == "backup.json" -> {
                    legacyObj = parseJsonObject(handle, entryPath)
                }

                lowerPath.startsWith("data/") && lowerPath.endsWith(".json") -> {
                    handle.readEntryBytes(entryPath)?.let { bytes ->
                        runCatching { JsonDataCodec.parseUtf8(bytes) }.getOrNull()?.let { el ->
                            dataJson[entryPath] = el
                        }
                    }
                }

                ext.isNotEmpty() && ext !in NON_AUDIO_EXTENSIONS && !lowerPath.startsWith("data/") && !lowerPath.startsWith("domains/") -> {
                    val clean = BackupZip.sanitizeFileName(fileName)
                    val unique = BackupZip.allocateUniqueEntryFileName(usedAudioNames, clean)
                    val virtualPath = "${BackupFormatConstants.FILES_AUDIO_DIR}$unique"
                    audioEntryMap[virtualPath] = entryPath
                }
            }
        }

        val exportedAt = legacyManifestObj?.stringOrNull("createdAtKst").orEmpty()
        val appVersion = legacyManifestObj?.stringOrNull("appVersion").orEmpty()
        val roomDbVersion = legacyManifestObj?.get("roomDbVersion")?.takeIf { !it.isJsonNull }?.let {
            runCatching { it.asInt }.getOrNull()
        } ?: 0
        val legacyVersion = legacyManifestObj?.get("backupFormatVersion")?.takeIf { !it.isJsonNull }?.let {
            runCatching { it.asInt }.getOrNull()
        } ?: 1

        val envelopes = linkedMapOf<String, DomainEnvelope>()
        val manifestDomains = linkedMapOf<String, BackupManifestDomainEntry>()
        val manifestFiles = linkedMapOf<String, BackupManifestFileEntry>()
        val warnings = mutableListOf<BackupWarning>()

        fun putDomain(domainId: String, count: Int, data: JsonElement) {
            val filePath = "${BackupFormatConstants.DOMAINS_DIR}$domainId.json"
            envelopes[domainId] = DomainEnvelope(
                format = BackupFormatConstants.DOMAIN_FORMAT,
                domain = domainId,
                domainSchema = 1,
                exportedAt = exportedAt,
                count = count,
                data = data
            )
            manifestDomains[domainId] = BackupManifestDomainEntry(
                schema = 1,
                count = count,
                file = filePath,
                sha256 = "",
                sizeBytes = 0L
            )
        }

        // 1. sound_library (사용자 추가 음원만 유지, 내장 음원 완전 제외)
        val rawSounds = mergeArrays(alarmObj?.get("customSounds"), legacyObj?.get("customSounds"))
        val filteredSounds = JsonArray()
        rawSounds.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val parsed = com.example.data.backup.domains.DomainRowParsers.parseCustomSound(obj) ?: return@forEach
            if (SoundLibraryDomain.isUserAdded(parsed)) {
                filteredSounds.add(obj)
            }
        }
        if (filteredSounds.size() > 0 || alarmObj != null || legacyObj != null) {
            putDomain(SoundLibraryDomain.ID, filteredSounds.size(), filteredSounds)
        }

        // 2. reservation_groups (imageUri = null)
        val groupsArr = mergeArrays(alarmObj?.get("groups"), legacyObj?.get("groups"))
        val cleanedGroups = JsonArray()
        groupsArr.forEach { el ->
            if (el.isJsonObject) {
                val copy = el.asJsonObject.deepCopy()
                copy.add("imageUri", com.google.gson.JsonNull.INSTANCE)
                cleanedGroups.add(copy)
            }
        }
        if (cleanedGroups.size() > 0 || alarmObj != null || legacyObj != null) {
            putDomain(ReservationGroupsDomain.ID, cleanedGroups.size(), cleanedGroups)
        }

        // 3. reservations (imageUri = null)
        val schedulesArr = mergeArrays(alarmObj?.get("schedules"), legacyObj?.get("schedules"))
        val cleanedSchedules = JsonArray()
        schedulesArr.forEach { el ->
            if (el.isJsonObject) {
                val copy = el.asJsonObject.deepCopy()
                copy.add("imageUri", com.google.gson.JsonNull.INSTANCE)
                cleanedSchedules.add(copy)
            }
        }
        if (cleanedSchedules.size() > 0 || alarmObj != null || legacyObj != null) {
            putDomain(ReservationsDomain.ID, cleanedSchedules.size(), cleanedSchedules)
        }

        // 4. 학습 도메인 (data/*.json)
        val subjectsArr = dataJson["data/subjects.json"]?.asArrayOrEmpty()
        val chaptersArr = dataJson["data/chapters.json"]?.asArrayOrEmpty()
        val goalsArr = dataJson["data/goals.json"]?.asArrayOrEmpty()
        val progressArr = dataJson["data/chapter_progress.json"]?.asArrayOrEmpty()
        if (hasAnyKey(dataJson, "data/subjects.json", "data/chapters.json", "data/goals.json", "data/chapter_progress.json")) {
            val obj = JsonObject().apply {
                add(SubjectsDomain.TABLE_SUBJECTS, subjectsArr ?: JsonArray())
                add(SubjectsDomain.TABLE_CHAPTERS, chaptersArr ?: JsonArray())
                add(SubjectsDomain.TABLE_GOALS, goalsArr ?: JsonArray())
                add(SubjectsDomain.TABLE_PROGRESS, progressArr ?: JsonArray())
            }
            val count = (subjectsArr?.size() ?: 0) + (chaptersArr?.size() ?: 0) +
                (goalsArr?.size() ?: 0) + (progressArr?.size() ?: 0)
            putDomain(SubjectsDomain.ID, count, obj)
        }

        val materialsArr = dataJson["data/materials.json"]?.asArrayOrEmpty()
        val relationsArr = dataJson["data/relations.json"]?.asArrayOrEmpty()
        if (hasAnyKey(dataJson, "data/materials.json", "data/relations.json")) {
            val obj = JsonObject().apply {
                add(MaterialsDomain.TABLE_MATERIALS, materialsArr ?: JsonArray())
                add(MaterialsDomain.TABLE_RELATIONS, relationsArr ?: JsonArray())
            }
            putDomain(MaterialsDomain.ID, (materialsArr?.size() ?: 0) + (relationsArr?.size() ?: 0), obj)
        }

        val plansArr = dataJson["data/study_plans.json"]?.asArrayOrEmpty()
        val planItemsArr = dataJson["data/study_plan_items.json"]?.asArrayOrEmpty()
        if (hasAnyKey(dataJson, "data/study_plans.json", "data/study_plan_items.json")) {
            val obj = JsonObject().apply {
                add(StudyPlansDomain.TABLE_PLANS, plansArr ?: JsonArray())
                add(StudyPlansDomain.TABLE_PLAN_ITEMS, planItemsArr ?: JsonArray())
            }
            putDomain(StudyPlansDomain.ID, (plansArr?.size() ?: 0) + (planItemsArr?.size() ?: 0), obj)
        }

        val recordsArr = dataJson["data/learning_records.json"]?.asArrayOrEmpty()
        val recordSubjectsArr = dataJson["data/record_subjects.json"]?.asArrayOrEmpty()
        if (hasAnyKey(dataJson, "data/learning_records.json", "data/record_subjects.json")) {
            val obj = JsonObject().apply {
                add(StudyRecordsDomain.TABLE_RECORDS, recordsArr ?: JsonArray())
                add(StudyRecordsDomain.TABLE_RECORD_SUBJECTS, recordSubjectsArr ?: JsonArray())
            }
            putDomain(StudyRecordsDomain.ID, (recordsArr?.size() ?: 0) + (recordSubjectsArr?.size() ?: 0), obj)
        }

        dataJson["data/planner_items.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(PlannerYearDomain.ID, arr.size(), arr)
        }
        dataJson["data/weekly_routine_items.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(PlannerWeekDomain.ID, arr.size(), arr)
        }
        dataJson["data/daily_plans.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(PlannerDayDomain.ID, arr.size(), arr)
        }
        dataJson["data/migration_quarantines.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(MigrationQuarantineDomain.ID, arr.size(), arr)
        }

        // 5. 설정 도메인 (구버전 타입 미표기 맵을 SettingsKeyRegistry로 타입 변환)
        val mapType = object : TypeToken<Map<String, Any?>>() {}.type
        val rawAppSettings = (settingsObj?.get("settings") ?: legacyObj?.get("settings"))?.let { el ->
            runCatching { JsonDataCodec.gson.fromJson<Map<String, Any?>>(el, mapType) }.getOrNull()
        }
        val appEntries = SettingsKeyRegistry.convertLegacySettingsMap(AppSettingsRepository.PREFS_NAME, rawAppSettings)
        if (appEntries.isNotEmpty() || settingsObj != null || legacyObj != null) {
            putDomain(AppSettingsDomain.ID, appEntries.size, SettingsKeyRegistry.encodeEntries(appEntries))
        }

        val rawTimerSettings = (settingsObj?.get("csatTimerSettings") ?: legacyObj?.get("csatTimerSettings"))?.let { el ->
            runCatching { JsonDataCodec.gson.fromJson<Map<String, Any?>>(el, mapType) }.getOrNull()
        }
        val timerEntries = SettingsKeyRegistry.convertLegacySettingsMap(CsatTimerViewModel.PREFS_NAME, rawTimerSettings)
        if (timerEntries.isNotEmpty() || settingsObj != null || legacyObj != null) {
            putDomain(TimerSettingsDomain.ID, timerEntries.size, SettingsKeyRegistry.encodeEntries(timerEntries))
        }

        audioEntryMap.forEach { (virtualPath, realEntryPath) ->
            val size = runCatching { handle.zipFile.getEntry(realEntryPath)?.size ?: 0L }.getOrDefault(0L)
            manifestFiles[virtualPath] = BackupManifestFileEntry(
                ownerDomain = SoundLibraryDomain.ID,
                sha256 = "",
                sizeBytes = size.coerceAtLeast(0L)
            )
        }

        val virtualManifest = BackupManifest(
            format = BackupFormatConstants.BACKUP_FORMAT,
            backupFormatVersion = legacyVersion,
            createdAtKst = exportedAt,
            createdAt = exportedAt,
            appVersion = appVersion,
            roomDbVersion = roomDbVersion,
            domains = manifestDomains,
            files = manifestFiles,
            warnings = warnings
        )

        return LegacyArchive(
            manifest = virtualManifest,
            envelopes = envelopes,
            audioEntryMap = audioEntryMap,
            integrityStatus = integrityStatus,
            integrityIssues = issues
        )
    }

    private fun parseJsonObject(handle: BackupZip.ArchiveHandle, entryPath: String): JsonObject? {
        val bytes = handle.readEntryBytes(entryPath) ?: return null
        return runCatching { JsonDataCodec.parseUtf8(bytes).takeIf { it.isJsonObject }?.asJsonObject }.getOrNull()
    }

    private fun mergeArrays(first: JsonElement?, second: JsonElement?): JsonArray {
        if (first != null && first.isJsonArray) return first.asJsonArray
        if (second != null && second.isJsonArray) return second.asJsonArray
        return JsonArray()
    }

    private fun JsonElement.asArrayOrEmpty(): JsonArray? =
        if (isJsonArray) asJsonArray else null

    private fun hasAnyKey(map: Map<String, *>, vararg keys: String): Boolean =
        keys.any { it in map }
}
