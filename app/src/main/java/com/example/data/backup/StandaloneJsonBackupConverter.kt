package com.example.data.backup

import com.example.data.backup.domains.PlannerDayDomain
import com.example.data.backup.domains.PlannerYearDomain
import com.example.data.backup.domains.ReservationsDomain
import com.example.data.backup.domains.TimerSettingsDomain
import com.example.data.backup.settings.SettingsKeyRegistry
import com.example.data.backup.settings.TypedSettingEntry
import com.example.ui.screens.timer.CsatTimerViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 단독 `.json` 백업 파일을 임시 v4/레거시 호환 ZIP 아카이브로 무손실 변환하는 어댑터.
 *
 * 지원 형식:
 * 1. v4 단일 도메인 봉투 JSON (`"format": "csat-time.domain"`)
 * 2. v4 매니페스트 또는 다중 도메인 인라인 JSON (`"format": "csat-time.backup"`)
 * 3. 구버전(v1~v3) 통합 `BackupData` JSON (`groups`, `schedules`, `customSounds`, `settings`, `csatTimerSettings`, `learningData`)
 * 4. 학습 단독 스냅샷 JSON (`pre_restore_learning_backup.json` / `LearningBackupBundle`)
 * 5. 타종 설정 내보내기 JSON (`csat_bell_settings.json` - `customConfig`, `bookmarks`, `examHallSettings` 등)
 * 6. 단일 엔티티 배열 JSON (`SoundSchedule[]`, `DailyPlanEntity[]`, `PlannerItem[]`)
 */
object StandaloneJsonBackupConverter {
    private const val MAX_STANDALONE_JSON_BYTES = 64L * 1024L * 1024L // 64 MB 상한

    private val LEGACY_BACKUP_KEYS = setOf(
        "groups", "schedules", "customSounds", "settings", "csatTimerSettings", "learningData"
    )

    private val LEARNING_BUNDLE_TABLE_MAP = mapOf(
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

    private val CSAT_BELL_EXPORT_KEYS = setOf(
        "customConfig", "bookmarks", "bookmarkFolders", "examHallSettings",
        "bellVolume", "englishVolume", "themePref"
    )

    fun looksLikeJsonFile(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        val len = file.length()
        if (len < 2L || len > MAX_STANDALONE_JSON_BYTES) return false
        return runCatching {
            val head = ByteArray(minOf(len.toInt(), 512))
            file.inputStream().use { it.read(head) }
            val preview = JsonDataCodec.decodeTextAutoCharset(head).trimStart()
            preview.startsWith("{") || preview.startsWith("[")
        }.getOrDefault(false)
    }

    fun tryConvertJsonFileToTempZip(jsonFile: File, tempDir: File): File? {
        if (!looksLikeJsonFile(jsonFile)) return null
        val root = runCatching {
            JsonDataCodec.parseUtf8(jsonFile.readBytes())
        }.getOrNull() ?: return null

        tempDir.mkdirs()
        val outZip = File(tempDir, "json_conv_${System.nanoTime()}.zip")
        val ok = runCatching {
            when {
                root.isJsonObject -> convertJsonObject(root.asJsonObject, outZip)
                root.isJsonArray -> convertJsonArray(root.asJsonArray, outZip)
                else -> false
            }
        }.getOrDefault(false)

        if (!ok || !outZip.exists() || outZip.length() == 0L) {
            runCatching { outZip.delete() }
            return null
        }
        return outZip
    }

    private fun convertJsonObject(obj: JsonObject, outZip: File): Boolean {
        val format = obj.stringOrNull("format")

        // 1. v4 단일 도메인 봉투 JSON ("format": "csat-time.domain")
        if (format == BackupFormatConstants.DOMAIN_FORMAT) {
            val domainId = obj.stringOrNull("domain")?.takeIf { it.isNotBlank() } ?: return false
            val schema = obj.intOrDefault("domainSchema", 1)
            val exportedAt = obj.stringOrNull("exportedAt").orEmpty().ifBlank { JsonDataCodec.nowIsoKst() }
            val data = obj.get("data") ?: JsonArray()
            val count = obj.intOrDefault("count", estimateCount(data))
            writeSingleV4DomainZip(outZip, domainId, schema, exportedAt, count, data)
            return true
        }

        // 2. v4 백업 매니페스트 / 인라인 다중 도메인 JSON ("format": "csat-time.backup")
        if (format == BackupFormatConstants.BACKUP_FORMAT) {
            return writeInlineV4BackupJsonZip(obj, outZip)
        }

        // 3. 구버전(v1~v3) 통합 BackupData JSON
        if (LEGACY_BACKUP_KEYS.any { obj.has(it) }) {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                val backupBytes = JsonDataCodec.toPrettyJsonBytes(obj)
                zos.putNextEntry(ZipEntry("backup.json"))
                zos.write(backupBytes)
                zos.closeEntry()

                val learningObj = obj.get("learningData")?.takeIf { it.isJsonObject }?.asJsonObject
                if (learningObj != null) {
                    writeLearningBundleEntries(zos, learningObj)
                }
            }
            return true
        }

        // 4. 학습 단독 번들 JSON (pre_restore_learning_backup.json 등)
        if (LEARNING_BUNDLE_TABLE_MAP.keys.any { obj.get(it)?.isJsonArray == true }) {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                writeLearningBundleEntries(zos, obj)
            }
            return true
        }

        // 5. 타종 관리 설정 JSON (csat_bell_settings.json)
        if (CSAT_BELL_EXPORT_KEYS.count { obj.has(it) } >= 2 && (obj.has("customConfig") || obj.has("bookmarks"))) {
            val entries = convertCsatExportPayloadToSettingsEntries(obj)
            if (entries.isEmpty()) return false
            val exportedAt = obj.stringOrNull("exportedAt").orEmpty().ifBlank { JsonDataCodec.nowIsoKst() }
            writeSingleV4DomainZip(
                outZip = outZip,
                domainId = TimerSettingsDomain.ID,
                schema = 1,
                exportedAt = exportedAt,
                count = entries.size,
                data = SettingsKeyRegistry.encodeEntries(entries)
            )
            return true
        }

        return false
    }

    private fun convertJsonArray(arr: JsonArray, outZip: File): Boolean {
        val firstObj = arr.firstOrNull { it.isJsonObject }?.asJsonObject ?: return false
        val exportedAt = JsonDataCodec.nowIsoKst()
        val domainId = when {
            firstObj.has("hour") && firstObj.has("minute") -> ReservationsDomain.ID
            firstObj.has("year") && firstObj.has("month") && firstObj.has("day") &&
                (firstObj.has("tasksJson") || firstObj.has("timeBlocksJson") || firstObj.has("planIndex")) ->
                PlannerDayDomain.ID
            firstObj.has("year") && firstObj.has("month") && firstObj.has("day") && firstObj.has("content") ->
                PlannerYearDomain.ID
            else -> return false
        }
        writeSingleV4DomainZip(
            outZip = outZip,
            domainId = domainId,
            schema = 1,
            exportedAt = exportedAt,
            count = arr.size(),
            data = arr
        )
        return true
    }

    private fun writeInlineV4BackupJsonZip(obj: JsonObject, outZip: File): Boolean {
        val version = obj.intOrDefault("backupFormatVersion", BackupFormatConstants.BACKUP_FORMAT_VERSION)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
            val domainsObj = obj.get("domains")?.takeIf { it.isJsonObject }?.asJsonObject
            val manifestDomains = linkedMapOf<String, BackupManifestDomainEntry>()
            val exportedAt = obj.stringOrNull("createdAt").orEmpty().ifBlank { JsonDataCodec.nowIsoKst() }

            domainsObj?.entrySet()?.forEach { (domainId, el) ->
                if (!el.isJsonObject) return@forEach
                val dObj = el.asJsonObject
                val inlineData: JsonElement? = when {
                    dObj.has("data") -> dObj.get("data")
                    dObj.get("envelope")?.isJsonObject == true -> dObj.getAsJsonObject("envelope").get("data")
                    else -> null
                }
                val schema = dObj.intOrDefault("schema", dObj.intOrDefault("domainSchema", 1))
                val entryPath = "${BackupFormatConstants.DOMAINS_DIR}$domainId.json"
                if (inlineData != null) {
                    val count = dObj.intOrDefault("count", estimateCount(inlineData))
                    val envBytes = JsonDataCodec.encodeEnvelopeBytes(
                        domainId = domainId,
                        schemaVersion = schema,
                        exportedAt = exportedAt,
                        count = count,
                        data = inlineData
                    )
                    val (hash, size) = BackupZip.writeHashedEntry(zos, entryPath, envBytes)
                    manifestDomains[domainId] = BackupManifestDomainEntry(
                        schema = schema,
                        count = count,
                        file = entryPath,
                        sha256 = hash,
                        sizeBytes = size
                    )
                } else {
                    manifestDomains[domainId] = BackupManifestDomainEntry(
                        schema = schema,
                        count = dObj.intOrDefault("count", 0),
                        file = dObj.stringOrDefault("file", entryPath),
                        sha256 = dObj.stringOrDefault("sha256", ""),
                        sizeBytes = dObj.longOrDefault("sizeBytes", 0L)
                    )
                }
            }

            val manifest = BackupManifest(
                format = BackupFormatConstants.BACKUP_FORMAT,
                backupFormatVersion = version,
                createdAtKst = obj.stringOrDefault("createdAtKst", JsonDataCodec.nowDisplayKst()),
                createdAt = exportedAt,
                appVersion = obj.stringOrDefault("appVersion", ""),
                roomDbVersion = obj.intOrDefault("roomDbVersion", 0),
                domains = manifestDomains,
                files = emptyMap(),
                warnings = emptyList()
            )
            BackupZip.writeHashedEntry(zos, BackupFormatConstants.MANIFEST_ENTRY, JsonDataCodec.toPrettyJsonBytes(manifest))
        }
        return true
    }

    private fun writeSingleV4DomainZip(
        outZip: File,
        domainId: String,
        schema: Int,
        exportedAt: String,
        count: Int,
        data: JsonElement
    ) {
        val now = Date()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
            val entryPath = "${BackupFormatConstants.DOMAINS_DIR}$domainId.json"
            val envBytes = JsonDataCodec.encodeEnvelopeBytes(
                domainId = domainId,
                schemaVersion = schema,
                exportedAt = exportedAt,
                count = count,
                data = data
            )
            val (hash, size) = BackupZip.writeHashedEntry(zos, entryPath, envBytes)
            val manifest = BackupManifest(
                format = BackupFormatConstants.BACKUP_FORMAT,
                backupFormatVersion = BackupFormatConstants.BACKUP_FORMAT_VERSION,
                createdAtKst = JsonDataCodec.nowDisplayKst(now),
                createdAt = exportedAt,
                appVersion = "",
                roomDbVersion = 0,
                domains = mapOf(
                    domainId to BackupManifestDomainEntry(
                        schema = schema,
                        count = count,
                        file = entryPath,
                        sha256 = hash,
                        sizeBytes = size
                    )
                ),
                files = emptyMap(),
                warnings = emptyList()
            )
            BackupZip.writeHashedEntry(
                zos,
                BackupFormatConstants.MANIFEST_ENTRY,
                JsonDataCodec.toPrettyJsonBytes(manifest)
            )
        }
    }

    private fun writeLearningBundleEntries(zos: ZipOutputStream, bundleObj: JsonObject) {
        LEARNING_BUNDLE_TABLE_MAP.forEach { (jsonKey, entryPath) ->
            val arr = bundleObj.get(jsonKey)?.takeIf { it.isJsonArray } ?: return@forEach
            val bytes = JsonDataCodec.toPrettyJsonBytes(arr)
            zos.putNextEntry(ZipEntry(entryPath))
            zos.write(bytes)
            zos.closeEntry()
        }
    }

    private fun convertCsatExportPayloadToSettingsEntries(obj: JsonObject): List<TypedSettingEntry> {
        val rawMap = linkedMapOf<String, Any?>()
        obj.get("customConfig")?.takeIf { !it.isJsonNull }?.let { el ->
            rawMap["customConfig"] = if (el.isJsonPrimitive) el.asString else JsonDataCodec.gson.toJson(el)
        }
        obj.get("bookmarks")?.takeIf { !it.isJsonNull }?.let { el ->
            rawMap["bookmarks"] = if (el.isJsonPrimitive) el.asString else JsonDataCodec.gson.toJson(el)
        }
        obj.get("bookmarkFolders")?.takeIf { !it.isJsonNull }?.let { el ->
            rawMap["bookmarkFolders"] = if (el.isJsonPrimitive) el.asString else JsonDataCodec.gson.toJson(el)
        }
        obj.get("examHallSettings")?.takeIf { !it.isJsonNull }?.let { el ->
            rawMap["examHallSettings"] = if (el.isJsonPrimitive) el.asString else JsonDataCodec.gson.toJson(el)
            if (el.isJsonObject) {
                el.asJsonObject.booleanOrNull("enabled")?.let { enabled ->
                    rawMap[CsatTimerViewModel.KEY_EXAM_HALL_ENABLED] = enabled
                }
            }
        }
        obj.stringOrNull("themePref")?.let { rawMap["themePref"] = it }
        obj.floatOrNull("bellVolume")?.let { rawMap["bellVolume"] = it }
        obj.floatOrNull("englishVolume")?.let { rawMap["englishVolume"] = it }
        obj.booleanOrNull("keepScreenOn")?.let { rawMap["keepScreenOn"] = it }
        obj.booleanOrNull("mainBellBlurAnim")?.let { rawMap["mainBellBlurAnim"] = it }
        obj.booleanOrNull("prepBellBlurAnim")?.let { rawMap["prepBellBlurAnim"] = it }

        val entries = SettingsKeyRegistry.convertLegacySettingsMap(CsatTimerViewModel.PREFS_NAME, rawMap)
        if (entries.isNotEmpty()) return entries
        return rawMap.mapNotNull { (k, v) ->
            when (v) {
                is String -> TypedSettingEntry(k, "string", JsonPrimitive(v))
                is Float -> TypedSettingEntry(k, "float", JsonPrimitive(v))
                is Boolean -> TypedSettingEntry(k, "boolean", JsonPrimitive(v))
                else -> null
            }
        }
    }

    private fun estimateCount(data: JsonElement): Int = when {
        data.isJsonArray -> data.asJsonArray.size()
        data.isJsonObject -> data.asJsonObject.entrySet().sumOf { (_, v) ->
            if (v.isJsonArray) v.asJsonArray.size() else 1
        }
        else -> 0
    }
}
