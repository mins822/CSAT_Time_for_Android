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
        assertTrue("csv/learning_records.csv" in entryBytes)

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
        assertEquals(1, peeked.learningData?.subjects?.size)
        assertEquals("plan_1", peeked.learningData?.studyPlans?.firstOrNull()?.id)

        val imported = BackupHelper.importData(context, zipUri)
        assertNotNull(imported)
        assertEquals("2026-12-10", imported!!.learningData?.records?.firstOrNull()?.logDate)
        assertEquals("복습 필요", imported.learningData?.records?.firstOrNull()?.memo)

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
}
