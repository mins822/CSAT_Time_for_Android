package com.example.update

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BackupHelper
import com.example.data.local.LearningBackupBundle
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// ZIP v2 백업 포맷(data JSON, UTF-8 BOM CSV, README.txt, SHA-256 manifest.json)
// 왕복 복원, 변조 감지 거부 및 구버전 ZIP 하위 호환성 검증 테스트.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupV2IntegrityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportAndImportZipV2_writesManifestCsvJson_andRejectsTamperedArchive() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val targetZip = tempFolder.newFile("backup_v2_test.zip")

        val bundle = LearningBackupBundle(
            subjects = listOf(
                UserSubjectEntity(
                    id = "math_1",
                    curriculumSubjectId = "math_1",
                    areaId = "MATH",
                    name = "수학 I",
                    curriculumId = "KR_2015",
                    sortOrder = 0
                )
            ),
            chapters = listOf(
                SubjectChapterEntity(
                    id = "math_1_ch1",
                    subjectId = "math_1",
                    name = "지수함수와 로그함수",
                    level = 1,
                    sortOrder = 0
                )
            ),
            goals = listOf(
                SubjectGoalEntity(
                    id = "goal_1",
                    subjectId = "math_1",
                    targetDescription = "기출 3회독"
                )
            ),
            relations = listOf(
                LearningMaterialRelationEntity(
                    id = "mat_1__math_1__SUBJECT__ALL",
                    materialId = "mat_1",
                    subjectId = "math_1"
                )
            ),
            chapterProgress = listOf(
                SubjectChapterProgressEntity(
                    id = "math_1__math_1_ch1",
                    subjectId = "math_1",
                    chapterId = "math_1_ch1",
                    status = "IN_PROGRESS",
                    memo = "오답 정리 중"
                )
            ),
            materials = listOf(
                LearningMaterialEntity(
                    id = "mat_1",
                    materialType = "BOOK",
                    title = "뉴런 기출, \"핵심편\"",
                    institution = "메가스터디",
                    instructor = "현우진",
                    totalCount = 100,
                    completedCount = 25
                )
            ),
            records = listOf(
                LearningRecordEntity(
                    id = "rec_1",
                    materialId = "mat_1",
                    materialTitleSnapshot = "뉴런 기출",
                    subjectId = "math_1",
                    linkedSubjectIdsCsv = "math_1",
                    durationSeconds = 3600L,
                    amountStudied = 10,
                    content = "1단원 풀이",
                    createdAt = 1765324800000L,
                    logDate = "2026-12-10",
                    memo = "복습 필요"
                )
            ),
            recordSubjects = listOf(
                LearningRecordSubjectEntity(recordId = "rec_1", subjectId = "math_1")
            ),
            studyPlans = listOf(
                StudyPlanEntity(
                    id = "plan_1",
                    title = "수열 10제",
                    subjectId = "math_1",
                    materialId = "mat_1",
                    plannedDurationMinutes = 45,
                    plannedAmount = 10
                )
            ),
            studyPlanItems = listOf(
                com.example.data.model.subject.StudyPlanItemEntity(
                    id = "item_plan_1",
                    planId = "plan_1",
                    sortOrder = 0,
                    subjectId = "math_1",
                    materialId = "mat_1",
                    targetAmount = 10,
                    targetUnit = "PROBLEM",
                    plannedDurationMinutes = 45
                )
            ),
            migrationQuarantines = listOf(
                com.example.data.model.subject.MigrationQuarantineEntity(
                    id = "q_1",
                    migrationKey = "progress_json_v2",
                    sourceType = "LEGACY_JSON_MATERIAL",
                    sourceId = "mat_bad",
                    sourcePayload = "{}",
                    errorCode = "MISSING_ID",
                    errorMessage = "missing id",
                    createdAt = 1765324800000L
                )
            )
        )

        val result = BackupHelper.exportBackupSelective(
            context = context,
            groups = listOf(SoundGroup(id = 1L, name = "수능 그룹")),
            schedules = listOf(SoundSchedule(id = 1L, groupId = 1L, title = "본령", hour = 8, minute = 40)),
            customSounds = listOf(CustomSound(id = 1L, name = "Chime", uriPath = "builtin_chime", isBuiltIn = true)),
            customUriStr = Uri.fromFile(targetZip).toString(),
            learningData = bundle
        )
        assertTrue(result.success)

        // 1. 엔트리 목록 및 csv/*.csv UTF-8 BOM 확인
        val entryBytes = linkedMapOf<String, ByteArray>()
        ZipInputStream(FileInputStream(targetZip)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryBytes[entry.name] = zis.readBytes()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue("manifest.json" in entryBytes)
        assertTrue("README.txt" in entryBytes)
        assertTrue("data/subjects.json" in entryBytes)
        assertTrue("data/materials.json" in entryBytes)
        assertTrue("data/study_plans.json" in entryBytes)
        assertTrue("data/study_plan_items.json" in entryBytes)
        assertTrue("data/migration_quarantines.json" in entryBytes)
        assertTrue("csv/learning_records.csv" in entryBytes)
        assertTrue("csv/study_plan_items.csv" in entryBytes)

        val materialsCsv = entryBytes.getValue("csv/materials.csv")
        assertEquals(0xEF.toByte(), materialsCsv[0])
        assertEquals(0xBB.toByte(), materialsCsv[1])
        assertEquals(0xBF.toByte(), materialsCsv[2])
        assertTrue(String(materialsCsv, Charsets.UTF_8).contains("\"뉴런 기출, \"\"핵심편\"\"\""))

        // 2. 정상 ZIP peekBackupData 및 importData 라운드트립 검증
        val zipUri = Uri.fromFile(targetZip)
        val peeked = BackupHelper.peekBackupData(context, zipUri)
        assertNotNull(peeked)
        assertNotNull(peeked!!.manifest)
        assertEquals(2, peeked.manifest!!.schemaVersion)
        assertEquals(3, peeked.manifest!!.backupFormatVersion)
        assertEquals(20, peeked.manifest!!.roomDbVersion)
        assertEquals(1, peeked.learningData?.subjects?.size)
        assertEquals("plan_1", peeked.learningData?.studyPlans?.firstOrNull()?.id)
        assertEquals("item_plan_1", peeked.learningData?.studyPlanItems?.firstOrNull()?.id)
        assertEquals("q_1", peeked.learningData?.migrationQuarantines?.firstOrNull()?.id)

        val imported = BackupHelper.importData(context, zipUri)
        assertNotNull(imported)
        assertEquals("2026-12-10", imported!!.learningData?.records?.firstOrNull()?.logDate)
        assertEquals("복습 필요", imported.learningData?.records?.firstOrNull()?.memo)
        assertEquals(1, imported.learningData?.studyPlanItems?.size)
        assertEquals(1, imported.learningData?.migrationQuarantines?.size)

        // data/*.json 이나 csv/*.csv 파일이 음원 폴더에 추출되지 않았는지 확인
        val soundTargetDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
        assertFalse(File(soundTargetDir, "subjects.json").exists())
        assertFalse(File(soundTargetDir, "materials.json").exists())
        assertFalse(File(soundTargetDir, "manifest.json").exists())

        // 3. data/subjects.json 1바이트 변조 시 SHA-256 검증 실패 -> null 반환 검증
        val tamperedZip = tempFolder.newFile("backup_v2_tampered.zip")
        ZipOutputStream(FileOutputStream(tamperedZip)).use { zos ->
            entryBytes.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                if (name == "data/subjects.json") {
                    val modified = String(bytes, Charsets.UTF_8).replace("수학 I", "변조됨").toByteArray(Charsets.UTF_8)
                    zos.write(modified)
                } else {
                    zos.write(bytes)
                }
                zos.closeEntry()
            }
        }
        val tamperedUri = Uri.fromFile(tamperedZip)
        assertNull(BackupHelper.peekBackupData(context, tamperedUri))
        assertNull(BackupHelper.importData(context, tamperedUri))
    }

    @Test
    fun legacyZipWithoutManifest_andOmittedFields_stillRestoresGracefully() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacyZip = tempFolder.newFile("legacy_v3.zip")

        // 구버전 JSON에서 신규 필드(cardDisplayMode, categoryIcon, soundTracks, category 등)가 누락된 상태 시뮬레이션
        val legacyJson = """
            {
              "version": 2,
              "groups": [{"id": 5, "name": "기존 그룹", "isEnabled": true, "colorHex": "#7B61FF", "showGroupCountdown": false, "sortOrder": 0}],
              "schedules": [{"id": 12, "groupId": 5, "title": "구버전 알람", "hour": 8, "minute": 40}],
              "customSounds": [{"id": 3, "name": "Bell", "uriPath": "builtin_bell", "isBuiltIn": true}]
            }
        """.trimIndent()

        // logDate 와 record_subjects 가 누락된 부분 learning JSON 시뮬레이션
        val partialRecordsJson = """
            [
              {
                "id": "rec_partial_1",
                "materialId": "mat_1",
                "subjectId": "math_1",
                "linkedSubjectIdsCsv": "math_1,math_2",
                "durationSeconds": 1800,
                "amountStudied": 5,
                "createdAt": 1795045200000
              }
            ]
        """.trimIndent()

        ZipOutputStream(FileOutputStream(legacyZip)).use { zos ->
            zos.putNextEntry(ZipEntry("alarms_backup.json"))
            zos.write(legacyJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("data/learning_records.json"))
            zos.write(partialRecordsJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val restored = BackupHelper.importData(context, Uri.fromFile(legacyZip))
        assertNotNull(restored)
        assertEquals(1, restored!!.groups.size)
        assertEquals("기존 그룹", restored.groups.first().name)
        assertEquals("PROGRESS_RING", restored.groups.first().cardDisplayMode)
        assertEquals("BELL", restored.groups.first().categoryIcon)
        assertEquals("SOUND", restored.customSounds.first().category)
        assertEquals("NONE", restored.schedules.first().reservationType)
        assertEquals("COUNTDOWN", restored.schedules.first().cardDisplayMode)
        assertNull(restored.manifest)

        val learning = restored.learningData
        assertNotNull(learning)
        assertEquals("2026-11-19", learning!!.records.first().logDate)
        assertEquals("", learning.records.first().materialTitleSnapshot)
        assertEquals(
            setOf("rec_partial_1" to "math_1", "rec_partial_1" to "math_2"),
            learning.recordSubjects.map { it.recordId to it.subjectId }.toSet()
        )
    }

    @Test
    fun dtoDefaults_hashMismatchWarning_andPreRestoreSnapshot() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. DTO 기본값 보정 테스트 (study_plans.json에서 plannedDurationMinutes, plannedAmount가 누락된 경우)
        val missingFieldsZip = tempFolder.newFile("missing_fields.zip")
        val partialStudyPlanJson = """
            [
              {
                "id": "plan_def_1",
                "title": "국어 지문 3개",
                "subjectId": "sub_kor"
              }
            ]
        """.trimIndent()

        ZipOutputStream(FileOutputStream(missingFieldsZip)).use { zos ->
            zos.putNextEntry(ZipEntry("data/study_plans.json"))
            zos.write(partialStudyPlanJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val restoredFromMissing = BackupHelper.importData(context, Uri.fromFile(missingFieldsZip))
        assertNotNull(restoredFromMissing)
        val restoredPlan = restoredFromMissing!!.learningData?.studyPlans?.firstOrNull()
        assertNotNull(restoredPlan)
        assertEquals("plan_def_1", restoredPlan!!.id)
        assertEquals(30, restoredPlan.plannedDurationMinutes) // DTO 디폴트 30분 적용 확인
        assertEquals(0, restoredPlan.plannedAmount) // DTO 디폴트 0 적용 확인
        assertFalse(restoredPlan.isCompleted)

        // 2. 변조된 ZIP에서 allowManifestMismatch = true 호출 시 HASH_MISMATCH_WARNING 검증
        val validZip = tempFolder.newFile("valid_source.zip")
        val exportResult = BackupHelper.exportBackupSelective(
            context = context,
            groups = listOf(SoundGroup(id = 10L, name = "테스트 그룹")),
            schedules = emptyList(),
            customSounds = emptyList(),
            customUriStr = Uri.fromFile(validZip).toString()
        )
        assertTrue(exportResult.success)

        val tamperedZip = tempFolder.newFile("tampered_for_warning.zip")
        ZipInputStream(FileInputStream(validZip)).use { zis ->
            ZipOutputStream(FileOutputStream(tamperedZip)).use { zos ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val bytes = zis.readBytes()
                    zos.putNextEntry(ZipEntry(entry.name))
                    if (entry.name == "alarms_backup.json") {
                        val modified = String(bytes, Charsets.UTF_8).replace("테스트 그룹", "수정된 그룹").toByteArray(Charsets.UTF_8)
                        zos.write(modified)
                    } else {
                        zos.write(bytes)
                    }
                    zos.closeEntry()
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        // 기본 검증: 불일치로 null 반환
        assertNull(BackupHelper.peekBackupData(context, Uri.fromFile(tamperedZip), allowManifestMismatch = false))

        // allowManifestMismatch = true: 데이터 반환 및 HASH_MISMATCH_WARNING 플래그 검증
        val mismatchAllowed = BackupHelper.peekBackupData(context, Uri.fromFile(tamperedZip), allowManifestMismatch = true)
        assertNotNull(mismatchAllowed)
        assertEquals(com.example.data.local.BackupIntegrityStatus.HASH_MISMATCH_WARNING, mismatchAllowed!!.integrityStatus)

        // 3. 복원 전 자동 스냅샷 저장 검증
        val inMemoryDb = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = inMemoryDb.subjectManagementDao()
        dao.upsertSubject(
            UserSubjectEntity(
                id = "sub_snap_1",
                curriculumSubjectId = "sub_snap_1",
                areaId = "KOREAN",
                name = "국어",
                curriculumId = "KR_2015",
                sortOrder = 0
            )
        )

        val snapshotFile = BackupHelper.savePreRestoreLearningSnapshot(context, dao)
        assertNotNull(snapshotFile)
        assertTrue(snapshotFile!!.exists())
        assertEquals("pre_restore_learning_backup.json", snapshotFile.name)
        assertTrue(snapshotFile.readText().contains("sub_snap_1"))

        inMemoryDb.close()
    }

    @Test
    fun backupV3_autoConvertsLegacyPlans_quarantinesCorruptLogsAndOrphans_andExcludesTransientTimerAndDraft() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. schedule_draft_v1 등 임시 키가 settings 백업에서 제외되는지 검증
        val normalizedSettings = BackupHelper.normalizeAppSettings(
            raw = mapOf(
                "themeMode" to 2,
                com.example.data.repository.ScheduleDraftRepository.KEY_SCHEDULE_DRAFT_V1 to """{"hour":8,"minute":30}"""
            )
        )
        assertNotNull(normalizedSettings)
        assertEquals(2, normalizedSettings!!["themeMode"])
        assertFalse(normalizedSettings.containsKey(com.example.data.repository.ScheduleDraftRepository.KEY_SCHEDULE_DRAFT_V1))

        // 2. 레거시 단일 연결 계획 -> studyPlanItems 자동 변환 & 고아 참조·손상 로그 격리 검증
        val sanitized = BackupHelper.sanitizeLearningBackupBundle(
            LearningBackupBundle(
                subjects = listOf(
                    UserSubjectEntity(
                        id = "math_1",
                        curriculumSubjectId = "math_1",
                        areaId = "MATH",
                        name = "수학 I",
                        sortOrder = 0
                    )
                ),
                materials = listOf(
                    LearningMaterialEntity(
                        id = "mat_bad_log",
                        materialType = "BOOK",
                        title = "손상 로그 교재",
                        totalCount = 10,
                        studyLogsJson = "broken-json"
                    )
                ),
                studyPlans = listOf(
                    StudyPlanEntity(
                        id = "plan_legacy_single",
                        title = "단일연결 구버전 계획",
                        subjectId = "math_1",
                        materialId = "mat_bad_log",
                        plannedDurationMinutes = 40,
                        plannedAmount = 5
                    )
                ),
                studyPlanItems = listOf(
                    com.example.data.model.subject.StudyPlanItemEntity(
                        id = "item_orphan_1",
                        planId = "missing_plan",
                        subjectId = "math_1"
                    )
                ),
                records = listOf(
                    LearningRecordEntity(
                        id = "rec_dangling_plan",
                        materialId = "mat_bad_log",
                        materialTitleSnapshot = "손상 로그 교재",
                        subjectId = "math_1",
                        linkedSubjectIdsCsv = "math_1",
                        durationSeconds = 2400L,
                        amountStudied = 3,
                        logDate = "2026-12-12",
                        planId = "missing_plan"
                    )
                )
            )
        )

        // 레거시 계획이 세부 항목 item_plan_legacy_single 로 자동 변환되고 고아 item_orphan_1은 제외·격리됨
        assertEquals(1, sanitized.studyPlanItems.size)
        assertEquals("item_plan_legacy_single", sanitized.studyPlanItems.first().id)
        assertEquals("plan_legacy_single", sanitized.studyPlanItems.first().planId)

        // 손상 studyLogsJson 은 보존되고 학습 시간(2400초)은 유지된 채 dangling planId 만 null 해제
        assertEquals("broken-json", sanitized.materials.first().studyLogsJson)
        val cleanedRec = sanitized.records.first { it.id == "rec_dangling_plan" }
        assertEquals(2400L, cleanedRec.durationSeconds)
        assertNull(cleanedRec.planId)

        // 격리 테이블에 3종 이상 사유가 기록되었는지 확인
        assertTrue(sanitized.migrationQuarantines.any { it.sourceId == "mat_bad_log" })
        assertTrue(sanitized.migrationQuarantines.any { it.sourceId == "item_orphan_1" })
        assertTrue(sanitized.migrationQuarantines.any { it.sourceId == "rec_dangling_plan" })

        // 3. 실제 파일 기반 DB export 시 snapshot/app.db 에서 timer_sessions 행이 제외되는지 확인
        val dbFile = tempFolder.newFile("backup_snapshot_test.db")
        if (dbFile.exists()) dbFile.delete()
        val roomDb = androidx.room.Room.databaseBuilder(context, com.example.data.local.AppDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        roomDb.subjectManagementDao().upsertTimerSession(
            com.example.data.model.subject.TimerSessionEntity(
                id = "sw_transient_1",
                sessionType = "STOPWATCH",
                status = "RUNNING",
                startedAtEpochMs = 1000L,
                startedAtElapsedMs = 500L,
                accumulatedMs = 100L,
                updatedAt = 1000L
            )
        )
        val snapshotZip = tempFolder.newFile("backup_with_snapshot.zip")
        val exportOk = BackupHelper.exportBackupSelective(
            context = context,
            groups = emptyList(),
            schedules = emptyList(),
            customSounds = emptyList(),
            customUriStr = Uri.fromFile(snapshotZip).toString(),
            writableDatabase = roomDb.openHelper.writableDatabase
        )
        assertTrue(exportOk.success)

        // 원본 DB의 timer_sessions는 그대로 살아있는지 + ZIP 내부 snapshot/app.db의 timer_sessions는 0건인지 검증
        assertEquals(1, roomDb.subjectManagementDao().getActiveTimerSessionsOnce().size)
        roomDb.close()

        val extractedSnapshot = tempFolder.newFile("extracted_snapshot.db")
        var foundSnapshotEntry = false
        ZipInputStream(FileInputStream(snapshotZip)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "snapshot/app.db") {
                    foundSnapshotEntry = true
                    extractedSnapshot.writeBytes(zis.readBytes())
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (foundSnapshotEntry) {
            val snapDb = android.database.sqlite.SQLiteDatabase.openDatabase(
                extractedSnapshot.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
            snapDb.rawQuery("SELECT COUNT(*) FROM timer_sessions", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            snapDb.close()
        }
    }
}
