package com.example.update

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupExporter
import com.example.data.backup.BackupFormatConstants
import com.example.data.backup.BackupManifest
import com.example.data.backup.BackupManifestDomainEntry
import com.example.data.backup.BackupOperationStatus
import com.example.data.backup.BackupRestorer
import com.example.data.backup.BackupZip
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.RestoreMode
import com.example.data.backup.RestoreOptions
import com.example.data.backup.domains.PlannerWeekDomain
import com.example.data.backup.domains.PlannerYearDomain
import com.example.data.backup.domains.StudyPlansDomain
import com.example.data.backup.domains.SubjectsDomain
import com.example.data.local.AppDatabase
import com.example.data.local.Converters
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.PlannerRepository
import com.example.ui.features.planner.YearPlannerViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 연간 플래너(planner_items) · 주간 루틴(weekly_routine_items)의
 * DAO 계약, ViewModel 정책, 백업 왕복/구버전 보존, 원자적 트랜잭션 복원 검증 테스트.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlannerAndRoutineIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun plannerItemDao_upsertForDatePreservesId_filtersByYearAndDeletes() = runBlocking {
        val dao = db.plannerItemDao()

        val createdId = dao.upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "수능", isHighlighted = true, colorHex = "#FF5722")
        )
        dao.upsertForDate(
            PlannerItem(year = 2026, month = 6, day = 4, content = "6월 모평", isHighlighted = false)
        )
        dao.upsertForDate(
            PlannerItem(year = 2027, month = 1, day = 1, content = "새해", isHighlighted = false)
        )

        // 같은 날짜 갱신 시 기존 row id 유지
        val updatedId = dao.upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "2027 수능 본시험", isHighlighted = true, colorHex = "#E91E63")
        )
        assertEquals(createdId, updatedId)

        val year2026 = dao.getItemsForYear(2026).first()
        assertEquals(2, year2026.size)
        assertEquals(6, year2026[0].month)
        assertEquals(11, year2026[1].month)
        assertEquals("2027 수능 본시험", year2026[1].content)

        dao.deleteByDate(2026, 6, 4)
        assertEquals(1, dao.getItemsForYear(2026).first().size)

        dao.deleteById(createdId)
        assertTrue(dao.getItemsForYear(2026).first().isEmpty())
    }

    @Test
    fun weeklyRoutineDao_ordersByDayAndTime_andConvertsRoutineType() = runBlocking {
        val converter = Converters()
        assertEquals("BLOCK", converter.fromRoutineType(RoutineType.BLOCK))
        assertEquals(RoutineType.BLOCK, converter.toRoutineType("BLOCK"))
        assertEquals(RoutineType.BLOCK, converter.toRoutineType("UNKNOWN_TYPE"))

        val dao = db.weeklyRoutineDao()
        dao.upsertAll(
            listOf(
                WeeklyRoutineItem(content = "수학 기출", dayOfWeek = 1, startHour = 13, startMinute = 0, endHour = 15, endMinute = 0),
                WeeklyRoutineItem(content = "국어 실모", dayOfWeek = 1, startHour = 8, startMinute = 40, endHour = 10, endMinute = 0),
                WeeklyRoutineItem(content = "영어 듣기", dayOfWeek = 3, startHour = 13, startMinute = 10, endHour = 14, endMinute = 20)
            )
        )

        val all = dao.getAllRoutines().first()
        assertEquals(listOf("국어 실모", "수학 기출", "영어 듣기"), all.map { it.content })

        val monday = dao.getRoutinesForDay(1).first()
        assertEquals(listOf("국어 실모", "수학 기출"), monday.map { it.content })
    }

    @Test
    fun yearPlannerViewModel_emptySaveDoesNotDelete_andValidSaveCallsOnSuccess() = runBlocking {
        val repository = PlannerRepository(db.plannerItemDao())
        val viewModel = YearPlannerViewModel(repository)

        var savedCallbackCount = 0
        viewModel.savePlan(
            year = 2026,
            month = 9,
            day = 2,
            content = "9월 모평",
            isHighlighted = true,
            onSuccess = { savedCallbackCount++ }
        )
        waitUntil { savedCallbackCount == 1 && !viewModel.isSaving.value }
        assertEquals(1, savedCallbackCount)
        assertFalse(viewModel.isSaving.value)
        assertNull(viewModel.errorMessage.value)

        val existing = db.plannerItemDao().getItemForDate(2026, 9, 2)
        assertNotNull(existing)

        // 빈 입력/공백 저장 시 삭제하지 않고 EMPTY_CONTENT 오류 유지
        var emptyCallbackCount = 0
        viewModel.savePlan(
            year = 2026,
            month = 9,
            day = 2,
            content = "   ",
            isHighlighted = true,
            id = existing!!.id,
            onSuccess = { emptyCallbackCount++ }
        )
        assertEquals(0, emptyCallbackCount)
        assertEquals("EMPTY_CONTENT", viewModel.errorMessage.value)
        assertEquals("9월 모평", db.plannerItemDao().getItemForDate(2026, 9, 2)?.content)

        // 명시적 삭제만 행 제거
        var deletedCallbackCount = 0
        viewModel.deletePlan(existing, onSuccess = { deletedCallbackCount++ })
        waitUntil { deletedCallbackCount == 1 && !viewModel.isSaving.value }
        assertEquals(1, deletedCallbackCount)
        assertNull(db.plannerItemDao().getItemForDate(2026, 9, 2))
    }

    private suspend fun waitUntil(timeoutMs: Long = 2000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(10L)
        }
    }

    private fun writeV4Zip(target: File, domains: Map<String, JsonElement>): File {
        val manifestDomains = linkedMapOf<String, BackupManifestDomainEntry>()
        val exportedAt = JsonDataCodec.nowIsoKst()
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            domains.forEach { (domainId, data) ->
                val count = when {
                    data.isJsonArray -> data.asJsonArray.size()
                    data.isJsonObject -> data.asJsonObject.entrySet().sumOf { (_, v) ->
                        if (v.isJsonArray) v.asJsonArray.size() else 1
                    }
                    else -> 0
                }
                val entryPath = "${BackupFormatConstants.DOMAINS_DIR}$domainId.json"
                val bytes = JsonDataCodec.encodeEnvelopeBytes(
                    domainId = domainId,
                    schemaVersion = 1,
                    exportedAt = exportedAt,
                    count = count,
                    data = data
                )
                val (hash, size) = BackupZip.writeHashedEntry(zos, entryPath, bytes)
                manifestDomains[domainId] = BackupManifestDomainEntry(
                    schema = 1,
                    count = count,
                    file = entryPath,
                    sha256 = hash,
                    sizeBytes = size
                )
            }
            val manifest = BackupManifest(
                format = BackupFormatConstants.BACKUP_FORMAT,
                backupFormatVersion = BackupFormatConstants.BACKUP_FORMAT_VERSION,
                createdAtKst = JsonDataCodec.nowDisplayKst(),
                createdAt = exportedAt,
                appVersion = "test",
                roomDbVersion = 25,
                domains = manifestDomains
            )
            BackupZip.writeHashedEntry(
                zos,
                BackupFormatConstants.MANIFEST_ENTRY,
                JsonDataCodec.toPrettyJsonBytes(manifest)
            )
        }
        return target
    }

    private fun <T> toJsonArray(items: List<T>): JsonArray = JsonArray().apply {
        items.forEach { add(JsonDataCodec.gson.toJsonTree(it)) }
    }

    @Test
    fun backupRoundTrip_preservesPlannerAndRoutine_andSanitizesInvalidEntries() = runBlocking {
        // 1) 정상 DB 왕복 내보내기 시 roomDbVersion == 24 및 도메인 포함 확인
        db.subjectManagementDao().upsertSubject(
            UserSubjectEntity(
                id = "kor_1",
                curriculumSubjectId = "kor_1",
                areaId = "KOREAN",
                name = "국어",
                sortOrder = 0
            )
        )
        db.plannerItemDao().upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "수능 본시험", isHighlighted = true, colorHex = "#7B61FF")
        )
        db.weeklyRoutineDao().upsert(
            WeeklyRoutineItem(content = "국어 실모", dayOfWeek = 1, startHour = 8, startMinute = 40, endHour = 10, endMinute = 0)
        )
        val exportedZip = tempFolder.newFile("planner_roundtrip_export.zip")
        val exportResult = BackupExporter.exportToFile(
            context = context,
            db = db,
            outputFile = exportedZip,
            selectedDomains = setOf(SubjectsDomain.ID, PlannerYearDomain.ID, PlannerWeekDomain.ID)
        )
        assertTrue(exportResult.isSuccess)
        val exportPreview = BackupRestorer.peekFile(exportedZip)
        assertEquals(25, exportPreview.manifest.roomDbVersion)
        assertEquals(1, exportPreview.domainSummaries[PlannerYearDomain.ID]?.itemCount)
        assertEquals(1, exportPreview.domainSummaries[PlannerWeekDomain.ID]?.itemCount)

        // 2) 잘못된 날짜/월/요일, 중복 날짜, 역전 시간이 포함된 v4 ZIP 복원 정제 검증
        val dirtyZip = writeV4Zip(
            tempFolder.newFile("planner_dirty.zip"),
            mapOf(
                PlannerYearDomain.ID to toJsonArray(
                    listOf(
                        PlannerItem(id = 1, year = 2026, month = 11, day = 19, content = "수능 본시험", isHighlighted = true, colorHex = "#7B61FF"),
                        PlannerItem(id = 2, year = 2026, month = 2, day = 30, content = "잘못된 날짜"),
                        PlannerItem(id = 3, year = 2026, month = 13, day = 1, content = "잘못된 월"),
                        PlannerItem(id = 4, year = 2026, month = 11, day = 19, content = "중복 날짜 최신", isHighlighted = false)
                    )
                ),
                PlannerWeekDomain.ID to toJsonArray(
                    listOf(
                        WeeklyRoutineItem(id = 1, content = "국어 실모", dayOfWeek = 1, startHour = 8, startMinute = 40, endHour = 10, endMinute = 0),
                        WeeklyRoutineItem(id = 2, content = "잘못된 요일", dayOfWeek = 8, startHour = 9, startMinute = 0, endHour = 10, endMinute = 0),
                        WeeklyRoutineItem(id = 3, content = "역전 시간 보정", dayOfWeek = 2, startHour = 14, startMinute = 0, endHour = 13, endMinute = 0)
                    )
                )
            )
        )

        val restoreResult = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = dirtyZip,
            selectedDomains = setOf(PlannerYearDomain.ID, PlannerWeekDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertTrue(restoreResult.isSuccess)

        // 잘못된 날짜/월 제거 + 날짜 중복 후자 우선
        val restoredPlans = db.plannerItemDao().getAllItemsOnce()
        assertEquals(1, restoredPlans.size)
        assertEquals("중복 날짜 최신", restoredPlans.first().content)

        // 잘못된 요일 제거 + 종료<=시작 시간 자동 보정
        val restoredRoutines = db.weeklyRoutineDao().getAllRoutinesOnce()
        assertEquals(2, restoredRoutines.size)
        val corrected = restoredRoutines.first { it.content == "역전 시간 보정" }
        assertTrue(corrected.endHour * 60 + corrected.endMinute > corrected.startHour * 60 + corrected.startMinute)
    }

    @Test
    fun legacyBackupWithoutPlannerEntries_setsSectionFlagsFalse_andPreservesExistingDataOnReplace() = runBlocking {
        // 기존 DB 데이터 세팅
        db.plannerItemDao().upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "기존 수능 일정", isHighlighted = true)
        )
        db.weeklyRoutineDao().upsert(
            WeeklyRoutineItem(content = "기존 루틴", dayOfWeek = 1, startHour = 8, startMinute = 40, endHour = 10, endMinute = 0)
        )

        // planner_items.json / weekly_routine_items.json 이 없는 구버전 ZIP 생성
        val legacyZip = tempFolder.newFile("legacy_no_planner.zip")
        ZipOutputStream(FileOutputStream(legacyZip)).use { zos ->
            zos.putNextEntry(ZipEntry("data/subjects.json"))
            zos.write(
                """[{"id":"math_1","curriculumSubjectId":"math_1","areaId":"MATH","name":"수학","sortOrder":0,"isActive":true,"createdAt":1000,"updatedAt":1000}]"""
                    .toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()
        }

        val peeked = BackupRestorer.peekFile(legacyZip)
        assertTrue(peeked.isLegacy)
        assertTrue(SubjectsDomain.ID in peeked.manifest.domains)
        assertFalse(PlannerYearDomain.ID in peeked.manifest.domains)
        assertFalse(PlannerWeekDomain.ID in peeked.manifest.domains)

        val restoreResult = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = legacyZip,
            selectedDomains = setOf(SubjectsDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertTrue(restoreResult.isSuccess)

        // 과목은 복원되고, 구버전 백업에 없던 플래너·루틴은 삭제되지 않고 유지되어야 함
        assertEquals(1, db.subjectManagementDao().getAllSubjectsOnce().size)
        assertEquals("기존 수능 일정", db.plannerItemDao().getItemForDate(2026, 11, 19)?.content)
        assertEquals("기존 루틴", db.weeklyRoutineDao().getAllRoutinesOnce().firstOrNull()?.content)
    }

    @Test
    fun mergeRestore_doesNotOverwriteOtherPlannerDateOnIdCollision() = runBlocking {
        db.plannerItemDao().upsertForDate(
            PlannerItem(year = 2026, month = 5, day = 1, content = "기존 5월 일정")
        )
        val mergeZip = writeV4Zip(
            tempFolder.newFile("planner_merge.zip"),
            mapOf(
                PlannerYearDomain.ID to toJsonArray(
                    listOf(
                        PlannerItem(id = 1L, year = 2026, month = 11, day = 19, content = "병합된 11월 일정")
                    )
                )
            )
        )

        val result = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = mergeZip,
            selectedDomains = setOf(PlannerYearDomain.ID),
            options = RestoreOptions(mode = RestoreMode.MERGE),
            skipSafetyBackup = true
        )
        assertTrue(result.isSuccess)

        val all = db.plannerItemDao().getAllItemsOnce()
        assertEquals(2, all.size)
        assertEquals("기존 5월 일정", db.plannerItemDao().getItemForDate(2026, 5, 1)?.content)
        assertEquals("병합된 11월 일정", db.plannerItemDao().getItemForDate(2026, 11, 19)?.content)
    }

    @Test
    fun restoreLearningBundleTransactional_rollsBackAllChangesOnFailure() = runBlocking {
        db.subjectManagementDao().upsertSubject(
            UserSubjectEntity(
                id = "existing_sub",
                curriculumSubjectId = "existing_sub",
                areaId = "MATH",
                name = "기존 수학",
                sortOrder = 0
            )
        )
        db.plannerItemDao().upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "보존되어야 할 수능 일정", isHighlighted = true)
        )
        db.weeklyRoutineDao().upsert(
            WeeklyRoutineItem(content = "보존되어야 할 루틴", dayOfWeek = 1, startHour = 8, startMinute = 40, endHour = 10, endMinute = 0)
        )

        // 외래 키 위반(존재하지 않는 planId)이 포함된 번들로 교체 복원 시도 -> 트랜잭션 전체 롤백 기대
        val failingZip = writeV4Zip(
            tempFolder.newFile("planner_fk_fail.zip"),
            mapOf(
                SubjectsDomain.ID to JsonObject().apply {
                    add(
                        SubjectsDomain.TABLE_SUBJECTS,
                        toJsonArray(
                            listOf(
                                UserSubjectEntity(
                                    id = "new_sub",
                                    curriculumSubjectId = "new_sub",
                                    areaId = "KOREAN",
                                    name = "새 국어",
                                    sortOrder = 0
                                )
                            )
                        )
                    )
                },
                StudyPlansDomain.ID to JsonObject().apply {
                    add(
                        StudyPlansDomain.TABLE_PLAN_ITEMS,
                        toJsonArray(
                            listOf(
                                StudyPlanItemEntity(
                                    id = "broken_item",
                                    planId = "non_existent_plan",
                                    sortOrder = 0
                                )
                            )
                        )
                    )
                },
                PlannerYearDomain.ID to toJsonArray(
                    listOf(
                        PlannerItem(year = 2026, month = 12, day = 1, content = "롤백되어야 할 일정")
                    )
                ),
                PlannerWeekDomain.ID to JsonArray()
            )
        )

        val result = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = failingZip,
            selectedDomains = setOf(SubjectsDomain.ID, StudyPlansDomain.ID, PlannerYearDomain.ID, PlannerWeekDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertEquals(BackupOperationStatus.FAILED, result.status)

        // 기존 과목·플래너·루틴이 모두 그대로 보존되어야 함
        assertEquals(listOf("existing_sub"), db.subjectManagementDao().getAllSubjectsOnce().map { it.id })
        assertEquals("보존되어야 할 수능 일정", db.plannerItemDao().getItemForDate(2026, 11, 19)?.content)
        assertNull(db.plannerItemDao().getItemForDate(2026, 12, 1))
        assertEquals("보존되어야 할 루틴", db.weeklyRoutineDao().getAllRoutinesOnce().firstOrNull()?.content)
    }

    @Test
    fun plannerDate_epochDayRoundTripAndCurrentWeekDay() {
        val date = PlannerDate(2026, 11, 19)
        assertEquals(date, PlannerDate.fromEpochDay(date.epochDay))
        assertEquals(30, PlannerDate.daysInMonth(2026, 11))
        assertEquals(29, PlannerDate.daysInMonth(2024, 2))
        assertEquals(28, PlannerDate.daysInMonth(2026, 2))
        val monday = PlannerDate.currentWeekDateForIsoDay(1)
        assertEquals(1, monday.dayOfWeekIso)
    }
}
