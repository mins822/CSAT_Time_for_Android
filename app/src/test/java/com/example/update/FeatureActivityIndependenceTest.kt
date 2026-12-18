package com.example.update

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.example.alarm.TimerWakeLockService
import com.example.data.local.AppContainer
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.features.allservices.AllServicesViewModel
import com.example.ui.features.bell.BellViewModel
import com.example.ui.features.exam.ExamOperationViewModel
import com.example.ui.features.group.GroupManagementViewModel
import com.example.ui.features.reservation.ReservationViewModel
import com.example.ui.features.schedule.ScheduleViewModel
import com.example.ui.features.search.SearchViewModel
import com.example.ui.features.settings.SettingsViewModel
import com.example.ui.features.sound.SoundLibraryViewModel
import com.example.ui.features.stopwatch.StopwatchViewModel
import com.example.ui.features.study.StudyViewModel
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.viewmodel.NavigationViewModel
import com.mins822.csattime.allservices.AllServicesActivity
import com.mins822.csattime.bell.BellActivity
import com.mins822.csattime.bellmanagement.BellManagementActivity
import com.mins822.csattime.bellsound.BellSoundManagementActivity
import com.mins822.csattime.classschedule.ClassScheduleActivity
import com.mins822.csattime.dday.DdayActivity
import com.mins822.csattime.examhall.ExamHallModeActivity
import com.mins822.csattime.examschedule.ExamScheduleActivity
import com.mins822.csattime.examtimetable.ExamTimetableActivity
import com.mins822.csattime.group.GroupManagementActivity
import com.mins822.csattime.navigation.NavigationActivity
import com.mins822.csattime.personalschedule.PersonalScheduleActivity
import com.mins822.csattime.progress.ProgressManagementActivity
import com.mins822.csattime.reservation.ReservationActivity
import com.mins822.csattime.schedulenotification.ScheduleNotificationActivity
import com.mins822.csattime.search.SearchActivity
import com.mins822.csattime.sound.SoundLibraryActivity
import com.mins822.csattime.stopwatch.StopwatchActivity
import com.mins822.csattime.studyplan.StudyPlanActivity
import com.mins822.csattime.studyrecord.StudyRecordActivity
import com.mins822.csattime.subject.SubjectManagementActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 18개 기능별 독립 Activity 완성 구조 검증 테스트:
 * - 18개 목표 Activity + 보조 3개 Activity의 Manifest 등록, exported=false, 패키지 규격(`com.mins822.csattime.<feature>`) 검증
 * - 제거된 통합 Activity(ExamOperationActivity / ScheduleManagementActivity) 미등록 확인
 * - 통합 런처 Intent 매핑 및 Extra 보존 검증
 * - 모든 기능 ViewModel의 단일 AppContainer / Repository / TimerRuntimeController 공유 검증
 * - 18개 전체 Activity 독립 실행·onNewIntent·종료 안정성 검증
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureActivityIndependenceTest {

    @Test
    fun allEighteenTargetActivities_areRegisteredInManifestWithExactPackagesAndExportedFalse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val mainInfo = pm.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("MainActivity must remain exported=true", mainInfo.exported)

        val targetEighteenPackages = mapOf(
            // 기본 기능 (2)
            BellActivity::class.java to "com.mins822.csattime.bell",
            StopwatchActivity::class.java to "com.mins822.csattime.stopwatch",
            // 공통 화면 (3)
            AllServicesActivity::class.java to "com.mins822.csattime.allservices",
            SearchActivity::class.java to "com.mins822.csattime.search",
            NavigationActivity::class.java to "com.mins822.csattime.navigation",
            // 시험 운영 (4)
            BellManagementActivity::class.java to "com.mins822.csattime.bellmanagement",
            ExamHallModeActivity::class.java to "com.mins822.csattime.examhall",
            BellSoundManagementActivity::class.java to "com.mins822.csattime.bellsound",
            ExamTimetableActivity::class.java to "com.mins822.csattime.examtimetable",
            // 학습 관리 (4)
            StudyPlanActivity::class.java to "com.mins822.csattime.studyplan",
            StudyRecordActivity::class.java to "com.mins822.csattime.studyrecord",
            ProgressManagementActivity::class.java to "com.mins822.csattime.progress",
            SubjectManagementActivity::class.java to "com.mins822.csattime.subject",
            // 일정 관리 (5)
            ExamScheduleActivity::class.java to "com.mins822.csattime.examschedule",
            ClassScheduleActivity::class.java to "com.mins822.csattime.classschedule",
            PersonalScheduleActivity::class.java to "com.mins822.csattime.personalschedule",
            DdayActivity::class.java to "com.mins822.csattime.dday",
            ScheduleNotificationActivity::class.java to "com.mins822.csattime.schedulenotification"
        )
        assertEquals("Target activity count must be exactly 18", 18, targetEighteenPackages.size)

        val supplementaryPackages = mapOf(
            ReservationActivity::class.java to "com.mins822.csattime.reservation",
            GroupManagementActivity::class.java to "com.mins822.csattime.group",
            SoundLibraryActivity::class.java to "com.mins822.csattime.sound"
        )

        (targetEighteenPackages + supplementaryPackages).forEach { (clazz, expectedPkg) ->
            assertEquals(expectedPkg, clazz.`package`?.name)
            val info = pm.getActivityInfo(
                ComponentName(context, clazz),
                PackageManager.GET_META_DATA
            )
            assertNotNull("${clazz.simpleName} must be registered in AndroidManifest", info)
            assertFalse("${clazz.simpleName} must have exported=false", info.exported)
        }

        // 기존 통합 Activity(ExamOperationActivity / ScheduleManagementActivity)가 Manifest에서 제거되었는지 확인
        val removedClassNames = listOf(
            "com.mins822.csattime.exam.ExamOperationActivity",
            "com.mins822.csattime.schedule.ScheduleManagementActivity"
        )
        removedClassNames.forEach { removedName ->
            val exists = runCatching {
                pm.getActivityInfo(ComponentName(context.packageName, removedName), PackageManager.GET_META_DATA)
            }.isSuccess
            assertFalse("Consolidated $removedName should no longer be registered", exists)
        }
    }

    @Test
    fun launcherIntents_targetAllEighteenActivitiesAndPreserveExtras() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 기본 기능 (2)
        val bellIntent = AllServicesActivityLauncher.bellIntent(context, infoSectionIndex = 2)
        assertEquals(BellActivity::class.java.name, bellIntent.component?.className)
        assertEquals(2, bellIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1))

        val stopwatchIntent = AllServicesActivityLauncher.stopwatchForPlanItemIntent(
            context = context,
            planId = "plan_1",
            planItemId = "item_2",
            subjectId = "sub_3",
            materialId = "mat_4",
            chapterId = "ch_5",
            label = "국어 비문학"
        )
        assertEquals(StopwatchActivity::class.java.name, stopwatchIntent.component?.className)
        assertEquals("plan_1", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_PLAN_ID))
        assertEquals("국어 비문학", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_STOPWATCH_LABEL))

        // 공통 화면 (3)
        val allServicesIntent = AllServicesActivityLauncher.allServicesIntent(
            context = context,
            destinationKey = "settings",
            settingsScrollIndex = 4
        )
        assertEquals(AllServicesActivity::class.java.name, allServicesIntent.component?.className)
        assertEquals("settings", allServicesIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_ALL_SERVICES_DESTINATION))
        assertEquals(4, allServicesIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_SETTINGS_SCROLL_INDEX, -1))

        val searchIntent = AllServicesActivityLauncher.searchIntent(
            context = context,
            initialTab = NavigationViewModel.STOPWATCH_TAB_INDEX,
            initialQuery = "타종"
        )
        assertEquals(SearchActivity::class.java.name, searchIntent.component?.className)
        assertEquals(NavigationViewModel.STOPWATCH_TAB_INDEX, searchIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_INITIAL_TAB, -1))
        assertEquals("타종", searchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SEARCH_QUERY))

        val navIntent = AllServicesActivityLauncher.navigationIntent(context, NavigationViewModel.ALL_SERVICES_TAB_INDEX)
        assertEquals(NavigationActivity::class.java.name, navIntent.component?.className)
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, navIntent.getIntExtra(TimerWakeLockService.EXTRA_OPEN_TAB, -1))

        // 시험 운영 (4) - 개별 메서드 및 examOperationIntent 디스패처 검증
        assertEquals(
            BellManagementActivity::class.java.name,
            AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.BELL_MANAGEMENT, 1).component?.className
        )
        assertEquals(
            ExamHallModeActivity::class.java.name,
            AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.EXAM_HALL_MODE).component?.className
        )
        assertEquals(
            BellSoundManagementActivity::class.java.name,
            AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.BELL_SOUND_MANAGEMENT).component?.className
        )
        assertEquals(
            ExamTimetableActivity::class.java.name,
            AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.EXAM_TIMETABLE, 2).component?.className
        )

        // 학습 관리 (4)
        assertEquals(StudyPlanActivity::class.java.name, AllServicesActivityLauncher.studyPlanIntent(context).component?.className)
        assertEquals(StudyRecordActivity::class.java.name, AllServicesActivityLauncher.studyRecordIntent(context).component?.className)
        assertEquals(ProgressManagementActivity::class.java.name, AllServicesActivityLauncher.progressManagementIntent(context, "m1").component?.className)
        assertEquals(SubjectManagementActivity::class.java.name, AllServicesActivityLauncher.subjectManagementIntent(context, "s1").component?.className)

        // 일정 관리 (5) - 개별 메서드 및 scheduleManagementIntent 디스패처 검증
        assertEquals(
            ExamScheduleActivity::class.java.name,
            AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.EXAM_MOCK_SCHEDULE).component?.className
        )
        assertEquals(
            ClassScheduleActivity::class.java.name,
            AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE).component?.className
        )
        assertEquals(
            PersonalScheduleActivity::class.java.name,
            AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.PERSONAL_SCHEDULE).component?.className
        )
        assertEquals(
            DdayActivity::class.java.name,
            AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.D_DAY).component?.className
        )
        assertEquals(
            ScheduleNotificationActivity::class.java.name,
            AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.SCHEDULE_ALERTS).component?.className
        )
    }

    @Test
    fun allFeatureViewModels_shareSingleAppContainerRepositoriesAndTimerRuntime() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer.get(app)

        val bellVm = BellViewModel(app)
        val stopwatchVm = StopwatchViewModel(app)
        val allServicesVm = AllServicesViewModel(app)
        val searchVm = SearchViewModel(app)
        val examVm = ExamOperationViewModel(app)
        val scheduleVm = ScheduleViewModel(app)
        val reservationVm = ReservationViewModel(app, SavedStateHandle())
        val groupVm = GroupManagementViewModel(app)
        val soundVm = SoundLibraryViewModel(app)
        val studyVm = StudyViewModel(app)
        val settingsVm = SettingsViewModel(app)

        assertSame(container.timerRuntimeController, bellVm.timerRuntimeController)
        assertSame(container.timerRuntimeController, stopwatchVm.timerRuntimeController)
        assertSame(container.timerRuntimeController, examVm.timerRuntimeController)
        assertSame(container.timerRuntimeController, studyVm.timerRuntimeController)

        assertSame(container.soundRepository, bellVm.soundRepository)
        assertSame(container.soundRepository, allServicesVm.soundRepository)
        assertSame(container.soundRepository, searchVm.soundRepository)
        assertSame(container.soundRepository, examVm.soundRepository)
        assertSame(container.soundRepository, scheduleVm.soundRepository)
        assertSame(container.soundRepository, reservationVm.soundRepository)
        assertSame(container.soundRepository, groupVm.soundRepository)
        assertSame(container.soundRepository, soundVm.soundRepository)

        assertSame(container.appSettingsRepository, bellVm.settingsRepository)
        assertSame(container.appSettingsRepository, stopwatchVm.settingsRepository)
        assertSame(container.appSettingsRepository, allServicesVm.settingsRepository)
        assertSame(container.appSettingsRepository, searchVm.settingsRepository)
        assertSame(container.appSettingsRepository, examVm.settingsRepository)
        assertSame(container.appSettingsRepository, scheduleVm.settingsRepository)
        assertSame(container.appSettingsRepository, reservationVm.settingsRepository)
        assertSame(container.appSettingsRepository, studyVm.settingsRepository)
        assertSame(container.appSettingsRepository, settingsVm.settingsRepository)

        assertSame(container.subjectRepository, studyVm.subjectRepository)
        assertSame(container.progressRepository, studyVm.progressRepository)
    }

    private fun <T : android.app.Activity> launchVerifyAndDestroy(
        clazz: Class<T>,
        intent: android.content.Intent,
        onRunning: (org.robolectric.android.controller.ActivityController<T>) -> Unit = {}
    ) {
        val controller = Robolectric.buildActivity(clazz, intent).create().start().resume()
        try {
            assertNotNull("${clazz.simpleName} should be created", controller.get())
            onRunning(controller)
        } finally {
            controller.get().finish()
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun coreAndCommonActivities_launchHandleNewIntentAndDestroyCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        launchVerifyAndDestroy(BellActivity::class.java, AllServicesActivityLauncher.bellIntent(context)) { ctrl ->
            ctrl.newIntent(AllServicesActivityLauncher.bellIntent(context, infoSectionIndex = 0))
        }

        launchVerifyAndDestroy(
            StopwatchActivity::class.java,
            AllServicesActivityLauncher.stopwatchForPlanItemIntent(
                context = context,
                planId = "plan_shared",
                planItemId = "item_shared",
                label = "수학 미적분"
            )
        ) { ctrl ->
            val sharedContext = AppContainer.get(context).timerRuntimeController.state.value.stopwatchContext
            assertEquals("plan_shared", sharedContext.planId)
            assertEquals("수학 미적분", sharedContext.label)
            ctrl.newIntent(
                AllServicesActivityLauncher.stopwatchForPlanItemIntent(
                    context = context,
                    planId = "plan_updated",
                    planItemId = "item_updated",
                    label = "영어 독해"
                )
            )
            assertEquals("plan_updated", AppContainer.get(context).timerRuntimeController.state.value.stopwatchContext.planId)
        }

        launchVerifyAndDestroy(AllServicesActivity::class.java, AllServicesActivityLauncher.allServicesIntent(context)) { ctrl ->
            ctrl.newIntent(AllServicesActivityLauncher.allServicesIntent(context, destinationKey = "settings"))
        }

        launchVerifyAndDestroy(SearchActivity::class.java, AllServicesActivityLauncher.searchIntent(context)) { ctrl ->
            ctrl.newIntent(AllServicesActivityLauncher.searchIntent(context, initialTab = NavigationViewModel.STOPWATCH_TAB_INDEX))
        }

        launchVerifyAndDestroy(
            NavigationActivity::class.java,
            AllServicesActivityLauncher.navigationIntent(context, NavigationViewModel.BELL_TAB_INDEX)
        ) { ctrl ->
            ctrl.newIntent(AllServicesActivityLauncher.navigationIntent(context, NavigationViewModel.ALL_SERVICES_TAB_INDEX))
        }
    }

    @Test
    fun examLearningAndScheduleActivities_launchAndDestroyCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 시험 운영 (4)
        launchVerifyAndDestroy(BellManagementActivity::class.java, AllServicesActivityLauncher.bellManagementIntent(context)) { ctrl ->
            ctrl.newIntent(AllServicesActivityLauncher.bellManagementIntent(context, infoSectionIndex = 1))
        }
        launchVerifyAndDestroy(ExamHallModeActivity::class.java, AllServicesActivityLauncher.examHallModeIntent(context))
        launchVerifyAndDestroy(BellSoundManagementActivity::class.java, AllServicesActivityLauncher.bellSoundManagementIntent(context))
        launchVerifyAndDestroy(ExamTimetableActivity::class.java, AllServicesActivityLauncher.examTimetableIntent(context)) { ctrl ->
            ctrl.newIntent(AllServicesActivityLauncher.examTimetableIntent(context, infoSectionIndex = 2))
        }

        // 학습 관리 (4)
        launchVerifyAndDestroy(StudyPlanActivity::class.java, AllServicesActivityLauncher.studyPlanIntent(context))
        launchVerifyAndDestroy(StudyRecordActivity::class.java, AllServicesActivityLauncher.studyRecordIntent(context))
        launchVerifyAndDestroy(ProgressManagementActivity::class.java, AllServicesActivityLauncher.progressManagementIntent(context, "m1"))
        launchVerifyAndDestroy(SubjectManagementActivity::class.java, AllServicesActivityLauncher.subjectManagementIntent(context, "s1"))

        // 일정 관리 (5)
        launchVerifyAndDestroy(ExamScheduleActivity::class.java, AllServicesActivityLauncher.examScheduleIntent(context))
        launchVerifyAndDestroy(ClassScheduleActivity::class.java, AllServicesActivityLauncher.classScheduleIntent(context))
        launchVerifyAndDestroy(PersonalScheduleActivity::class.java, AllServicesActivityLauncher.personalScheduleIntent(context))
        launchVerifyAndDestroy(DdayActivity::class.java, AllServicesActivityLauncher.ddayIntent(context))
        launchVerifyAndDestroy(ScheduleNotificationActivity::class.java, AllServicesActivityLauncher.scheduleNotificationIntent(context))
    }
}
