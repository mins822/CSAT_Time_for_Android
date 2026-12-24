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
import com.example.data.backup.domains.DomainRowParsers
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
import com.example.data.local.LegacyStudyLogParser
import com.example.data.model.subject.LearningMaterialEntityCodec
import com.example.data.model.subject.studyLogToLearningRecordEntity
import com.example.data.repository.AppSettingsRepository
import com.example.ui.screens.timer.CsatTimerViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import java.util.Locale

/**
 * 구버전(v1~v3) 백업 ZIP/JSON을 읽기 전용으로 변환해 v4 가상 매니페스트 + 도메인 봉투로 제공하는 어댑터.
 *
 * - 내보내기는 오직 v4 형식만 생성합니다.
 * - `csv/`, `snapshot/app.db`, `README.txt`, 내장 음원, 이미지 파일(`imageUri`)은 복원에서 무시하며,
 *   이 부수 파일들이 삭제·수정되어 있더라도 해시 불일치로 복원을 차단하지 않습니다.
 * - `backup.json` 내 인라인 `learningData` 객체와 `data/<table_name>.json` 분리 파일을 모두 지원합니다.
 * - 구버전(v17 이전) `materials[*].studyLogsJson` 내 학습 로그도 `study_records`로 무손실 승격합니다.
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
            val lower = path.lowercase(Locale.ROOT)
            val fileName = lower.substringAfterLast('/')
            fileName in LEGACY_JSON_NAMES || (lower.startsWith("data/") && lower.endsWith(".json"))
        }
    }

    private fun isIgnoredLegacyAuxiliaryPath(path: String): Boolean {
        val lower = path.replace('\\', '/').trimStart('/').lowercase(Locale.ROOT)
        val fileName = lower.substringAfterLast('/')
        val ext = fileName.substringAfterLast('.', "")
        return lower.startsWith("csv/") ||
            lower.startsWith("snapshot/") ||
            lower.startsWith("images/") ||
            fileName == "readme.txt" ||
            fileName.startsWith("group_img_") ||
            fileName.startsWith("schedule_img_") ||
            ext in setOf("csv", "db", "sqlite", "sqlite3", "png", "jpg", "jpeg", "webp", "gif", "bmp")
    }

    fun read(handle: BackupZip.ArchiveHandle): LegacyArchive? {
        if (!isLegacyArchive(handle)) return null

        val legacyManifestObj = handle.readEntryBytes("manifest.json")?.let { bytes ->
            runCatching { JsonDataCodec.parseUtf8(bytes).takeIf { it.isJsonObject }?.asJsonObject }.getOrNull()
        }

        // 구버전 manifest 해시 검증 (복원에 실제 사용되는 핵심 JSON/오디오에 대해서만 변조 감지)
        val issues = mutableListOf<String>()
        var hasJsonHashMismatch = false
        if (legacyManifestObj != null) {
            val filesObj = legacyManifestObj.getAsJsonObject("files")
            filesObj?.entrySet()?.forEach { (path, metaEl) ->
                if (!metaEl.isJsonObject) return@forEach
                if (isIgnoredLegacyAuxiliaryPath(path)) return@forEach
                val expectedHash = metaEl.asJsonObject.stringOrNull("sha256").orEmpty()
                if (expectedHash.isBlank()) return@forEach
                val lower = path.lowercase(Locale.ROOT)
                val isCoreJson = lower.endsWith(".json")
                if (!handle.hasEntry(path)) {
                    issues.add("누락된 파일: $path")
                    return@forEach
                }
                val actualHash = handle.computeEntryHash(path)?.first.orEmpty()
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    issues.add("해시 불일치: $path")
                    if (isCoreJson) {
                        hasJsonHashMismatch = true
                    }
                }
            }
        }

        val integrityStatus = when {
            legacyManifestObj == null -> BackupIntegrityStatus.NO_MANIFEST
            hasJsonHashMismatch -> BackupIntegrityStatus.HASH_MISMATCH_WARNING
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
                    isIgnoredLegacyAuxiliaryPath(entryPath) -> return@forEach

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
                            // 키를 소문자 표준 경로(data/subjects.json 등)로 정규화
                            dataJson[lowerPath] = el
                        }
                    }
                }

                ext.isNotEmpty() && ext !in NON_AUDIO_EXTENSIONS &&
                    !lowerPath.startsWith("data/") && !lowerPath.startsWith("domains/") -> {
                    val clean = BackupZip.sanitizeFileName(fileName)
                    val unique = BackupZip.allocateUniqueEntryFileName(usedAudioNames, clean)
                    val virtualPath = "${BackupFormatConstants.FILES_AUDIO_DIR}$unique"
                    audioEntryMap[virtualPath] = entryPath
                }
            }
        }

        // backup.json / alarms_backup.json 내부에 인라인 learningData 객체가 있고 data/*.json이 비어있는 경우 병합
        val inlineLearningObj = (legacyObj?.get("learningData") ?: alarmObj?.get("learningData"))
            ?.takeIf { it.isJsonObject }?.asJsonObject
        if (inlineLearningObj != null) {
            val inlineKeyMap = mapOf(
                "subjects" to "data/subjects.json",
                "chapters" to "data/chapters.json",
                "goals" to "data/goals.json",
                "chapterProgress" to "data/chapter_progress.json",
                "materials" to "data/materials.json",
                "relations" to "data/relations.json",
                "records" to "data/learning_records.json",
                "recordSubjects" to "data/record_subjects.json",
                "studyPlans" to "data/study_plans.json",
                "studyPlanItems" to "data/study_plan_items.json",
                "migrationQuarantines" to "data/migration_quarantines.json",
                "plannerItems" to "data/planner_items.json",
                "weeklyRoutines" to "data/weekly_routine_items.json"
            )
            inlineKeyMap.forEach { (field, dataKey) ->
                if (dataKey !in dataJson) {
                    inlineLearningObj.get(field)?.takeIf { it.isJsonArray }?.let { arr ->
                        dataJson[dataKey] = arr
                    }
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

        fun putDomain(domainId: String, count: Int, data: JsonElement, schema: Int = 1) {
            val filePath = "${BackupFormatConstants.DOMAINS_DIR}$domainId.json"
            envelopes[domainId] = DomainEnvelope(
                format = BackupFormatConstants.DOMAIN_FORMAT,
                domain = domainId,
                domainSchema = schema,
                exportedAt = exportedAt,
                count = count,
                data = data
            )
            manifestDomains[domainId] = BackupManifestDomainEntry(
                schema = schema,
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
            val parsed = DomainRowParsers.parseCustomSound(obj) ?: return@forEach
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
                copy.add("imageUri", JsonNull.INSTANCE)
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
                copy.add("imageUri", JsonNull.INSTANCE)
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

        val rawMaterialsArr = dataJson["data/materials.json"]?.asArrayOrEmpty()
        val relationsArr = dataJson["data/relations.json"]?.asArrayOrEmpty()
        // v17 이전 materials[*].studyLogsJson 잔여 로그 추출
        val promotedRecordsFromMaterials = JsonArray()
        val cleanedMaterialsArr = rawMaterialsArr?.let { arr ->
            val now = System.currentTimeMillis()
            val outArr = JsonArray()
            arr.forEach { el ->
                if (!el.isJsonObject) return@forEach
                val matObj = el.asJsonObject.deepCopy()
                val parsedMat = DomainRowParsers.parseLearningMaterial(matObj, now)
                if (parsedMat != null && parsedMat.studyLogsJson.isNotBlank() && parsedMat.studyLogsJson != "[]") {
                    val parseRes = runCatching {
                        LegacyStudyLogParser.parse(
                            rawStudyLogsJson = parsedMat.studyLogsJson,
                            materialId = parsedMat.id,
                            fallbackCreatedAt = parsedMat.createdAt
                        )
                    }.getOrNull()
                    if (parseRes != null && parseRes.valid.isNotEmpty()) {
                        val domainMat = LearningMaterialEntityCodec.toDomain(parsedMat)
                        parseRes.valid.forEach { p ->
                            val recEntity = studyLogToLearningRecordEntity(domainMat, p.entry)
                            promotedRecordsFromMaterials.add(JsonDataCodec.gson.toJsonTree(recEntity))
                        }
                        if (parseRes.quarantined.isEmpty()) {
                            matObj.addProperty("studyLogsJson", "[]")
                        }
                    }
                }
                outArr.add(matObj)
            }
            outArr
        }

        if (hasAnyKey(dataJson, "data/materials.json", "data/relations.json")) {
            val obj = JsonObject().apply {
                add(MaterialsDomain.TABLE_MATERIALS, cleanedMaterialsArr ?: JsonArray())
                add(MaterialsDomain.TABLE_RELATIONS, relationsArr ?: JsonArray())
            }
            putDomain(MaterialsDomain.ID, (cleanedMaterialsArr?.size() ?: 0) + (relationsArr?.size() ?: 0), obj)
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
        if (hasAnyKey(dataJson, "data/learning_records.json", "data/record_subjects.json") ||
            promotedRecordsFromMaterials.size() > 0
        ) {
            val mergedRecords = JsonArray()
            val seenRecordIds = hashSetOf<String>()
            recordsArr?.forEach { el ->
                if (el.isJsonObject) {
                    el.asJsonObject.stringOrNull("id")?.let { seenRecordIds.add(it) }
                    mergedRecords.add(el)
                }
            }
            promotedRecordsFromMaterials.forEach { el ->
                if (el.isJsonObject) {
                    val rid = el.asJsonObject.stringOrNull("id")
                    if (rid != null && seenRecordIds.add(rid)) {
                        mergedRecords.add(el)
                    }
                }
            }
            val obj = JsonObject().apply {
                add(StudyRecordsDomain.TABLE_RECORDS, mergedRecords)
                add(StudyRecordsDomain.TABLE_RECORD_SUBJECTS, recordSubjectsArr ?: JsonArray())
            }
            putDomain(StudyRecordsDomain.ID, mergedRecords.size() + (recordSubjectsArr?.size() ?: 0), obj)
        }

        dataJson["data/planner_items.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(PlannerYearDomain.ID, arr.size(), arr, schema = 1)
        }
        dataJson["data/weekly_routine_items.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(PlannerWeekDomain.ID, arr.size(), arr, schema = 1)
        }
        dataJson["data/daily_plans.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(PlannerDayDomain.ID, arr.size(), arr, schema = 1)
        }
        dataJson["data/migration_quarantines.json"]?.asArrayOrEmpty()?.let { arr ->
            putDomain(MigrationQuarantineDomain.ID, arr.size(), arr, schema = 1)
        }

        // 5. 설정 도메인 (구버전 타입 미표기 맵을 SettingsKeyRegistry로 타입 변환)
        val mapType = object : TypeToken<Map<String, Any?>>() {}.type
        val rawAppSettings = (settingsObj?.get("settings") ?: alarmObj?.get("settings") ?: legacyObj?.get("settings"))?.let { el ->
            runCatching { JsonDataCodec.gson.fromJson<Map<String, Any?>>(el, mapType) }.getOrNull()
        }
        val appEntries = SettingsKeyRegistry.convertLegacySettingsMap(AppSettingsRepository.PREFS_NAME, rawAppSettings)
        if (appEntries.isNotEmpty() || settingsObj != null || legacyObj != null) {
            putDomain(AppSettingsDomain.ID, appEntries.size, SettingsKeyRegistry.encodeEntries(appEntries))
        }

        val rawTimerSettings = (settingsObj?.get("csatTimerSettings") ?: alarmObj?.get("csatTimerSettings") ?: legacyObj?.get("csatTimerSettings"))?.let { el ->
            runCatching { JsonDataCodec.gson.fromJson<Map<String, Any?>>(el, mapType) }.getOrNull()
        }
        val timerEntries = SettingsKeyRegistry.convertLegacySettingsMap(CsatTimerViewModel.PREFS_NAME, rawTimerSettings)
        if (timerEntries.isNotEmpty() || settingsObj != null || legacyObj != null) {
            putDomain(TimerSettingsDomain.ID, timerEntries.size, SettingsKeyRegistry.encodeEntries(timerEntries))
        }

        audioEntryMap.forEach { (virtualPath, realEntryPath) ->
            val size = handle.getEntrySize(realEntryPath)
            manifestFiles[virtualPath] = BackupManifestFileEntry(
                ownerDomain = SoundLibraryDomain.ID,
                sha256 = "",
                sizeBytes = size,
                originalName = realEntryPath.substringAfterLast('/')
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
        if (first != null && first.isJsonArray && first.asJsonArray.size() > 0) return first.asJsonArray
        if (second != null && second.isJsonArray && second.asJsonArray.size() > 0) return second.asJsonArray
        if (first != null && first.isJsonArray) return first.asJsonArray
        if (second != null && second.isJsonArray) return second.asJsonArray
        return JsonArray()
    }

    private fun JsonElement.asArrayOrEmpty(): JsonArray? =
        if (isJsonArray) asJsonArray else null

    private fun hasAnyKey(map: Map<String, *>, vararg keys: String): Boolean =
        keys.any { it in map }
}
