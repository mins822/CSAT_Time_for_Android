package com.example.alarm

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppContainer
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
 * 액티비티별·세부 항목별 개발자 로그 필터링, 신규 카테고리 분류 및
 * 콜드 스타트 지연 Room 초기화 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ActivityLogAndStartupTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        PlaybackLogger.initLogger(context)
        ActivityLogTracker.resetCounts()
    }

    @After
    fun tearDown() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        PlaybackLogger.initLogger(context)
        ActivityLogTracker.resetCounts()
    }

    @Test
    fun activityTargets_haveUniqueKeysCoverAllGroupsAndMapClassNames() {
        val enabledKeys = ActivityLogTarget.entries.map { it.enabledPrefKey }
        val scopeKeys = ActivityLogTarget.entries.map { it.scopeMaskPrefKey }
        assertEquals(ActivityLogTarget.entries.size, enabledKeys.toSet().size)
        assertEquals(ActivityLogTarget.entries.size, scopeKeys.toSet().size)

        val grouped = ActivityLogTarget.grouped.values.flatten()
        assertEquals(ActivityLogTarget.entries.size, grouped.size)
        assertEquals(ActivityLogTarget.entries.toSet(), grouped.toSet())

        // 26개 실제 Activity + 1개 BACKGROUND = 총 27개
        assertEquals(27, ActivityLogTarget.entries.size)
        assertEquals(ActivityLogTarget.MAIN, ActivityLogTarget.fromClassName("com.example.MainActivity"))
        assertEquals(ActivityLogTarget.EXAM_SCHEDULE, ActivityLogTarget.fromClassName("com.mins822.csattime.examschedule.ExamScheduleActivity"))
        assertNull(ActivityLogTarget.fromClassName("com.unknown.OtherActivity"))
    }

    @Test
    fun newTelemetryCategories_classifyAndMapToScopesCorrectly() {
        assertEquals(LogCategory.ACT_STARTUP, LogCategory.classifyEvent("STARTUP_COLD_START_FIRST_FRAME: 420ms"))
        assertEquals(LogCategory.ACT_LIFECYCLE, LogCategory.classifyEvent("ACT_LIFECYCLE_RESUMED: ok"))
        assertEquals(LogCategory.ACT_TOUCH, LogCategory.classifyEvent("ACT_TOUCH_TAP: (120,300)dp"))
        assertEquals(LogCategory.ACT_TOUCH, LogCategory.classifyEvent("ACT_KEY_BACK: up"))
        assertEquals(LogCategory.ACT_RESOURCE, LogCategory.classifyEvent("ACT_RESOURCE_FRAME_STATS: 60fps"))
        assertEquals(LogCategory.ACT_AUDIO_ROUTE, LogCategory.classifyEvent("AUDIO_ROUTE_DEVICE_CONNECTED: speaker"))
        assertEquals(LogCategory.FILE_IO, LogCategory.classifyEvent("FILE_IO_AUDIO_IMPORT_WRITE: bell.m4a"))
        assertEquals(LogCategory.BACKUP_RESTORE, LogCategory.classifyEvent("BACKUP_EXPORT_COMPLETE: ok"))

        assertEquals(ActivityLogScope.LIFECYCLE, ActivityLogScope.fromCategory(LogCategory.ACT_STARTUP))
        assertEquals(ActivityLogScope.LIFECYCLE, ActivityLogScope.fromCategory(LogCategory.ACT_LIFECYCLE))
        assertEquals(ActivityLogScope.TOUCH, ActivityLogScope.fromCategory(LogCategory.ACT_TOUCH))
        assertEquals(ActivityLogScope.RESOURCE, ActivityLogScope.fromCategory(LogCategory.ACT_RESOURCE))
        assertEquals(ActivityLogScope.AUDIO, ActivityLogScope.fromCategory(LogCategory.ACT_AUDIO_ROUTE))
        assertEquals(ActivityLogScope.FILE_IO, ActivityLogScope.fromCategory(LogCategory.FILE_IO))
        assertEquals(ActivityLogScope.BACKUP, ActivityLogScope.fromCategory(LogCategory.BACKUP_RESTORE))
    }

    @Test
    fun perActivityAndPerScopeFiltering_persistsAndIsolatesEachTarget() {
        // 기본값: 모든 액티비티 및 세부 항목 활성
        assertTrue(ActivityLogTracker.isTargetEnabled(ActivityLogTarget.MAIN))
        assertTrue(ActivityLogTracker.isScopeEnabled(ActivityLogTarget.MAIN, ActivityLogScope.TOUCH))
        assertTrue(ActivityLogTracker.isScopeEnabled(ActivityLogTarget.MAIN, ActivityLogScope.BACKUP))

        // MainActivity에서 터치(TOUCH)만 끄면 MainActivity의 TOUCH는 차단, BACKUP은 허용, BELL의 TOUCH도 유지
        ActivityLogTracker.setTargetScopeEnabled(context, ActivityLogTarget.MAIN, ActivityLogScope.TOUCH, false)
        assertFalse(ActivityLogTracker.isScopeEnabled(ActivityLogTarget.MAIN, ActivityLogScope.TOUCH))
        assertTrue(ActivityLogTracker.isScopeEnabled(ActivityLogTarget.MAIN, ActivityLogScope.BACKUP))
        assertTrue(ActivityLogTracker.isScopeEnabled(ActivityLogTarget.BELL, ActivityLogScope.TOUCH))
        assertNull(ActivityLogTracker.resolveTarget(LogCategory.ACT_TOUCH, ActivityLogTarget.MAIN))
        assertEquals(
            ActivityLogTarget.MAIN,
            ActivityLogTracker.resolveTarget(LogCategory.BACKUP_RESTORE, ActivityLogTarget.MAIN)
        )

        // BELL 액티비티 전체 비활성화 시 모든 스코프 차단
        ActivityLogTracker.setTargetEnabled(context, ActivityLogTarget.BELL, false)
        assertFalse(ActivityLogTracker.isTargetEnabled(ActivityLogTarget.BELL))
        assertFalse(ActivityLogTracker.isScopeEnabled(ActivityLogTarget.BELL, ActivityLogScope.AUDIO))
        assertNull(ActivityLogTracker.resolveTarget(LogCategory.ACT_AUDIO_ROUTE, ActivityLogTarget.BELL))

        // 그룹 일괄 제어
        ActivityLogTracker.setGroupEnabled(context, ActivityLogFeatureGroup.SCHEDULE, false)
        ActivityLogTarget.grouped[ActivityLogFeatureGroup.SCHEDULE].orEmpty().forEach {
            assertFalse("${it.name} should be disabled", ActivityLogTracker.isTargetEnabled(it))
        }
        ActivityLogTracker.setAllTargetsEnabled(context, true)
        assertTrue(ActivityLogTracker.isTargetEnabled(ActivityLogTarget.BELL))
        assertTrue(ActivityLogTracker.isTargetEnabled(ActivityLogTarget.EXAM_SCHEDULE))
    }

    @Test
    fun appContainer_delaysDatabaseCreationUntilAccessed() {
        // 새 AppContainer 인스턴스 생성만으로는 Room DB가 즉시 생성되지 않아야 함
        var dbBuilt = false
        val lazyContainer = AppContainer.createLazyForTesting(
            context = context,
            dbProvider = {
                dbBuilt = true
                com.example.data.local.AppDatabase.getDatabase(context)
            },
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        assertFalse("AppContainer creation must not eagerly build AppDatabase", lazyContainer.isDatabaseCreated())
        assertFalse(dbBuilt)

        // TimerRuntimeController 생성 및 state 조회도 Room DB를 건드리지 않아야 함
        assertNotNull(lazyContainer.timerRuntimeController.state.value)
        assertFalse("Accessing TimerRuntimeController.state must not eagerly build AppDatabase", lazyContainer.isDatabaseCreated())
        assertFalse(dbBuilt)
    }
}
