package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.TimerSessionEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.domain.alarm.TimerCoordinator
import com.example.domain.alarm.TimerRuntimeController
import com.example.domain.alarm.TimerSessionStatus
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

/**
 * 다중 Activity 환경 타이머/스톱워치 소유권(T1/T2) 및 공유 런타임/세션 원자 저장(T3/T4) 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimerRuntimeControllerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        TimerCoordinator.resetCoordinatorStateForTesting()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        TimerCoordinator.resetCoordinatorStateForTesting()
        db.close()
    }

    @Test
    fun t1AndT2_ownerTokenAndAttachCount_preventPrematureStopAndDuplicateCommandHandling() {
        val ownerMain = "csat_vm_main"
        val ownerSecondary = "csat_vm_activity"

        TimerCoordinator.claimSessionOwner(ownerMain)
        TimerCoordinator.attachViewModel(ownerSecondary)
        TimerCoordinator.setRuntimeSessionActive(true)

        // T2: 단일 소유자만 명령 처리 가능
        assertTrue(TimerCoordinator.canHandleSessionCommand(ownerMain))
        assertFalse(TimerCoordinator.canHandleSessionCommand(ownerSecondary))

        // 잘못된 토큰이 release를 요청해도 거부
        assertFalse(TimerCoordinator.releaseSessionOwner(ownerSecondary))
        assertEquals(ownerMain, TimerCoordinator.currentOwnerToken())

        // T1: 보조 Activity가 detach되어도 1개 남아 있으므로 attached 상태 유지
        assertFalse(TimerCoordinator.detachViewModel(ownerSecondary))
        assertTrue(TimerCoordinator.isCsatViewModelAttached.value)
        assertEquals(1, TimerCoordinator.attachedViewModelCount())

        // 마지막 ViewModel이 detach되더라도 런타임 세션이 살아있으면 활성 상태 유지
        assertTrue(TimerCoordinator.detachViewModel(ownerMain))
        assertFalse(TimerCoordinator.isCsatViewModelAttached.value)
        assertTrue(TimerCoordinator.hasAnyActiveSession())

        // 소유자가 비워진 상태에서 재부착 시 새 토큰이 소유권 승계
        TimerCoordinator.attachViewModel(ownerSecondary)
        assertTrue(TimerCoordinator.canHandleSessionCommand(ownerSecondary))
    }

    @Test
    fun t3AndT4_stopwatchLifecycle_rebootTruncation_atomicIdempotentFinish_andPlanUnlink() = runBlocking {
        val dao = db.subjectManagementDao()
        dao.upsertSubject(
            UserSubjectEntity(
                id = "math_1",
                curriculumSubjectId = "math_1",
                areaId = "MATH",
                name = "수학 I",
                sortOrder = 0
            )
        )
        dao.upsertStudyPlan(
            StudyPlanEntity(
                id = "plan_sw_1",
                title = "지수함수 10제",
                subjectId = "math_1",
                plannedDurationMinutes = 30,
                plannedAmount = 10
            )
        )
        dao.upsertStudyPlanItem(
            StudyPlanItemEntity(
                id = "item_sw_1",
                planId = "plan_sw_1",
                sortOrder = 0,
                subjectId = "math_1",
                targetAmount = 10,
                plannedDurationMinutes = 30
            )
        )

        var fakeElapsedMs = 10_000L
        var fakeEpochMs = 1_765_411_200_000L
        val controller = TimerRuntimeController(
            context = context,
            dao = dao,
            ioDispatcher = Dispatchers.Unconfined,
            elapsedRealtimeProvider = { fakeElapsedMs },
            epochMsProvider = { fakeEpochMs }
        )

        // 1. 시작 -> timer_sessions RUNNING 기록
        val sessionId = controller.startStopwatch(
            planId = "plan_sw_1",
            planItemId = "item_sw_1",
            subjectId = "math_1",
            label = "지수함수 10제"
        )
        val runningDbSession = dao.getTimerSessionById(sessionId)
        assertNotNull(runningDbSession)
        assertEquals(TimerSessionStatus.RUNNING.name, runningDbSession?.status)
        assertEquals("item_sw_1", runningDbSession?.planItemId)
        assertTrue(TimerCoordinator.hasAnyActiveSession())

        // 2. 경과 후 일시정지 -> accumulatedMs 저장
        fakeElapsedMs += 65_000L
        fakeEpochMs += 65_000L
        controller.pauseStopwatch()
        val pausedState = controller.state.value
        assertEquals(TimerSessionStatus.PAUSED, pausedState.stopwatchStatus)
        assertEquals(65_000L, pausedState.stopwatchAccumulatedMs)

        // 3. 재개 후 추가 경과 -> 종료 및 원자 멱등 저장
        controller.resumeStopwatch()
        fakeElapsedMs += 25_000L
        fakeEpochMs += 25_000L
        val savedRecord = controller.finishStopwatchAndSaveRecord(
            memo = "풀이 완료",
            amountStudied = 10
        )
        assertNotNull(savedRecord)
        assertEquals(sessionId, savedRecord!!.id)
        assertEquals(90L, savedRecord.durationSeconds)
        assertEquals("plan_sw_1", savedRecord.planId)
        assertEquals("item_sw_1", savedRecord.planItemId)
        assertEquals("STUDY_PLAN", savedRecord.sourceType)
        assertEquals("풀이 완료", savedRecord.memo)

        val finishedDbSession = dao.getTimerSessionById(sessionId)
        assertEquals(TimerSessionStatus.FINISHED.name, finishedDbSession?.status)

        val recordSubjects = dao.getAllRecordSubjectsOnce()
        assertTrue(recordSubjects.any { it.recordId == sessionId && it.subjectId == "math_1" })

        // 두 번째 호출도 중복 생성 없이 멱등 반환
        val secondSave = controller.finishStopwatchAndSaveRecord(memo = "중복호출", amountStudied = 99)
        assertEquals(sessionId, secondSave?.id)
        assertEquals(1, dao.getAllLearningRecordsOnce().size)

        // 4. 계획 삭제 시 학습 기록은 보존되고 planId/planItemId만 NULL 해제
        dao.deleteStudyPlanTransactional("plan_sw_1")
        assertNull(dao.getStudyPlanById("plan_sw_1"))
        assertTrue(dao.getStudyPlanItemsByPlanOnce("plan_sw_1").isEmpty())
        val survivingRecord = dao.getLearningRecordById(sessionId)
        assertNotNull(survivingRecord)
        assertNull(survivingRecord!!.planId)
        assertNull(survivingRecord.planItemId)
        assertEquals(90L, survivingRecord.durationSeconds)
    }

    @Test
    fun rebootDetection_truncatesRunningSessionToStoredAccumulatedMsAndPauses() = runBlocking {
        val dao = db.subjectManagementDao()
        dao.upsertTimerSession(
            TimerSessionEntity(
                id = "sw_reboot_test",
                sessionType = TimerSessionType.STOPWATCH.name,
                status = TimerSessionStatus.RUNNING.name,
                startedAtEpochMs = 1_765_411_200_000L,
                startedAtElapsedMs = 50_000L,
                accumulatedMs = 42_000L,
                updatedAt = 1_765_411_242_000L,
                subjectId = "math_1"
            )
        )

        // 재부팅 시뮬레이션: elapsedRealtime(2_000ms) < startedAtElapsedMs(50_000ms)
        val restoredController = TimerRuntimeController(
            context = context,
            dao = dao,
            ioDispatcher = Dispatchers.Unconfined,
            elapsedRealtimeProvider = { 2_000L },
            epochMsProvider = { 1_765_500_000_000L }
        )
        restoredController.restoreActiveSessionFromDb()

        val state = restoredController.state.value
        assertEquals("sw_reboot_test", state.stopwatchSessionId)
        assertEquals(TimerSessionStatus.PAUSED, state.stopwatchStatus)
        assertEquals(42_000L, state.stopwatchAccumulatedMs)
        assertEquals("sw_reboot_test", state.rebootTruncatedSessionId)
        assertEquals(TimerSessionStatus.PAUSED.name, dao.getTimerSessionById("sw_reboot_test")?.status)
    }
}
