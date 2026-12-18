package com.example.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.mins822.csattime.allservices.AllServicesActivity
import com.mins822.csattime.bell.BellActivity
import com.mins822.csattime.bellmanagement.BellManagementActivity
import com.mins822.csattime.bellsound.BellSoundManagementActivity
import com.mins822.csattime.classschedule.ClassScheduleActivity
import com.mins822.csattime.dday.DdayActivity
import com.mins822.csattime.examhall.ExamHallModeActivity
import com.mins822.csattime.examschedule.ExamScheduleActivity
import com.mins822.csattime.examtimetable.ExamTimetableActivity
import com.mins822.csattime.navigation.NavigationActivity
import com.mins822.csattime.personalschedule.PersonalScheduleActivity
import com.mins822.csattime.progress.ProgressManagementActivity
import com.mins822.csattime.schedulenotification.ScheduleNotificationActivity
import com.mins822.csattime.search.SearchActivity
import com.mins822.csattime.stopwatch.StopwatchActivity
import com.mins822.csattime.studyplan.StudyPlanActivity
import com.mins822.csattime.studyrecord.StudyRecordActivity
import com.mins822.csattime.subject.SubjectManagementActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 18개 기능별 독립 Activity 실행 및 인텐트 전달 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeatureActivitiesLaunchTest {

    @Test
    fun allStandaloneFeatureActivities_createSuccessfullyWithExpectedIntents() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        Robolectric.buildActivity(BellActivity::class.java, AllServicesActivityLauncher.bellIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        Robolectric.buildActivity(StopwatchActivity::class.java, AllServicesActivityLauncher.stopwatchIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        Robolectric.buildActivity(AllServicesActivity::class.java, AllServicesActivityLauncher.allServicesIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        Robolectric.buildActivity(SearchActivity::class.java, AllServicesActivityLauncher.searchIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        Robolectric.buildActivity(NavigationActivity::class.java, AllServicesActivityLauncher.navigationIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val bellMgmtIntent = AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.BELL_MANAGEMENT, infoSectionIndex = 1)
        assertEquals(ExamOperationItemId.BELL_MANAGEMENT.name, bellMgmtIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_EXAM_ITEM))
        Robolectric.buildActivity(BellManagementActivity::class.java, bellMgmtIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val examHallIntent = AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.EXAM_HALL_MODE)
        assertEquals(ExamOperationItemId.EXAM_HALL_MODE.name, examHallIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_EXAM_ITEM))
        Robolectric.buildActivity(ExamHallModeActivity::class.java, examHallIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val bellSoundIntent = AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.BELL_SOUND_MANAGEMENT)
        Robolectric.buildActivity(BellSoundManagementActivity::class.java, bellSoundIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val timetableIntent = AllServicesActivityLauncher.examOperationIntent(context, ExamOperationItemId.EXAM_TIMETABLE)
        Robolectric.buildActivity(ExamTimetableActivity::class.java, timetableIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        Robolectric.buildActivity(StudyPlanActivity::class.java, AllServicesActivityLauncher.studyPlanIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val subjectIntent = AllServicesActivityLauncher.subjectManagementIntent(context, subjectId = "math_1")
        assertEquals("math_1", subjectIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SUBJECT_ID))
        Robolectric.buildActivity(SubjectManagementActivity::class.java, subjectIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val progressIntent = AllServicesActivityLauncher.progressManagementIntent(context, materialId = "mat_1")
        assertEquals("mat_1", progressIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID))
        Robolectric.buildActivity(ProgressManagementActivity::class.java, progressIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        Robolectric.buildActivity(StudyRecordActivity::class.java, AllServicesActivityLauncher.studyRecordIntent(context)).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val examSchedIntent = AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.EXAM_MOCK_SCHEDULE)
        Robolectric.buildActivity(ExamScheduleActivity::class.java, examSchedIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val classSchedIntent = AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE)
        Robolectric.buildActivity(ClassScheduleActivity::class.java, classSchedIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val personalSchedIntent = AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.PERSONAL_SCHEDULE)
        Robolectric.buildActivity(PersonalScheduleActivity::class.java, personalSchedIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val ddayIntent = AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.D_DAY)
        assertEquals(ScheduleManagementItemId.D_DAY.name, ddayIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SCHEDULE_ITEM))
        Robolectric.buildActivity(DdayActivity::class.java, ddayIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val alertSchedIntent = AllServicesActivityLauncher.scheduleManagementIntent(context, ScheduleManagementItemId.SCHEDULE_ALERTS)
        Robolectric.buildActivity(ScheduleNotificationActivity::class.java, alertSchedIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }
    }
}
