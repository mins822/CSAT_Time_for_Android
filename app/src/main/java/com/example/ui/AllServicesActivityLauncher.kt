package com.example.ui

import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.alarm.TimerWakeLockService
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
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.LearningManagementItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.viewmodel.NavigationViewModel

/**
 * 전체 서비스(시험 운영·학습 관리·일정 관리) 및 핵심 실행 기능(타종·스톱워치·예약·그룹·사운드 보관함)을
 * 기능별 독립 Activity로 실행하는 통합 런처.
 */
object AllServicesActivityLauncher {
    const val EXTRA_EXAM_ITEM = "extra_exam_operation_item"
    const val EXTRA_OPEN_INFO_SECTION = "extra_open_info_section"
    const val EXTRA_SUBJECT_ID = "extra_subject_id"
    const val EXTRA_MATERIAL_ID = "extra_material_id"
    const val EXTRA_PLAN_ID = "extra_plan_id"
    const val EXTRA_PLAN_ITEM_ID = "extra_plan_item_id"
    const val EXTRA_CHAPTER_ID = "extra_chapter_id"
    const val EXTRA_STOPWATCH_LABEL = "extra_stopwatch_label"
    const val EXTRA_SCHEDULE_ITEM = "extra_schedule_management_item"
    const val EXTRA_GROUP_ID = "extra_group_id"

    fun bellIntent(
        context: Context,
        infoSectionIndex: Int = -1
    ): Intent = Intent(context, BellActivity::class.java).apply {
        if (infoSectionIndex >= 0) {
            putExtra(EXTRA_OPEN_INFO_SECTION, infoSectionIndex)
        }
    }

    fun launchBell(
        context: Context,
        infoSectionIndex: Int = -1
    ) {
        context.startActivity(bellIntent(context, infoSectionIndex))
    }

    fun reservationIntent(
        context: Context,
        groupId: Long? = null
    ): Intent = Intent(context, ReservationActivity::class.java).apply {
        if (groupId != null && groupId >= 0L) {
            putExtra(EXTRA_GROUP_ID, groupId)
        }
    }

    fun launchReservation(
        context: Context,
        groupId: Long? = null
    ) {
        context.startActivity(reservationIntent(context, groupId))
    }

    fun groupManagementIntent(context: Context): Intent =
        Intent(context, GroupManagementActivity::class.java)

    fun launchGroupManagement(context: Context) {
        context.startActivity(groupManagementIntent(context))
    }

    fun soundLibraryIntent(context: Context): Intent =
        Intent(context, SoundLibraryActivity::class.java)

    fun launchSoundLibrary(context: Context) {
        context.startActivity(soundLibraryIntent(context))
    }

    fun examOperationIntent(
        context: Context,
        item: ExamOperationItemId = ExamOperationItemId.BELL_MANAGEMENT,
        infoSectionIndex: Int = -1
    ): Intent = Intent(context, ExamOperationActivity::class.java).apply {
        putExtra(EXTRA_EXAM_ITEM, item.name)
        if (infoSectionIndex >= 0) {
            putExtra(EXTRA_OPEN_INFO_SECTION, infoSectionIndex)
        }
    }

    fun launchExamOperation(
        context: Context,
        item: ExamOperationItemId = ExamOperationItemId.BELL_MANAGEMENT,
        infoSectionIndex: Int = -1
    ) {
        context.startActivity(examOperationIntent(context, item, infoSectionIndex))
    }

    fun stopwatchIntent(context: Context): Intent =
        Intent(context, StopwatchActivity::class.java)

    fun stopwatchForPlanItemIntent(
        context: Context,
        planId: String?,
        planItemId: String?,
        subjectId: String? = null,
        materialId: String? = null,
        chapterId: String? = null,
        label: String = ""
    ): Intent = Intent(context, StopwatchActivity::class.java).apply {
        if (!planId.isNullOrBlank()) putExtra(EXTRA_PLAN_ID, planId)
        if (!planItemId.isNullOrBlank()) putExtra(EXTRA_PLAN_ITEM_ID, planItemId)
        if (!subjectId.isNullOrBlank()) putExtra(EXTRA_SUBJECT_ID, subjectId)
        if (!materialId.isNullOrBlank()) putExtra(EXTRA_MATERIAL_ID, materialId)
        if (!chapterId.isNullOrBlank()) putExtra(EXTRA_CHAPTER_ID, chapterId)
        if (label.isNotBlank()) putExtra(EXTRA_STOPWATCH_LABEL, label)
    }

    fun launchStopwatch(context: Context) {
        context.startActivity(stopwatchIntent(context))
    }

    fun launchStopwatchForPlanItem(
        context: Context,
        planId: String?,
        planItemId: String?,
        subjectId: String? = null,
        materialId: String? = null,
        chapterId: String? = null,
        label: String = ""
    ) {
        context.startActivity(
            stopwatchForPlanItemIntent(
                context = context,
                planId = planId,
                planItemId = planItemId,
                subjectId = subjectId,
                materialId = materialId,
                chapterId = chapterId,
                label = label
            )
        )
    }

    fun studyPlanIntent(context: Context): Intent =
        Intent(context, StudyPlanActivity::class.java)

    fun launchStudyPlan(context: Context) {
        context.startActivity(studyPlanIntent(context))
    }

    fun subjectManagementIntent(
        context: Context,
        subjectId: String? = null
    ): Intent = Intent(context, SubjectManagementActivity::class.java).apply {
        if (!subjectId.isNullOrBlank()) {
            putExtra(EXTRA_SUBJECT_ID, subjectId)
        }
    }

    fun launchSubjectManagement(context: Context, subjectId: String? = null) {
        context.startActivity(subjectManagementIntent(context, subjectId))
    }

    fun progressManagementIntent(
        context: Context,
        materialId: String? = null
    ): Intent = Intent(context, ProgressManagementActivity::class.java).apply {
        if (!materialId.isNullOrBlank()) {
            putExtra(EXTRA_MATERIAL_ID, materialId)
        }
    }

    fun launchProgressManagement(context: Context, materialId: String? = null) {
        context.startActivity(progressManagementIntent(context, materialId))
    }

    fun studyRecordIntent(context: Context): Intent =
        Intent(context, StudyRecordActivity::class.java)

    fun launchStudyRecord(context: Context) {
        context.startActivity(studyRecordIntent(context))
    }

    fun scheduleManagementIntent(
        context: Context,
        item: ScheduleManagementItemId = ScheduleManagementItemId.EXAM_MOCK_SCHEDULE
    ): Intent = Intent(context, ScheduleManagementActivity::class.java).apply {
        putExtra(EXTRA_SCHEDULE_ITEM, item.name)
    }

    fun launchScheduleManagement(
        context: Context,
        item: ScheduleManagementItemId = ScheduleManagementItemId.EXAM_MOCK_SCHEDULE
    ) {
        context.startActivity(scheduleManagementIntent(context, item))
    }

    fun launchLearningItem(context: Context, item: LearningManagementItemId) {
        when (item) {
            LearningManagementItemId.STUDY_PLAN -> launchStudyPlan(context)
            LearningManagementItemId.SUBJECT_MANAGEMENT -> launchSubjectManagement(context)
            LearningManagementItemId.PROGRESS_MANAGEMENT -> launchProgressManagement(context)
            LearningManagementItemId.STUDY_RECORD -> launchStudyRecord(context)
        }
    }

    fun mainTabIntent(context: Context, tabIndex: Int): Intent =
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(TimerWakeLockService.EXTRA_OPEN_TAB, tabIndex)
        }

    fun launchMainReservationTab(context: Context) {
        context.startActivity(mainTabIntent(context, NavigationViewModel.RESERVATION_TAB_INDEX))
    }

    fun launchMainSoundLibraryTab(context: Context) {
        context.startActivity(mainTabIntent(context, NavigationViewModel.SOUND_LIBRARY_TAB_INDEX))
    }

    fun launchMainBellTab(context: Context) {
        context.startActivity(mainTabIntent(context, NavigationViewModel.BELL_TAB_INDEX))
    }
}
