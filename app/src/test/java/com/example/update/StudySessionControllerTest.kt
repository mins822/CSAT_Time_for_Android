package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.DayTaskEntry
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.deriveStudyChips
import com.example.data.model.planner.paintCellsWithChip
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.model.subject.TimerSessionEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.DailyPlanRepository
import com.example.data.repository.ProgressManagementRepository
import com.example.domain.alarm.StudySessionController
import com.example.domain.alarm.StudySessionStatus
import com.example.domain.alarm.TimerCoordinator
import com.example.domain.alarm.TimerSessionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ko")
class StudySessionControllerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var dailyPlanRepo: DailyPlanRepository
    private lateinit var progressRepo: ProgressManagementRepository

    private var fakeElapsedMs = 10_000L
    private var fakeEpochMs = 1_795_045_200_000L // 2026-11-19 08:40 KST

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        TimerCoordinator.resetCoordinatorStateForTesting()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dailyPlanRepo = DailyPlanRepository(db.dailyPlanDao(), db)
        progressRepo = ProgressManagementRepository(
            context = context,
            overrideDao = db.subjectManagementDao(),
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        TimerCoordinator.resetCoordinatorStateForTesting()
        db.close()
    }

    private fun createController(): StudySessionController = StudySessionController(
        context = context,
        dao = db.subjectManagementDao(),
        dailyPlanRepository = dailyPlanRepo,
        progressRepository = progressRepo,
        ioDispatcher = Dispatchers.Unconfined,
        elapsedRealtimeProvider = { fakeElapsedMs },
        epochMsProvider = { fakeEpochMs }
    )

    @Test
    fun studySessionLifecycle_u2LogsToBothLinkedCourseAndBookWithoutDuplicateLearningRecords() = runBlocking {
        val dao = db.subjectManagementDao()
        dao.upsertSubject(
            UserSubjectEntity(
                id = "math_calc",
                curriculumSubjectId = "math_calc",
                areaId = "MATH",
                name = "미적분",
                sortOrder = 0
            )
        )

        progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "course_drill",
                materialType = MaterialType.COURSE,
                title = "드릴 강좌",
                totalCount = 20,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_calc")
            )
        )
        progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "book_drill",
                materialType = MaterialType.BOOK,
                title = "드릴 교재",
                totalCount = 200,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_calc")
            ),
            linkToSourceId = "course_drill"
        )
        progressRepo.awaitPendingWrites()
        progressRepo.reloadFromStorageAsync()

        val date = PlannerDate(2026, 11, 19)
        val entry = DayTaskEntry(
            materialId = "course_drill",
            linkedMaterialId = "book_drill",
            linkedMaterialIds = listOf("book_drill"),
            displayTitle = "드릴·강좌·교재",
            materialType = "COURSE_BOOK",
            isCombinedCourseBook = true
        )
        val basePlan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(
                    id = "task_drill",
                    category = "미적분",
                    task = "드릴·강좌·교재",
                    entries = listOf(entry)
                )
            }
        )
        val chip = basePlan.deriveStudyChips().single()
        val plan = basePlan.paintCellsWithChip(chip, listOf(0, 1, 2)) // 30m = 1800s
        dailyPlanRepo.save(plan)
        val block = plan.blocks.single()

        val controller = createController()
        assertEquals(StudySessionStatus.IDLE, controller.state.value.status)

        // 1) PREPARED + 목표시간/앱 설정
        val prepared = controller.prepareStudySession(
            block = block,
            date = date,
            subjectIds = listOf("math_calc"),
            materialIds = listOf("course_drill", "book_drill"),
            baselineSeconds = 0L,
            targetSeconds = block.targetSeconds,
            launchPackage = null
        )
        assertEquals(StudySessionStatus.PREPARED, prepared.status)
        assertTrue(controller.hasActiveSession())
        assertTrue(TimerCoordinator.hasStudySessionActive.value)

        controller.updateTargetSeconds(2400L)
        controller.selectLaunchPackage("com.example.lecturereader")
        assertEquals(2400L, controller.state.value.targetSeconds)
        assertEquals("com.example.lecturereader", controller.state.value.launchPackage)

        // 2) RUNNING -> 15분 경과 -> PAUSED -> 5분 추가 경과 -> ENDED_PENDING
        val running = controller.startPreparedSession()
        assertEquals(StudySessionStatus.RUNNING, running?.status)

        fakeElapsedMs += 900_000L // +15분
        fakeEpochMs += 900_000L
        val paused = controller.pauseSession()
        assertEquals(StudySessionStatus.PAUSED, paused?.status)
        assertEquals(900_000L, paused?.accumulatedMs)

        val resumed = controller.resumeSession()
        assertEquals(StudySessionStatus.RUNNING, resumed?.status)
        fakeElapsedMs += 300_000L // +5분 (총 20분 = 1200초)
        fakeEpochMs += 300_000L

        val pending = controller.finishSessionToPendingResult()
        assertEquals(StudySessionStatus.ENDED_PENDING, pending?.status)
        assertEquals(1_200_000L, pending?.currentSessionElapsedMs)
        assertFalse(controller.hasActiveSession())

        // 3) 저장: 단일 LearningRecordEntity + 블록 완수 + 강좌/교재 양쪽 학습 로그 반영
        val saved = controller.savePendingResult(memo = "드릴 2단원 완료")
        assertNotNull(saved)
        assertEquals(1200L, saved?.durationSeconds)
        assertEquals("2026-11-19", saved?.logDate)
        assertEquals(setOf("course_drill", "book_drill"), saved?.allMaterialIds)
        assertEquals(StudySessionStatus.IDLE, controller.state.value.status)

        // learning_records 행은 정확히 1건만 생성되어 총 공부시간 이중 합산 방지
        val allRecords = dao.getAllLearningRecordsOnce()
        assertEquals(1, allRecords.size)

        // 일일 플랜 블록 완수 처리 확인
        val updatedPlan = dailyPlanRepo.load(date)
        assertTrue(updatedPlan.blocks.single().done)

        // 진도 관리 강좌·교재 양쪽 모두에 학습 로그 20분 기록 확인
        progressRepo.awaitPendingWrites()
        progressRepo.reloadFromStorageAsync()
        val matsById = progressRepo.materials.value.associateBy { it.id }
        val courseLogs = matsById.getValue("course_drill").studyLogs
        val bookLogs = matsById.getValue("book_drill").studyLogs
        assertEquals(1, courseLogs.size)
        assertEquals(1, bookLogs.size)
        assertEquals(20, courseLogs.single().studyDurationMinutes)
        assertEquals(20, bookLogs.single().studyDurationMinutes)
        assertEquals(saved?.id, courseLogs.single().id)
        assertEquals(saved?.id, bookLogs.single().id)
    }

    @Test
    fun prepareThenCancel_resetsToIdleWithoutSavingRecord() = runBlocking {
        val date = PlannerDate(2026, 11, 19)
        val basePlan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "국어", task = "독서")
            }
        )
        val chip = basePlan.deriveStudyChips().single()
        val plan = basePlan.paintCellsWithChip(chip, listOf(0, 1))
        val controller = createController()

        controller.prepareStudySession(
            block = plan.blocks.single(),
            date = date,
            subjectIds = emptyList(),
            materialIds = emptyList(),
            baselineSeconds = 0L
        )
        assertEquals(StudySessionStatus.PREPARED, controller.state.value.status)

        val cancelledId = controller.cancelPreparedSession()
        assertEquals(plan.blocks.single().id, cancelledId)
        assertEquals(StudySessionStatus.IDLE, controller.state.value.status)
        assertFalse(TimerCoordinator.hasStudySessionActive.value)
        assertTrue(db.subjectManagementDao().getAllLearningRecordsOnce().isEmpty())
    }

    @Test
    fun restoreActiveSessionFromDb_detectsDeviceRebootAndMarksPausedWithTruncationFlag() = runBlocking {
        val dao = db.subjectManagementDao()
        dao.upsertTimerSession(
            TimerSessionEntity(
                id = "study_reboot_1",
                sessionType = TimerSessionType.STUDY_PLAN.name,
                status = StudySessionStatus.RUNNING.name,
                startedAtEpochMs = fakeEpochMs - 600_000L,
                startedAtElapsedMs = 500_000L, // 재부팅 전 큰 elapsed 값
                accumulatedMs = 240_000L, // 재부팅 전 마지막 저장 4분
                updatedAt = fakeEpochMs - 60_000L,
                planId = "daily:2026-11-19",
                planItemId = "blk_reboot",
                targetSeconds = 1800L,
                baselineSeconds = 0L,
                label = "영어 독해",
                dateKey = "2026-11-19",
                isMockExam = false
            )
        )

        fakeElapsedMs = 12_000L // 재부팅 후 startedAtElapsedMs(500_000)보다 작음
        val controller = createController()
        controller.restoreActiveSessionFromDb()

        val restored = controller.state.value
        assertEquals(StudySessionStatus.PAUSED, restored.status)
        assertEquals("study_reboot_1", restored.rebootTruncatedSessionId)
        assertEquals(240_000L, restored.accumulatedMs)
        assertTrue(TimerCoordinator.hasStudySessionActive.value)
    }

    @Test
    fun saveAndFinishForConflict_u7_savesRunningSessionBeforeStartingOtherTimer() = runBlocking {
        val date = PlannerDate(2026, 11, 19)
        val basePlan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "영어", task = "듣기 모의")
            }
        )
        val chip = basePlan.deriveStudyChips().single()
        val plan = basePlan.paintCellsWithChip(chip, listOf(0, 1))
        dailyPlanRepo.save(plan)

        val controller = createController()
        controller.prepareStudySession(
            block = plan.blocks.single(),
            date = date,
            subjectIds = emptyList(),
            materialIds = emptyList(),
            baselineSeconds = 0L
        )
        controller.startPreparedSession()
        fakeElapsedMs += 180_000L // 3분 진행
        fakeEpochMs += 180_000L

        val savedRecord = controller.saveAndFinishForConflict(memo = "타종 전환 자동 저장")
        assertNotNull(savedRecord)
        assertEquals(180L, savedRecord?.durationSeconds)
        assertEquals(StudySessionStatus.IDLE, controller.state.value.status)
        assertFalse(controller.hasActiveSession())
        assertEquals(1, db.subjectManagementDao().getAllLearningRecordsOnce().size)
    }
}
