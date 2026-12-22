package com.example.data.local

import android.content.Context
import androidx.room.withTransaction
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
import com.example.data.model.subject.MigrationQuarantineEntity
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
import java.util.concurrent.atomic.AtomicInteger

enum class ImportMode {
    NORMAL,
    RETRY_FAILED,
    REPROCESS_QUARANTINED,
    VERIFY_ONLY
}

data class MigrationVerificationReport(
    val remainingLegacyLogMaterials: Int = 0,
    val missingRecordSubjectLinks: Int = 0,
    val plansMissingItems: Int = 0,
    val unresolvedQuarantines: Int = 0
) {
    val isClean: Boolean
        get() = remainingLegacyLogMaterials == 0 &&
            missingRecordSubjectLinks == 0 &&
            plansMissingItems == 0 &&
            unresolvedQuarantines == 0
}

data class LegacyImportResult(
    val status: String,
    val migratedCount: Int = 0,
    val quarantinedCount: Int = 0,
    val conflictCount: Int = 0,
    val v1Archived: Boolean = false,
    val message: String? = null,
    val verificationReport: MigrationVerificationReport? = null
)

/**
 * 앱 시작 시 백그라운드에서 실행되는 레거시 진도 JSON -> Room 통합 이관기.
 *
 * - 작업별 버전 키(`progress_json_v2`, `relations_records_backfill_v1`, `legacy_study_logs_cleanup_v1`)를
 *   관리해 완료 이후 재실행 시 전체 테이블 재스캔을 수행하지 않습니다.
 * - 부분 손상/충돌 항목은 DB 테이블(`migration_quarantine`)에 원본과 함께 격리하며(내보내기 파일 병행 지원),
 *   Logcat에는 원문 페이로드를 출력하지 않습니다.
 * - `ImportMode`(`NORMAL`, `RETRY_FAILED`, `REPROCESS_QUARANTINED`, `VERIFY_ONLY`)를 지원합니다.
 */
object LegacyProgressImporter {

    const val MIGRATION_KEY_PROGRESS_V2 = "progress_json_v2"
    const val MIGRATION_KEY_RELATIONS_BACKFILL_V1 = "relations_records_backfill_v1"
    const val MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1 = "legacy_study_logs_cleanup_v1"
    const val MIGRATION_KEY_MEMO_BACKFILL_V1 = "legacy_memo_backfill_v1"

    const val STORE_FILE_NAME = "progress_management_store.json"
    const val BACKUP_FILE_NAME = "progress_management_store.json.bak"
    const val V1_BACKUP_FILE_NAME = "progress_management_store.v1.bak"
    const val V1_ARCHIVE_FILE_NAME = "legacy_v1_archive.json"
    const val QUARANTINE_FILE_NAME = "legacy_import_quarantine.json"
    const val REPORT_FILE_NAME = "legacy_import_report.json"

    private const val LEGACY_PREFS_NAME = "learning_migration_prefs"
    private const val KEY_LEGACY_MIGRATED_PREF = "progress_json_v2_migrated_to_room"

    // 테스트 및 진단용 실행 횟수 카운터 (완료 후 재시작 시 0회 확인용)
    private val backfillScanCounter = AtomicInteger(0)

    fun getBackfillExecutionCountForTesting(): Int = backfillScanCounter.get()

    fun resetExecutionCountersForTesting() {
        backfillScanCounter.set(0)
    }

    suspend fun importIfNeeded(
        context: Context,
        db: AppDatabase,
        legacyFile: File = File(context.applicationContext.filesDir, STORE_FILE_NAME),
        forceReverify: Boolean
    ): LegacyImportResult = importIfNeeded(
        context = context,
        db = db,
        legacyFile = legacyFile,
        mode = if (forceReverify) ImportMode.RETRY_FAILED else ImportMode.NORMAL
    )

    suspend fun importIfNeeded(
        context: Context,
        db: AppDatabase,
        legacyFile: File = File(context.applicationContext.filesDir, STORE_FILE_NAME),
        mode: ImportMode = ImportMode.NORMAL
    ): LegacyImportResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val dao = db.subjectManagementDao()
        val now = System.currentTimeMillis()
        val artifactDir = legacyFile.parentFile ?: appContext.filesDir

        if (mode == ImportMode.VERIFY_ONLY) {
            val report = verifyConsistency(dao)
            val unresolved = report.unresolvedQuarantines
            return@withContext LegacyImportResult(
                status = if (report.isClean) MigrationStateStatus.COMPLETED else MigrationStateStatus.COMPLETED_WITH_ISSUES,
                quarantinedCount = unresolved,
                verificationReport = report
            )
        }

        if (mode == ImportMode.REPROCESS_QUARANTINED) {
            val resolvedCount = reprocessQuarantinedRows(db, dao, now)
            val cleanupCount = reconcileRemainingLegacyMaterialLogs(db, dao, now)
            val report = verifyConsistency(dao)
            return@withContext LegacyImportResult(
                status = if (report.isClean) MigrationStateStatus.COMPLETED else MigrationStateStatus.COMPLETED_WITH_ISSUES,
                migratedCount = resolvedCount + cleanupCount,
                quarantinedCount = report.unresolvedQuarantines,
                verificationReport = report
            )
        }

        if (mode == ImportMode.NORMAL) {
            val existingState = dao.getMigrationState(MIGRATION_KEY_PROGRESS_V2)
            if (existingState != null &&
                (existingState.status == MigrationStateStatus.COMPLETED ||
                    existingState.status == MigrationStateStatus.COMPLETED_WITH_ISSUES)
            ) {
                runVersionedFollowUpIfNeeded(db, dao, legacyFile, force = false, now = now)
                val unresolvedDbQuarantines = dao.getUnresolvedQuarantineCountOnce()
                return@withContext LegacyImportResult(
                    status = existingState.status,
                    migratedCount = existingState.migratedCount,
                    quarantinedCount = maxOf(existingState.quarantinedCount, unresolvedDbQuarantines)
                )
            }
        }

        if (!legacyFile.exists() || legacyFile.length() == 0L) {
            runVersionedFollowUpIfNeeded(
                db = db,
                dao = dao,
                legacyFile = legacyFile,
                force = (mode == ImportMode.RETRY_FAILED),
                now = now
            )
            val unresolvedDbQuarantines = dao.getUnresolvedQuarantineCountOnce()
            val status = if (unresolvedDbQuarantines == 0) {
                MigrationStateStatus.COMPLETED
            } else {
                MigrationStateStatus.COMPLETED_WITH_ISSUES
            }
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = status,
                migratedCount = 0,
                quarantinedCount = unresolvedDbQuarantines,
                detailsJson = JSONObject().put("reason", "no_legacy_file").toString(),
                updatedAt = now
            )
            dao.upsertMigrationState(state)
            markLegacyPrefIfCompleted(appContext, true)
            return@withContext LegacyImportResult(
                status = status,
                quarantinedCount = unresolvedDbQuarantines
            )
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
            val qEntity = MigrationQuarantineEntity(
                id = "q_${MIGRATION_KEY_PROGRESS_V2}_root_parse",
                migrationKey = MIGRATION_KEY_PROGRESS_V2,
                sourceType = "LEGACY_JSON_STORE",
                sourceId = legacyFile.name,
                sourcePayload = rawText,
                errorCode = "LEGACY_STORE_JSON_PARSE_FAILED",
                errorMessage = e.message ?: "JSON parse failed",
                createdAt = now
            )
            runCatching { dao.upsertQuarantine(qEntity) }
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.FAILED,
                quarantinedCount = 1,
                detailsJson = JSONObject()
                    .put("error", "json_parse_failed")
                    .put("message", e.message ?: "")
                    .toString(),
                updatedAt = now
            )
            dao.upsertMigrationState(state)
            return@withContext LegacyImportResult(
                status = MigrationStateStatus.FAILED,
                quarantinedCount = 1,
                message = "Legacy JSON parse failed: ${e.message}"
            )
        }

        val schemaVersion = root.optInt("schemaVersion", 1)
        if (schemaVersion < 2 || !root.has("materials")) {
            // Schema v1 데이터는 절대 삭제하지 않고 아카이브/백업본만 보존
            ensureBackupCopy(File(artifactDir, V1_BACKUP_FILE_NAME), rawText)
            ensureBackupCopy(File(artifactDir, V1_ARCHIVE_FILE_NAME), rawText)
            runVersionedFollowUpIfNeeded(
                db = db,
                dao = dao,
                legacyFile = legacyFile,
                force = (mode == ImportMode.RETRY_FAILED),
                now = now
            )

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
            val qEntity = MigrationQuarantineEntity(
                id = "q_${MIGRATION_KEY_PROGRESS_V2}_materials_not_array",
                migrationKey = MIGRATION_KEY_PROGRESS_V2,
                sourceType = "LEGACY_JSON_STORE",
                sourceId = legacyFile.name,
                sourcePayload = rawText,
                errorCode = "LEGACY_STORE_MATERIALS_NOT_ARRAY",
                errorMessage = "materials is not a JSONArray",
                createdAt = now
            )
            runCatching { dao.upsertQuarantine(qEntity) }
            val state = MigrationStateEntity(
                key = MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.FAILED,
                quarantinedCount = 1,
                detailsJson = JSONObject().put("error", "materials_not_array").toString(),
                updatedAt = now
            )
            dao.upsertMigrationState(state)
            return@withContext LegacyImportResult(
                status = MigrationStateStatus.FAILED,
                quarantinedCount = 1,
                message = "Invalid materials array in legacy store"
            )
        }

        val parsedItems = mutableListOf<LearningMaterialItem>()
        val seenIds = hashSetOf<String>()
        val quarantinedEntries = JSONArray()
        val quarantineEntities = mutableListOf<MigrationQuarantineEntity>()

        for (i in 0 until arr.length()) {
            val rawElem = runCatching { arr.get(i) }.getOrNull()
            val obj = rawElem as? JSONObject
            if (obj == null) {
                val payload = rawElem?.toString() ?: "null"
                quarantinedEntries.put(
                    JSONObject()
                        .put("index", i)
                        .put("reason", "element_not_json_object")
                        .put("raw", payload)
                )
                quarantineEntities.add(
                    MigrationQuarantineEntity(
                        id = "q_${MIGRATION_KEY_PROGRESS_V2}_idx_${i}_not_object",
                        migrationKey = MIGRATION_KEY_PROGRESS_V2,
                        sourceType = "LEGACY_JSON_MATERIAL",
                        sourceId = "index:$i",
                        sourcePayload = payload,
                        errorCode = "ELEMENT_NOT_JSON_OBJECT",
                        errorMessage = "Element at index $i is not a JSON object",
                        createdAt = now
                    )
                )
                continue
            }
            val parsed = parseMaterialStrict(obj)
            if (parsed.isFailure) {
                val reason = parsed.exceptionOrNull()?.message ?: "parse_error"
                quarantinedEntries.put(
                    JSONObject()
                        .put("index", i)
                        .put("reason", reason)
                        .put("raw", obj)
                )
                quarantineEntities.add(
                    MigrationQuarantineEntity(
                        id = "q_${MIGRATION_KEY_PROGRESS_V2}_idx_${i}_parse_error",
                        migrationKey = MIGRATION_KEY_PROGRESS_V2,
                        sourceType = "LEGACY_JSON_MATERIAL",
                        sourceId = obj.optString("id").takeIf { it.isNotBlank() } ?: "index:$i",
                        sourcePayload = obj.toString(),
                        errorCode = "MATERIAL_PARSE_FAILED",
                        errorMessage = reason,
                        createdAt = now
                    )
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
                quarantineEntities.add(
                    MigrationQuarantineEntity(
                        id = "q_${MIGRATION_KEY_PROGRESS_V2}_idx_${i}_dup_${item.id}",
                        migrationKey = MIGRATION_KEY_PROGRESS_V2,
                        sourceType = "LEGACY_JSON_MATERIAL",
                        sourceId = item.id,
                        sourcePayload = obj.toString(),
                        errorCode = "DUPLICATE_MATERIAL_ID",
                        errorMessage = "Duplicate material id '${item.id}'",
                        createdAt = now
                    )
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

        db.withTransaction {
            dao.applyLegacyImportAtomic(
                materials = materialsToInsert,
                relations = relationsToInsert,
                records = recordsToInsert,
                migrationState = migrationState
            )
            if (quarantineEntities.isNotEmpty()) {
                dao.upsertQuarantines(quarantineEntities)
            }
        }

        runVersionedFollowUpIfNeeded(
            db = db,
            dao = dao,
            legacyFile = legacyFile,
            force = true,
            now = now
        )
        markLegacyPrefIfCompleted(appContext, true)

        val unresolvedCount = maxOf(quarantinedEntries.length(), dao.getUnresolvedQuarantineCountOnce())
        LegacyImportResult(
            status = if (unresolvedCount == 0 && finalStatus == MigrationStateStatus.COMPLETED) {
                MigrationStateStatus.COMPLETED
            } else {
                MigrationStateStatus.COMPLETED_WITH_ISSUES
            },
            migratedCount = sanitized.size,
            quarantinedCount = unresolvedCount,
            conflictCount = conflicts.length()
        )
    }

    private suspend fun runVersionedFollowUpIfNeeded(
        db: AppDatabase,
        dao: SubjectManagementDao,
        legacyFile: File,
        force: Boolean,
        now: Long
    ) {
        val backfillState = dao.getMigrationState(MIGRATION_KEY_RELATIONS_BACKFILL_V1)
        val cleanupState = dao.getMigrationState(MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1)
        val backfillDone = !force && backfillState?.status == MigrationStateStatus.COMPLETED
        val cleanupDone = !force && cleanupState?.status == MigrationStateStatus.COMPLETED

        if (!backfillDone) {
            backfillExistingRelationsAndRecords(dao)
            dao.upsertMigrationState(
                MigrationStateEntity(
                    key = MIGRATION_KEY_RELATIONS_BACKFILL_V1,
                    status = MigrationStateStatus.COMPLETED,
                    migratedCount = 0,
                    quarantinedCount = 0,
                    detailsJson = JSONObject().put("version", 1).toString(),
                    updatedAt = now
                )
            )
        }

        if (!cleanupDone) {
            val remainingBefore = dao.countMaterialsWithLegacyLogs()
            val cleanedCount = if (remainingBefore > 0) {
                reconcileRemainingLegacyMaterialLogs(db, dao, now)
            } else {
                0
            }
            val remainingAfter = dao.countMaterialsWithLegacyLogs()
            val cleanupStatus = if (remainingAfter == 0) {
                MigrationStateStatus.COMPLETED
            } else {
                MigrationStateStatus.COMPLETED_WITH_ISSUES
            }
            dao.upsertMigrationState(
                MigrationStateEntity(
                    key = MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1,
                    status = cleanupStatus,
                    migratedCount = cleanedCount,
                    quarantinedCount = remainingAfter,
                    detailsJson = JSONObject()
                        .put("cleanedMaterials", cleanedCount)
                        .put("remainingMaterials", remainingAfter)
                        .toString(),
                    updatedAt = now
                )
            )
        }

        restoreLegacyMemosIfNeeded(db, dao, legacyFile, now)
    }

    /**
     * DB v16 앱은 자료 학습 로그를 memo 없이 learning_records에 같은 ID로 미리 저장했으므로,
     * ID가 겹치는 기록을 건너뛰는 1차 이관만으로는 JSON의 메모가 Room에 옮겨지지 않습니다.
     * 원본 JSON을 읽어 비어 있는 memo만 채웁니다. 삭제된 기록은 되살리지 않습니다.
     *
     * 사용자가 이후에 비운 값이 다시 채워지지 않도록 `force`와 무관하게 1회만 실행합니다.
     */
    private suspend fun restoreLegacyMemosIfNeeded(
        db: AppDatabase,
        dao: SubjectManagementDao,
        legacyFile: File,
        now: Long
    ) {
        val state = dao.getMigrationState(MIGRATION_KEY_MEMO_BACKFILL_V1)
        if (state?.status == MigrationStateStatus.COMPLETED) return

        val sources = listOf(File(legacyFile.parentFile, BACKUP_FILE_NAME), legacyFile)
            .filter { it.exists() && it.length() > 0L }
        val root = sources.firstNotNullOfOrNull { file ->
            runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull()
        }
        // 파일은 있는데 읽지 못하면 완료로 표시하지 않고 다음 실행에서 다시 시도
        if (sources.isNotEmpty() && root == null) return

        var restoredCount = 0
        db.withTransaction {
            val materials = root?.optJSONArray("materials") ?: JSONArray()
            for (i in 0 until materials.length()) {
                val material = materials.optJSONObject(i) ?: continue
                val materialId = material.optString("id").trim()
                val logs = material.optJSONArray("studyLogs") ?: continue
                val parsed = LegacyStudyLogParser.parse(
                    rawStudyLogsJson = logs.toString(),
                    materialId = materialId,
                    fallbackCreatedAt = material.optLong("createdAt", 0L)
                )
                for (log in parsed.valid.map { it.entry }) {
                    if (log.memo.isNotBlank()) {
                        restoredCount += dao.fillBlankLearningRecordMemo(log.id, materialId, log.memo)
                    }
                }
            }
            dao.upsertMigrationState(
                MigrationStateEntity(
                    key = MIGRATION_KEY_MEMO_BACKFILL_V1,
                    status = MigrationStateStatus.COMPLETED,
                    migratedCount = restoredCount,
                    quarantinedCount = 0,
                    detailsJson = JSONObject().put("restoredMemos", restoredCount).toString(),
                    updatedAt = now
                )
            )
        }
    }

    suspend fun backfillExistingRelationsAndRecords(dao: SubjectManagementDao) {
        backfillScanCounter.incrementAndGet()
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
        val quarantinesToInsert = mutableListOf<MigrationQuarantineEntity>()

        for (entity in allMaterialEntities) {
            val domain = LearningMaterialEntityCodec.toDomain(entity)
            if (domain.selectedSubjectIds.isNotEmpty() && existingRelationsByMat[domain.id].isNullOrEmpty()) {
                relationsToInsert.addAll(
                    buildMaterialRelationsFor(domain, domain.createdAt.takeIf { it > 0L } ?: now)
                )
            }
            // 미처 이전되지 못한 studyLogsJson 잔여분을 엄격 파서로 보정
            val parsedLogs = LegacyStudyLogParser.parse(
                rawStudyLogsJson = entity.studyLogsJson,
                materialId = entity.id,
                fallbackCreatedAt = entity.createdAt
            )
            for (q in parsedLogs.quarantined) {
                quarantinesToInsert.add(
                    MigrationQuarantineEntity(
                        id = "q_log_${entity.id}_${q.index}_${q.errorCode}",
                        migrationKey = MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1,
                        sourceType = "LEGACY_STUDY_LOGS_JSON",
                        sourceId = entity.id,
                        sourcePayload = q.rawPayload,
                        errorCode = q.errorCode,
                        errorMessage = q.errorMessage,
                        createdAt = now
                    )
                )
            }
            for (parsed in parsedLogs.valid) {
                val log = parsed.entry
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
                } else {
                    val incomingContent = log.studyContent.trim().ifBlank { resolvedMemo.orEmpty() }
                    val existingContent = existing.content?.trim().orEmpty()
                    val existingMemo = existing.memo?.trim().orEmpty()
                    if ((existing.logDate.isNotBlank() && resolvedDate.isNotBlank() && existing.logDate != resolvedDate) ||
                        (existingMemo.isNotEmpty() && !resolvedMemo.isNullOrEmpty() && existingMemo != resolvedMemo) ||
                        (existingContent.isNotEmpty() && incomingContent.isNotEmpty() && existingContent != incomingContent)
                    ) {
                        quarantinesToInsert.add(
                            MigrationQuarantineEntity(
                                id = "q_conflict_${entity.id}_${log.id}",
                                migrationKey = MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1,
                                sourceType = "LEGACY_STUDY_LOGS_JSON",
                                sourceId = log.id,
                                sourcePayload = JSONObject()
                                    .put("materialId", entity.id)
                                    .put("id", log.id)
                                    .put("date", resolvedDate)
                                    .put("amountStudied", log.amountStudied)
                                    .put("studyDurationMinutes", log.studyDurationMinutes)
                                    .put("studyContent", log.studyContent)
                                    .put("memo", log.memo)
                                    .put("createdAt", log.createdAt)
                                    .toString(),
                                errorCode = "STUDY_LOG_ID_CONTENT_CONFLICT",
                                errorMessage = "Existing record '${log.id}' has differing fields",
                                createdAt = now
                            )
                        )
                    }
                    if ((existing.logDate.isBlank() && resolvedDate.isNotBlank()) ||
                        (existing.memo.isNullOrBlank() && resolvedMemo != null) ||
                        (existing.content.isNullOrBlank() && incomingContent.isNotEmpty())
                    ) {
                        recordsToUpsert.add(
                            existing.copy(
                                logDate = existing.logDate.ifBlank { resolvedDate },
                                memo = existing.memo ?: resolvedMemo,
                                content = existing.content ?: incomingContent.takeIf { it.isNotEmpty() }
                            )
                        )
                    }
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
        if (quarantinesToInsert.isNotEmpty()) {
            dao.upsertQuarantines(quarantinesToInsert)
        }
    }

    /**
     * `studyLogsJson != '[]'`가 남아 있는 자료만 자료별 트랜잭션으로 안전 이관·검증하고,
     * 검증 통과(valid 모두 존재 && quarantined 0건 && 충돌 0건)한 자료만 JSON을 비웁니다.
     */
    suspend fun reconcileRemainingLegacyMaterialLogs(
        db: AppDatabase,
        dao: SubjectManagementDao,
        now: Long = System.currentTimeMillis()
    ): Int {
        val pendingMaterials = dao.getMaterialsWithLegacyLogs()
        var clearedMaterials = 0

        for (entity in pendingMaterials) {
            val domain = LearningMaterialEntityCodec.toDomain(entity)
            val parsedResult = LegacyStudyLogParser.parse(
                rawStudyLogsJson = entity.studyLogsJson,
                materialId = entity.id,
                fallbackCreatedAt = entity.createdAt
            )
            var conflictDetected = false
            db.withTransaction {
                for (q in parsedResult.quarantined) {
                    dao.upsertQuarantine(
                        MigrationQuarantineEntity(
                            id = "q_log_${entity.id}_${q.index}_${q.errorCode}",
                            migrationKey = MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1,
                            sourceType = "LEGACY_STUDY_LOGS_JSON",
                            sourceId = entity.id,
                            sourcePayload = q.rawPayload,
                            errorCode = q.errorCode,
                            errorMessage = q.errorMessage,
                            createdAt = now
                        )
                    )
                }

                for (parsed in parsedResult.valid) {
                    val log = parsed.entry
                    val rec = studyLogToLearningRecordEntity(domain, log)
                    val existing = dao.getLearningRecordById(rec.id)
                    if (existing == null) {
                        dao.insertLearningRecordsIgnore(listOf(rec))
                    } else {
                        val exContent = existing.content?.trim().orEmpty()
                        val inContent = rec.content?.trim().orEmpty()
                        val exMemo = existing.memo?.trim().orEmpty()
                        val inMemo = rec.memo?.trim().orEmpty()
                        val exDate = existing.logDate.trim()
                        val inDate = rec.logDate.trim()
                        val hasConflict =
                            (exDate.isNotEmpty() && inDate.isNotEmpty() && exDate != inDate) ||
                                (exMemo.isNotEmpty() && inMemo.isNotEmpty() && exMemo != inMemo) ||
                                (exContent.isNotEmpty() && inContent.isNotEmpty() && exContent != inContent)
                        if (hasConflict) {
                            conflictDetected = true
                            dao.upsertQuarantine(
                                MigrationQuarantineEntity(
                                    id = "q_conflict_${entity.id}_${rec.id}",
                                    migrationKey = MIGRATION_KEY_LEGACY_STUDY_LOGS_CLEANUP_V1,
                                    sourceType = "LEGACY_STUDY_LOGS_JSON",
                                    sourceId = rec.id,
                                    sourcePayload = JSONObject()
                                        .put("materialId", entity.id)
                                        .put("id", log.id)
                                        .put("date", log.date)
                                        .put("amountStudied", log.amountStudied)
                                        .put("studyDurationMinutes", log.studyDurationMinutes)
                                        .put("studyContent", log.studyContent)
                                        .put("memo", log.memo)
                                        .put("createdAt", log.createdAt)
                                        .toString(),
                                    errorCode = "STUDY_LOG_ID_CONTENT_CONFLICT",
                                    errorMessage = "Existing record '${rec.id}' differs from legacy log",
                                    createdAt = now
                                )
                            )
                        }
                        dao.fillLearningRecordBlankFields(
                            recordId = rec.id,
                            logDate = rec.logDate,
                            memo = rec.memo,
                            content = rec.content,
                            materialTitleSnapshot = rec.materialTitleSnapshot,
                            subjectId = rec.subjectId,
                            linkedSubjectIdsCsv = rec.linkedSubjectIdsCsv
                        )
                    }
                    val links = rec.allSubjectIds.map { sid ->
                        LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid)
                    }
                    if (links.isNotEmpty()) {
                        dao.upsertRecordSubjects(links)
                    }
                }

                val allValidStored = parsedResult.valid.all { dao.getLearningRecordById(it.entry.id) != null }
                if (allValidStored && parsedResult.quarantined.isEmpty() && !conflictDetected) {
                    dao.clearMaterialLegacyLogs(entity.id)
                    clearedMaterials++
                }
            }
        }
        return clearedMaterials
    }

    suspend fun reprocessQuarantinedRows(
        db: AppDatabase,
        dao: SubjectManagementDao,
        now: Long = System.currentTimeMillis()
    ): Int {
        val unresolved = dao.getUnresolvedQuarantinesOnce()
        if (unresolved.isEmpty()) return 0
        var resolvedCount = 0

        for (item in unresolved) {
            when (item.sourceType) {
                "LEGACY_JSON_MATERIAL" -> {
                    val obj = runCatching { JSONObject(item.sourcePayload) }.getOrNull() ?: continue
                    val parsed = parseMaterialStrict(obj)
                    if (parsed.isSuccess) {
                        val domain = parsed.getOrThrow()
                        db.withTransaction {
                            dao.insertLearningMaterialsIgnore(
                                listOf(LearningMaterialEntityCodec.toEntity(domain, includeStudyLogsJson = false))
                            )
                            val rels = buildMaterialRelationsFor(domain, domain.createdAt.takeIf { it > 0L } ?: now)
                            if (rels.isNotEmpty()) dao.insertRelationsIgnore(rels)
                            val recs = domain.studyLogs.map { studyLogToLearningRecordEntity(domain, it) }
                            if (recs.isNotEmpty()) {
                                dao.insertLearningRecordsIgnore(recs)
                                val links = recs.flatMap { r ->
                                    r.allSubjectIds.map { sid -> LearningRecordSubjectEntity(r.id, sid) }
                                }
                                if (links.isNotEmpty()) dao.upsertRecordSubjects(links)
                            }
                            dao.markQuarantineResolved(item.id, now)
                        }
                        resolvedCount++
                    }
                }
                "LEGACY_STUDY_LOGS_JSON" -> {
                    if (item.errorCode == "STUDY_LOG_ID_CONTENT_CONFLICT") {
                        // 충돌 항목은 기록 ID가 DB에 이미 존재하며 내용을 비파괴 확인 후 사용자가 보거나 복구 가능
                        val existing = dao.getLearningRecordById(item.sourceId)
                        if (existing != null) {
                            dao.markQuarantineResolved(item.id, now)
                            resolvedCount++
                        }
                    } else {
                        val mat = dao.getLearningMaterialById(item.sourceId)
                        if (mat == null || mat.studyLogsJson.trim() == "[]") {
                            dao.markQuarantineResolved(item.id, now)
                            resolvedCount++
                        }
                    }
                }
                "BACKUP_ORPHAN_REFERENCE" -> {
                    val resolved = runCatching {
                        val obj = JSONObject(item.sourcePayload)
                        val kind = obj.optString("refKind")
                        val refId = obj.optString("refId")
                        when (kind) {
                            "subjectId" -> dao.getSubjectById(refId) != null
                            "materialId" -> dao.getLearningMaterialById(refId) != null
                            "chapterId" -> dao.getChapterById(refId) != null
                            "planId" -> dao.getStudyPlanById(refId) != null
                            else -> false
                        }
                    }.getOrDefault(false)
                    if (resolved) {
                        dao.markQuarantineResolved(item.id, now)
                        resolvedCount++
                    }
                }
            }
        }
        return resolvedCount
    }

    suspend fun verifyConsistency(dao: SubjectManagementDao): MigrationVerificationReport =
        MigrationVerificationReport(
            remainingLegacyLogMaterials = dao.countMaterialsWithLegacyLogs(),
            missingRecordSubjectLinks = dao.countRecordsMissingSubjectLink(),
            plansMissingItems = dao.countPlansWithSingleLinkMissingItems(),
            unresolvedQuarantines = dao.getUnresolvedQuarantineCountOnce()
        )

    suspend fun exportQuarantinesToFile(
        dao: SubjectManagementDao,
        targetFile: File
    ): File = withContext(Dispatchers.IO) {
        val list = dao.getAllQuarantinesOnce()
        val arr = JSONArray()
        list.forEach { q ->
            arr.put(
                JSONObject().apply {
                    put("id", q.id)
                    put("migrationKey", q.migrationKey)
                    put("sourceType", q.sourceType)
                    put("sourceId", q.sourceId)
                    put("sourcePayload", q.sourcePayload)
                    put("errorCode", q.errorCode)
                    put("errorMessage", q.errorMessage)
                    put("createdAt", q.createdAt)
                    if (q.resolvedAt != null) put("resolvedAt", q.resolvedAt) else put("resolvedAt", JSONObject.NULL)
                }
            )
        }
        val root = JSONObject()
            .put("exportedAt", System.currentTimeMillis())
            .put("count", list.size)
            .put("entries", arr)
            .toString(2)
        targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        targetFile.writeText(root, Charsets.UTF_8)
        targetFile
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

        val matCreatedAt = obj.optLong("createdAt", System.currentTimeMillis())
        val logsArr = obj.optJSONArray("studyLogs")
        val logs: List<StudyLogEntry> = if (logsArr != null) {
            LegacyStudyLogParser.parse(
                rawStudyLogsJson = logsArr.toString(),
                materialId = id,
                fallbackCreatedAt = matCreatedAt
            ).valid.map { it.entry }
        } else {
            emptyList()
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
                val sTotal: Int? = if (sObj.has("totalUnits") && !sObj.isNull("totalUnits")) {
                    sObj.optInt("totalUnits", 0).takeIf { it > 0 }
                } else {
                    null
                }
                val compArr = sObj.optJSONArray("completedUnitIndices") ?: JSONArray()
                val compSet = linkedSetOf<Int>()
                if (sTotal != null) {
                    for (j in 0 until compArr.length()) {
                        val idx = compArr.optInt(j, -1)
                        if (idx in 1..sTotal) compSet.add(idx)
                    }
                }
                val sPageCount = sObj.optInt("pageCount", 0).coerceAtLeast(0)
                val sProblemCount = sObj.optInt("problemCount", 0).coerceAtLeast(0)
                seasons.add(
                    SeriesSeasonSpec(
                        id = sId,
                        name = sObj.optString("name", ""),
                        totalUnits = sTotal,
                        completedUnitIndices = compSet,
                        pageCount = sPageCount,
                        problemCount = sProblemCount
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

        val hasSeries = seriesConfig?.enabled == true && seriesConfig.activeSeasons.isNotEmpty()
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
            createdAt = matCreatedAt,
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
