package com.example.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.AllServicesActivityLauncher
import com.mins822.csattime.exam.ExamOperationActivity
import com.mins822.csattime.progress.ProgressManagementActivity
import com.mins822.csattime.schedule.ScheduleManagementActivity
import com.mins822.csattime.stopwatch.StopwatchActivity
import com.mins822.csattime.studyplan.StudyPlanActivity
import com.mins822.csattime.studyrecord.StudyRecordActivity
import com.mins822.csattime.subject.SubjectManagementActivity
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ScheduleManagementItemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 전체 서비스 각 기능 및 스톱워치 독립 Activity 실행 및 인텐트 전달 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeatureActivitiesLaunchTest {

    @Test
    fun allStandaloneFeatureActivities_createSuccessfullyWithExpectedIntents() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val examIntent = AllServicesActivityLauncher.examOperationIntent(
            context = context,
            item = ExamOperationItemId.EXAM_HALL_MODE,
            infoSectionIndex = 1
        )
        assertEquals(ExamOperationItemId.EXAM_HALL_MODE.name, examIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_EXAM_ITEM))
        Robolectric.buildActivity(ExamOperationActivity::class.java, examIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val stopwatchIntent = AllServicesActivityLauncher.stopwatchIntent(context)
        Robolectric.buildActivity(StopwatchActivity::class.java, stopwatchIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val studyPlanIntent = AllServicesActivityLauncher.studyPlanIntent(context)
        Robolectric.buildActivity(StudyPlanActivity::class.java, studyPlanIntent).setup().get().also {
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

        val studyRecordIntent = AllServicesActivityLauncher.studyRecordIntent(context)
        Robolectric.buildActivity(StudyRecordActivity::class.java, studyRecordIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }

        val scheduleIntent = AllServicesActivityLauncher.scheduleManagementIntent(
            context = context,
            item = ScheduleManagementItemId.D_DAY
        )
        assertEquals(ScheduleManagementItemId.D_DAY.name, scheduleIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SCHEDULE_ITEM))
        Robolectric.buildActivity(ScheduleManagementActivity::class.java, scheduleIntent).setup().get().also {
            assertNotNull(it)
            it.finish()
        }
    }
}
