package com.example.update

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.example.data.local.AppContainer
import com.example.ui.AllServicesActivityLauncher
import com.mins822.csattime.bell.BellActivity
import com.mins822.csattime.exam.ExamOperationActivity
import com.mins822.csattime.group.GroupManagementActivity
import com.mins822.csattime.progress.ProgressManagementActivity
import com.mins822.csattime.reservation.ReservationActivity
import com.mins822.csattime.schedule.ScheduleManagementActivity
import com.mins822.csattime.sound.SoundLibraryActivity
import com.mins822.csattime.stopwatch.StopwatchActivity
import com.mins822.csattime.studyplan.StudyPlanActivity
import com.mins822.csattime.studyrecord.StudyRecordActivity
import com.mins822.csattime.subject.SubjectManagementActivity
import com.example.ui.features.bell.BellViewModel
import com.example.ui.features.group.GroupManagementViewModel
import com.example.ui.features.reservation.ReservationViewModel
import com.example.ui.features.settings.SettingsViewModel
import com.example.ui.features.sound.SoundLibraryViewModel
import com.example.ui.features.stopwatch.StopwatchViewModel
import com.example.ui.features.study.StudyViewModel
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ScheduleManagementItemId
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
 * 기능별 Activity 독립화(11개 기능 Activity + com.mins822.csattime.<feature> 패키지 규격 + 공통 ViewModel/AppContainer 공유 + 인텐트/재생성 안정성) 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureActivityIndependenceTest {

    @Test
    fun allElevenFeatureActivities_areRegisteredInManifestWithExportedFalse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val mainInfo = pm.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("MainActivity must remain exported=true", mainInfo.exported)

        val expectedPackages = mapOf(
            BellActivity::class.java to "com.mins822.csattime.bell",
            StopwatchActivity::class.java to "com.mins822.csattime.stopwatch",
            ReservationActivity::class.java to "com.mins822.csattime.reservation",
            GroupManagementActivity::class.java to "com.mins822.csattime.group",
            SoundLibraryActivity::class.java to "com.mins822.csattime.sound",
            ExamOperationActivity::class.java to "com.mins822.csattime.exam",
            ScheduleManagementActivity::class.java to "com.mins822.csattime.schedule",
            StudyPlanActivity::class.java to "com.mins822.csattime.studyplan",
            StudyRecordActivity::class.java to "com.mins822.csattime.studyrecord",
            ProgressManagementActivity::class.java to "com.mins822.csattime.progress",
            SubjectManagementActivity::class.java to "com.mins822.csattime.subject"
        )

        expectedPackages.forEach { (clazz, expectedPkg) ->
            assertEquals(expectedPkg, clazz.`package`?.name)
            val info = pm.getActivityInfo(
                ComponentName(context, clazz),
                PackageManager.GET_META_DATA
            )
            assertNotNull("${clazz.simpleName} must be registered in AndroidManifest", info)
            assertFalse("${clazz.simpleName} must have exported=false", info.exported)
        }
    }

    @Test
    fun launcherIntents_targetAllElevenActivitiesAndPreserveExtras() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val bellIntent = AllServicesActivityLauncher.bellIntent(context, infoSectionIndex = 2)
        assertEquals(BellActivity::class.java.name, bellIntent.component?.className)
        assertEquals(2, bellIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1))

        val reservationIntent = AllServicesActivityLauncher.reservationIntent(context, groupId = 42L)
        assertEquals(ReservationActivity::class.java.name, reservationIntent.component?.className)
        assertEquals(42L, reservationIntent.getLongExtra(AllServicesActivityLauncher.EXTRA_GROUP_ID, -1L))

        val groupIntent = AllServicesActivityLauncher.groupManagementIntent(context)
        assertEquals(GroupManagementActivity::class.java.name, groupIntent.component?.className)

        val soundLibIntent = AllServicesActivityLauncher.soundLibraryIntent(context)
        assertEquals(SoundLibraryActivity::class.java.name, soundLibIntent.component?.className)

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
        assertEquals("item_2", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_PLAN_ITEM_ID))
        assertEquals("sub_3", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SUBJECT_ID))
        assertEquals("mat_4", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID))
        assertEquals("ch_5", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_CHAPTER_ID))
        assertEquals("국어 비문학", stopwatchIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_STOPWATCH_LABEL))

        val examIntent = AllServicesActivityLauncher.examOperationIntent(
            context = context,
            item = ExamOperationItemId.BELL_SOUND_MANAGEMENT,
            infoSectionIndex = 1
        )
        assertEquals(ExamOperationActivity::class.java.name, examIntent.component?.className)
        assertEquals(ExamOperationItemId.BELL_SOUND_MANAGEMENT.name, examIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_EXAM_ITEM))

        val scheduleIntent = AllServicesActivityLauncher.scheduleManagementIntent(
            context = context,
            item = ScheduleManagementItemId.D_DAY
        )
        assertEquals(ScheduleManagementActivity::class.java.name, scheduleIntent.component?.className)
        assertEquals(ScheduleManagementItemId.D_DAY.name, scheduleIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SCHEDULE_ITEM))

        assertEquals(StudyPlanActivity::class.java.name, AllServicesActivityLauncher.studyPlanIntent(context).component?.className)
        assertEquals(StudyRecordActivity::class.java.name, AllServicesActivityLauncher.studyRecordIntent(context).component?.className)
        assertEquals(ProgressManagementActivity::class.java.name, AllServicesActivityLauncher.progressManagementIntent(context, "m1").component?.className)
        assertEquals(SubjectManagementActivity::class.java.name, AllServicesActivityLauncher.subjectManagementIntent(context, "s1").component?.className)
    }

    @Test
    fun featureViewModels_shareSingleAppContainerAndTimerRuntimeController() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer.get(app)

        val bellVm = BellViewModel(app)
        val stopwatchVm = StopwatchViewModel(app)
        val reservationVm = ReservationViewModel(app, SavedStateHandle())
        val groupVm = GroupManagementViewModel(app)
        val soundVm = SoundLibraryViewModel(app)
        val studyVm = StudyViewModel(app)
        val settingsVm = SettingsViewModel(app)

        assertSame(container.timerRuntimeController, bellVm.timerRuntimeController)
        assertSame(container.timerRuntimeController, stopwatchVm.timerRuntimeController)
        assertSame(container.timerRuntimeController, studyVm.timerRuntimeController)

        assertSame(container.soundRepository, bellVm.soundRepository)
        assertSame(container.soundRepository, reservationVm.soundRepository)
        assertSame(container.soundRepository, groupVm.soundRepository)
        assertSame(container.soundRepository, soundVm.soundRepository)

        assertSame(container.appSettingsRepository, bellVm.settingsRepository)
        assertSame(container.appSettingsRepository, stopwatchVm.settingsRepository)
        assertSame(container.appSettingsRepository, reservationVm.settingsRepository)
        assertSame(container.appSettingsRepository, studyVm.settingsRepository)
        assertSame(container.appSettingsRepository, settingsVm.settingsRepository)

        assertSame(container.subjectRepository, studyVm.subjectRepository)
        assertSame(container.progressRepository, studyVm.progressRepository)
    }

    @Test
    fun newIndependentActivities_launchHandleNewIntentAndFinishCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val bellController = Robolectric.buildActivity(
            BellActivity::class.java,
            AllServicesActivityLauncher.bellIntent(context)
        ).setup()
        assertNotNull(bellController.get())
        bellController.newIntent(AllServicesActivityLauncher.bellIntent(context, infoSectionIndex = 0))
        bellController.get().finish()

        val reservationController = Robolectric.buildActivity(
            ReservationActivity::class.java,
            AllServicesActivityLauncher.reservationIntent(context, groupId = 7L)
        ).setup()
        assertNotNull(reservationController.get())
        reservationController.newIntent(AllServicesActivityLauncher.reservationIntent(context, groupId = 9L))
        reservationController.get().finish()

        val groupController = Robolectric.buildActivity(
            GroupManagementActivity::class.java,
            AllServicesActivityLauncher.groupManagementIntent(context)
        ).setup()
        assertNotNull(groupController.get())
        groupController.get().finish()

        val soundLibController = Robolectric.buildActivity(
            SoundLibraryActivity::class.java,
            AllServicesActivityLauncher.soundLibraryIntent(context)
        ).setup()
        assertNotNull(soundLibController.get())
        soundLibController.get().finish()

        val stopwatchController = Robolectric.buildActivity(
            StopwatchActivity::class.java,
            AllServicesActivityLauncher.stopwatchForPlanItemIntent(
                context = context,
                planId = "plan_shared",
                planItemId = "item_shared",
                label = "수학 미적분"
            )
        ).setup()
        assertNotNull(stopwatchController.get())
        val sharedContext = AppContainer.get(context).timerRuntimeController.state.value.stopwatchContext
        assertEquals("plan_shared", sharedContext.planId)
        assertEquals("item_shared", sharedContext.planItemId)
        assertEquals("수학 미적분", sharedContext.label)

        stopwatchController.newIntent(
            AllServicesActivityLauncher.stopwatchForPlanItemIntent(
                context = context,
                planId = "plan_updated",
                planItemId = "item_updated",
                label = "영어 독해"
            )
        )
        val updatedContext = AppContainer.get(context).timerRuntimeController.state.value.stopwatchContext
        assertEquals("plan_updated", updatedContext.planId)
        assertEquals("영어 독해", updatedContext.label)
        stopwatchController.get().finish()
    }
}
