package com.example.data.local

import android.content.Context
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.QuickProgressTarget
import com.example.data.model.progress.SeriesSeasonSpec
import com.example.data.model.progress.StudyLogEntry
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialEntityCodec
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationStateEntity
import com.example.data.model.subject.MigrationStateStatus
import com.example.data.model.subject.buildMaterialRelationsFor
import com.example.data.model.subject.formatLearningKstDate
import com.example.data.model.subject.studyLogToLearningRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LegacyImportResult(
    val status: String,
    val migratedCount: Int = 0,
    val quarantinedCount: Int = 0,
    val conflictCount: Int = 0,
    val v1Archived: Boolean = false,
    val message: String? = null
)

/**
 * 앱 시작 시 백그라운드에서 1회 실행되는 레거시 진도 JSON -> Room 통합 이관기.
 *
 * - Repository 생성자에 의존하지 않고 DB/파일을 직접 다룹니다.
 * - 부분 손상 항목은 격리 파일(`legacy_import_quarantine.json`)에 보존하고 `COMPLETED_WITH_ISSUES`를 기록합니다.
 * - 전체 JSON 파싱 실패 시 원본 파일을 덮어쓰거나 삭제하지 않고 `.bak` 보존 + `FAILED`를 기록해 다음 실행에서 재시도 가능하게 유지합니다.
 * - Schema v1 파일도 절대 삭제하지 않고 `progress_management_store.v1.bak` 및 `legacy_v1_archive.json`으로 아카이브합니다.
 * - 학습 기록 `logDate`는 원본 `log.date`가 비어 있지 않을 때 원본 값을 최우선으로 보존합니다.
 */
object LegacyProgressImporter {

    const val MIGRATION_KEY_PROGRESS_V2 = "progress_json_v2"
    const val STORE_FILE_NAME = "progress_management_store.json"
    const val BACKUP_FILE_NAME = "progress_management_store.json.bak"
    const val V1_BACKUP_FILE_NAME = "progress_management_store.v1.bak"
    const val V1_ARCHIVE_FILE_NAME = "legacy_v1_archive.json"
    const val QUARANTINE_FILE_NAME = "legacy_import_quarantine.json"
    const val REPORT_FILE_NAME = "legacy_import_report.json"

    private const val LEGACY_PREFS_NAME = "learning_migration_prefs"
    private const val KEY_LEGACY_MIGRATED_PREF = "progress_json_v2_migrated_to_room"

    suspend fun importIfNeeded(
        context: Context,
        db: AppDatabase,
        legacyFile: File = File(context.applicationContext.filesDir, STORE_FILE_NAME),
        forceReverify: Boolean = false
    ): LegacyImportResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val dao = db.subjectManagementDao()

        if (!forceReverify) {
            val existingState = dao.getMigrationState(MIGRATION_KEY_PROGRESS_V2)
            if (existingState != null &&
                (existingState.status == MigrationStateStatus.COMPLETED ||
                    existingState.status == MigrationStateStatus.COMPLETED_WITH_ISSUES)
            ) {
                backfillExistingRelationsAndRecords(dao)
                return@withContext LegacyImportResult(
                    status = existingState.status,
                    migratedCount = existingState.migratedCount,
                    quarantinedCount = existingState.quarantinedCount
                )
            }
        }

        val now = System.currentTimeMillis()
        val artifactDir = legacyFile.parentFile ?: appContext.filesDir

        if (!legacyFile.exists() || legacyFile.length() == 0L) {
            backfillExistingRelationsAndRecords(dao)
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.COMPLETED,
                migratedCount = 0,
                quarantinedCount = 0,
                detailsJson = JSONObject().put("reason", "no_legacy_file").toString(),
                updatedAt = now
            )
            dao.upsertMigrationState(state)
            markLegacyPrefIfCompleted(appContext, true)
            return@withContext LegacyImportResult(status = MigrationStateStatus.COMPLETED)
        }

        val rawText = try {
            legacyFile.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.FAILED,
                detailsJson = JSONObject()
                    .put("error", e.message ?: "file_read_error")
                    .toString(),
                updatedAt = now
            )
            runCatching { dao.upsertMigrationState(state) }
            return@withContext LegacyImportResult(
                status = MigrationStateStatus.FAILED,
                message = e.message ?: "Failed to read legacy store"
            )
        }

        // 무손실 .bak 백업 생성 (이미 존재하지 않을 때만 최초 원본 보관)
        ensureBackupCopy(File(artifactDir, BACKUP_FILE_NAME), rawText)

        val root = try {
            JSONObject(rawText)
        } catch (e: Exception) {
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.FAILED,
                detailsJson = JSONObject()
                    .put("error", "json_parse_failed")
                    .put("message", e.message ?: "")
                    .toString(),
                updatedAt = now
            )
            dao.upsertMigrationState(state)
            return@withContext LegacyImportResult(
                status = MigrationStateStatus.FAILED,
                message = "Legacy JSON parse failed: ${e.message}"
            )
        }

        val schemaVersion = root.optInt("schemaVersion", 1)
        if (schemaVersion < 2 || !root.has("materials")) {
            // Schema v1 데이터는 절대 삭제하지 않고 아카이브/백업본만 보존
            ensureBackupCopy(File(artifactDir, V1_BACKUP_FILE_NAME), rawText)
            ensureBackupCopy(File(artifactDir, V1_ARCHIVE_FILE_NAME), rawText)
            backfillExistingRelationsAndRecords(dao)

            val details = JSONObject()
                .put("v1Archived", true)
                .put("schemaVersion", schemaVersion)
                .toString()
            dao.upsertMigrationState(
                MigrationStateEntity(
                    key = MIGRATION_KEY_PROGRESS_V2,
                    status = MigrationStateStatus.COMPLETED,
                    migratedCount = 0,
                    quarantinedCount = 0,
                    detailsJson = details,
                    updatedAt = now
                )
            )
            writeReportFile(artifactDir, details)
            markLegacyPrefIfCompleted(appContext, true)
            return@withContext LegacyImportResult(
                status = MigrationStateStatus.COMPLETED,
                v1Archived = true
            )
        }

        val arr = root.optJSONArray("materials")
        if (arr == null) {
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.FAILED,
                detailsJson = JSONObject().put("error", "materials_not_array").toString(),
                updatedAt = now
            )
            dao.upsertMigrationState(state)
            return@withContext LegacyImportResult(
                status = MigrationStateStatus.FAILED,
                message = "Invalid materials array in legacy store"
            )
        }

        val parsedItems = mutableListOf<LearningMaterialItem>()
        val seenIds = hashSetOf<String>()
        val quarantinedEntries = JSONArray()

        for (i in 0 until arr.length()) {
            val rawElem = runCatching { arr.get(i) }.getOrNull()
            val obj = rawElem as? JSONObject
            if (obj == null) {
                quarantinedEntries.put(
                    JSONObject()
                        .put("index", i)
                        .put("reason", "element_not_json_object")
                        .put("raw", rawElem?.toString() ?: "null")
                )
                continue
            }
            val parsed = parseMaterialStrict(obj)
            if (parsed.isFailure) {
                quarantinedEntries.put(
                    JSONObject()
                        .put("index", i)
                        .put("reason", parsed.exceptionOrNull()?.message ?: "parse_error")
                        .put("raw", obj)
                )
                continue
            }
            val item = parsed.getOrThrow()
            if (!seenIds.add(item.id)) {
                quarantinedEntries.put(
                    JSONObject()
                        .put("index", i)
                        .put("reason", "duplicate_material_id:${item.id}")
                        .put("raw", obj)
                )
                continue
            }
            parsedItems.add(item)
        }

        // 건수 불변식 검증: 전체 원소 수 == 정상 파싱 + 격리 항목
        check(parsedItems.size + quarantinedEntries.length() == arr.length()) {
            "Legacy import count mismatch"
        }

        val sanitized = sanitizeMaterialLinks(parsedItems)
        val existingMaterialIds = dao.getAllLearningMaterialsOnce().mapTo(hashSetOf()) { it.id }
        val existingRecordIds = dao.getAllLearningRecordsOnce().mapTo(hashSetOf()) { it.id }

        val conflicts = JSONArray()
        val materialsToInsert = mutableListOf<LearningMaterialEntity>()
        val relationsToInsert = mutableListOf<LearningMaterialRelationEntity>()
        val recordsToInsert = mutableListOf<LearningRecordEntity>()

        for (item in sanitized) {
            if (item.id in existingMaterialIds) {
                conflicts.put(
                    JSONObject()
                        .put("type", "material_id_conflict_kept_existing_room")
                        .put("id", item.id)
                )
            } else {
                // v18+: studyLogsJson은 빈 배열("[]")로 저장하고 학습 기록은 learning_records 단일 원본에 저장
                materialsToInsert.add(LearningMaterialEntityCodec.toEntity(item, includeStudyLogsJson = false))
            }

            relationsToInsert.addAll(
                buildMaterialRelationsFor(item, item.createdAt.takeIf { it > 0L } ?: now)
            )

            for (log in item.studyLogs) {
                if (log.id in existingRecordIds) {
                    conflicts.put(
                        JSONObject()
                            .put("type", "record_id_conflict_kept_existing_room")
                            .put("id", log.id)
                    )
                } else {
                    recordsToInsert.add(studyLogToLearningRecordEntity(item, log))
                }
            }
        }

        if (quarantinedEntries.length() > 0) {
            runCatching {
                File(artifactDir, QUARANTINE_FILE_NAME).writeText(
                    JSONObject()
                        .put("timestamp", now)
                        .put("quarantinedCount", quarantinedEntries.length())
                        .put("entries", quarantinedEntries)
                        .toString(2),
                    Charsets.UTF_8
                )
            }
        }

        val finalStatus = if (quarantinedEntries.length() == 0) {
            MigrationStateStatus.COMPLETED
        } else {
            MigrationStateStatus.COMPLETED_WITH_ISSUES
        }

        val detailsJson = JSONObject()
            .put("totalSourceItems", arr.length())
            .put("parsedValidCount", sanitized.size)
            .put("insertedMaterialsCount", materialsToInsert.size)
            .put("insertedRecordsCount", recordsToInsert.size)
            .put("quarantinedCount", quarantinedEntries.length())
            .put("conflictCount", conflicts.length())
            .put("conflicts", conflicts)
            .toString()

        writeReportFile(artifactDir, detailsJson)

        val migrationState = MigrationStateEntity(
            key = MIGRATION_KEY_PROGRESS_V2,
            status = finalStatus,
            migratedCount = sanitized.size,
            quarantinedCount = quarantinedEntries.length(),
            detailsJson = detailsJson,
            updatedAt = now
        )

        dao.applyLegacyImportAtomic(
            materials = materialsToInsert,
            relations = relationsToInsert,
            records = recordsToInsert,
            migrationState = migrationState
        )

        backfillExistingRelationsAndRecords(dao)
        markLegacyPrefIfCompleted(appContext, true)

        LegacyImportResult(
            status = finalStatus,
            migratedCount = sanitized.size,
            quarantinedCount = quarantinedEntries.length(),
            conflictCount = conflicts.length()
        )
    }

    suspend fun backfillExistingRelationsAndRecords(dao: SubjectManagementDao) {
        val now = System.currentTimeMillis()
        val allMaterialEntities = dao.getAllLearningMaterialsOnce()
        val existingRelationsByMat = dao.getAllRelationsOnce().groupBy { it.materialId }
        val records = dao.getAllLearningRecordsOnce()
        val existingRecordsById = records.associateBy { it.id }
        val existingRecordSubjectKeys = dao.getAllRecordSubjectsOnce()
            .mapTo(hashSetOf()) { it.recordId to it.subjectId }

        val relationsToInsert = mutableListOf<LearningMaterialRelationEntity>()
        val recordsToUpsert = mutableListOf<LearningRecordEntity>()
        val linksToInsert = mutableListOf<LearningRecordSubjectEntity>()

        for (entity in allMaterialEntities) {
            val domain = LearningMaterialEntityCodec.toDomain(entity)
            if (domain.selectedSubjectIds.isNotEmpty() && existingRelationsByMat[domain.id].isNullOrEmpty()) {
                relationsToInsert.addAll(
                    buildMaterialRelationsFor(domain, domain.createdAt.takeIf { it > 0L } ?: now)
                )
            }
            // 미처 이전되지 못한 studyLogsJson 잔여분도 1회 보정
            val legacyJsonLogs = LearningMaterialEntityCodec.extractLegacyStudyLogsFromJson(
                entity.studyLogsJson,
                entity.createdAt
            )
            for (log in legacyJsonLogs) {
                val existing = existingRecordsById[log.id]
                val resolvedDate = log.date.trim().ifEmpty {
                    if (log.createdAt > 0L) formatLearningKstDate(log.createdAt) else formatLearningKstDate(now)
                }
                val resolvedMemo = log.memo.trim().takeIf { it.isNotEmpty() }
                if (existing == null) {
                    val rec = studyLogToLearningRecordEntity(domain, log)
                    recordsToUpsert.add(rec)
                    rec.allSubjectIds.forEach { sid ->
                        if ((rec.id to sid) !in existingRecordSubjectKeys) {
                            linksToInsert.add(LearningRecordSubjectEntity(rec.id, sid))
                        }
                    }
                } else if ((existing.logDate.isBlank() && resolvedDate.isNotBlank()) ||
                    (existing.memo.isNullOrBlank() && resolvedMemo != null)
                ) {
                    recordsToUpsert.add(
                        existing.copy(
                            logDate = existing.logDate.ifBlank { resolvedDate },
                            memo = existing.memo ?: resolvedMemo
                        )
                    )
                }
            }
        }

        records.forEach { rec ->
            if (rec.logDate.isBlank() && rec.createdAt > 0L && recordsToUpsert.none { it.id == rec.id }) {
                recordsToUpsert.add(rec.copy(logDate = formatLearningKstDate(rec.createdAt)))
            }
            rec.allSubjectIds.forEach { sid ->
                if ((rec.id to sid) !in existingRecordSubjectKeys) {
                    linksToInsert.add(LearningRecordSubjectEntity(rec.id, sid))
                }
            }
        }

        if (relationsToInsert.isNotEmpty()) {
            dao.insertRelationsIgnore(relationsToInsert)
        }
        if (recordsToUpsert.isNotEmpty()) {
            dao.upsertLearningRecordsWithSubjects(recordsToUpsert)
        }
        if (linksToInsert.isNotEmpty()) {
            dao.upsertRecordSubjects(linksToInsert)
        }
    }

    private fun ensureBackupCopy(targetFile: File, content: String) {
        runCatching {
            targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            if (!targetFile.exists() || targetFile.length() == 0L) {
                targetFile.writeText(content, Charsets.UTF_8)
            }
        }
    }

    private fun writeReportFile(dir: File, content: String) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            File(dir, REPORT_FILE_NAME).writeText(content, Charsets.UTF_8)
        }
    }

    private fun markLegacyPrefIfCompleted(context: Context, completed: Boolean) {
        context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LEGACY_MIGRATED_PREF, completed)
            .apply()
    }

    // =========================================================================
    // 공용 JSON 직렬화/역직렬화 & 무결성 정규화 (Importer + 테스트용 파일 모드 공용)
    // =========================================================================

    fun parseMaterialStrict(obj: JSONObject): Result<LearningMaterialItem> = runCatching {
        val id = obj.optString("id").trim()
        require(id.isNotEmpty()) { "missing_id" }

        val rawType = obj.optString("materialType", MaterialType.COURSE.name)
        val type = MaterialType.entries.firstOrNull { it.name == rawType }
            ?: if (!obj.has("materialType")) MaterialType.COURSE else error("invalid_materialType:$rawType")

        val totalCountRaw = obj.opt("totalCount")
        if (totalCountRaw != null && totalCountRaw != JSONObject.NULL && totalCountRaw !is Number) {
            error("invalid_totalCount")
        }

        val presetKindsArr = obj.optJSONArray("presetKinds") ?: JSONArray()
        val presetKinds = linkedSetOf<MaterialKindPreset>()
        for (i in 0 until presetKindsArr.length()) {
            runCatching { MaterialKindPreset.valueOf(presetKindsArr.getString(i)) }
                .getOrNull()
                ?.let { presetKinds.add(it) }
        }

        val areasArr = obj.optJSONArray("selectedAreas") ?: JSONArray()
        val selectedAreas = linkedSetOf<ExamAreaId>()
        for (i in 0 until areasArr.length()) {
            runCatching { ExamAreaId.valueOf(areasArr.getString(i)) }
                .getOrNull()
                ?.let { selectedAreas.add(it) }
        }

        val subjectsArr = obj.optJSONArray("selectedSubjectIds") ?: JSONArray()
        val selectedSubjects = linkedSetOf<String>()
        for (i in 0 until subjectsArr.length()) {
            subjectsArr.optString(i).takeIf { it.isNotBlank() }?.let { selectedSubjects.add(it) }
        }

        val chaptersMap = linkedMapOf<String, List<String>>()
        val chaptersObj = obj.optJSONObject("selectedChapterIdsBySubject")
        if (chaptersObj != null) {
            val keys = chaptersObj.keys()
            while (keys.hasNext()) {
                val subjId = keys.next()
                val chArr = chaptersObj.optJSONArray(subjId) ?: JSONArray()
                val chList = mutableListOf<String>()
                for (i in 0 until chArr.length()) {
                    chArr.optString(i).takeIf { it.isNotBlank() }?.let { chList.add(it) }
                }
                chaptersMap[subjId] = chList
            }
        }

        val linkedArr = obj.optJSONArray("linkedMaterialIds") ?: JSONArray()
        val linkedIds = mutableListOf<String>()
        for (i in 0 until linkedArr.length()) {
            linkedArr.optString(i).takeIf { it.isNotBlank() }?.let { linkedIds.add(it) }
        }

        val logsArr = obj.optJSONArray("studyLogs") ?: JSONArray()
        val logs = mutableListOf<StudyLogEntry>()
        for (i in 0 until logsArr.length()) {
            val lObj = logsArr.optJSONObject(i) ?: continue
            val logId = lObj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val createdAt = lObj.optLong("createdAt", System.currentTimeMillis())
            val rawDate = lObj.optString("date", "").trim()
            logs.add(
                StudyLogEntry(
                    id = logId,
                    date = rawDate,
                    amountStudied = lObj.optInt("amountStudied", 0),
                    studyDurationMinutes = lObj.optInt("studyDurationMinutes", 0),
                    studyContent = lObj.optString("studyContent", ""),
                    memo = lObj.optString("memo", ""),
                    createdAt = createdAt
                )
            )
        }

        val titleLinkedSourceId = if (obj.has("titleLinkedSourceId") && !obj.isNull("titleLinkedSourceId")) {
            obj.optString("titleLinkedSourceId").takeIf { it.isNotBlank() }
        } else {
            null
        }

        val quickTargets = if (obj.has("quickActionTargets")) {
            val arr = obj.optJSONArray("quickActionTargets") ?: JSONArray()
            val set = linkedSetOf<QuickProgressTarget>()
            for (i in 0 until arr.length()) {
                QuickProgressTarget.fromKey(arr.optString(i))?.let { set.add(it) }
            }
            set
        } else {
            setOf(QuickProgressTarget.MAIN)
        }

        val seriesObj = obj.optJSONObject("seriesConfig")
        val seriesConfig = if (seriesObj != null && seriesObj.optBoolean("enabled", false)) {
            val seasonsArr = seriesObj.optJSONArray("seasons") ?: JSONArray()
            val seasons = mutableListOf<SeriesSeasonSpec>()
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                val sId = sObj.optString("id").takeIf { it.isNotBlank() } ?: "season_${i + 1}"
                val sTotal = sObj.optInt("totalUnits", 1).coerceAtLeast(1)
                val compArr = sObj.optJSONArray("completedUnitIndices") ?: JSONArray()
                val compSet = linkedSetOf<Int>()
                for (j in 0 until compArr.length()) {
                    val idx = compArr.optInt(j, -1)
                    if (idx in 1..sTotal) compSet.add(idx)
                }
                seasons.add(
                    SeriesSeasonSpec(
                        id = sId,
                        name = sObj.optString("name", ""),
                        totalUnits = sTotal,
                        completedUnitIndices = compSet
                    )
                )
            }
            MaterialSeriesConfig(
                enabled = true,
                seriesName = seriesObj.optString("seriesName", ""),
                unitPreset = EpisodeUnitPreset.fromKey(seriesObj.optString("unitPreset")),
                customUnitLabel = seriesObj.optString("customUnitLabel", ""),
                unitPrefix = seriesObj.optString("unitPrefix", ""),
                seasons = seasons
            )
        } else {
            null
        }

        val hasSeries = seriesConfig?.enabled == true && seriesConfig.totalUnitsCount > 0
        val parsedProblemTotal = obj.optInt("problemTotalCount", 0).coerceAtLeast(0)
        val parsedTotal = obj.optInt("totalCount", if (hasSeries || parsedProblemTotal > 0) 0 else 1)
            .let { if (hasSeries || parsedProblemTotal > 0) it.coerceAtLeast(0) else it.coerceAtLeast(1) }

        LearningMaterialItem(
            id = id,
            materialType = type,
            title = obj.optString("title", ""),
            titleLinkedSourceId = titleLinkedSourceId,
            institution = obj.optString("institution", ""),
            instructor = obj.optString("instructor", ""),
            totalCount = parsedTotal,
            completedCount = obj.optInt("completedCount", 0).coerceIn(0, parsedTotal),
            problemTotalCount = parsedProblemTotal,
            problemCompletedCount = obj.optInt("problemCompletedCount", 0).coerceAtLeast(0),
            quickActionTargets = quickTargets,
            seriesConfig = seriesConfig,
            presetKinds = presetKinds,
            customKind = obj.optString("customKind", ""),
            selectedAreas = selectedAreas,
            selectedSubjectIds = selectedSubjects,
            selectedChapterIdsBySubject = chaptersMap,
            linkedMaterialIds = linkedIds,
            studyLogs = logs,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    fun sanitizeMaterialLinks(items: List<LearningMaterialItem>): List<LearningMaterialItem> {
        val validIds = items.mapTo(hashSetOf()) { it.id }
        return items.map { item ->
            val filteredLinks = item.linkedMaterialIds
                .filter { it in validIds && it != item.id }
                .distinct()
            val validTitleSourceId = item.titleLinkedSourceId?.takeIf {
                it in filteredLinks && it != item.id
            }
            if (filteredLinks != item.linkedMaterialIds || validTitleSourceId != item.titleLinkedSourceId) {
                item.copy(
                    linkedMaterialIds = filteredLinks,
                    titleLinkedSourceId = validTitleSourceId
                )
            } else {
                item
            }
        }
    }
}
