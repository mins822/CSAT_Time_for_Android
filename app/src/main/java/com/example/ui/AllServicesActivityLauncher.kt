package com.example.ui

import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.alarm.TimerWakeLockService
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.LearningManagementItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.viewmodel.NavigationViewModel
import com.mins822.csattime.allservices.AllServicesActivity
import com.mins822.csattime.bell.BellActivity
import com.mins822.csattime.bellmanagement.BellManagementActivity
import com.mins822.csattime.bellsound.BellSoundManagementActivity
import com.mins822.csattime.classschedule.ClassScheduleActivity
import com.mins822.csattime.dayplanner.DayPlannerActivity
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
import com.mins822.csattime.studyapps.StudyAppsActivity
import com.mins822.csattime.studyplan.StudyPlanActivity
import com.mins822.csattime.studyrecord.StudyRecordActivity
import com.mins822.csattime.subject.SubjectManagementActivity
import com.mins822.csattime.weeklyroutine.WeeklyRoutineActivity
import com.mins822.csattime.yearplanner.YearPlannerActivity

/**
 * 18개 기능별 독립 Activity 및 보조 실행 Activity를 일관되게 실행하는 통합 런처.
 *
 * - 기본 기능: BellActivity, StopwatchActivity
 * - 공통 화면: AllServicesActivity, SearchActivity, NavigationActivity
 * - 시험 운영: BellManagementActivity, ExamHallModeActivity, BellSoundManagementActivity, ExamTimetableActivity
 * - 학습 관리: StudyPlanActivity, StudyRecordActivity, ProgressManagementActivity, SubjectManagementActivity
 * - 일정 관리: ExamScheduleActivity, ClassScheduleActivity, PersonalScheduleActivity, DdayActivity, ScheduleNotificationActivity
 * - 보조 실행 진입점: ReservationActivity, GroupManagementActivity, SoundLibraryActivity
 */
object AllServicesActivityLauncher {
    const val EXTRA_EXAM_ITEM = "extra_exam_operation_item"
    const val EXTRA_OPEN_INFO_SECTION = "extra_open_info_section"

    /** 타종 화면(BellActivity)이 열린 직후 해당 타임테이블 단계부터 타종을 시작하도록 전달하는 nodeId */
    const val EXTRA_BELL_START_NODE_ID = "extra_bell_start_node_id"
    const val EXTRA_SUBJECT_ID = "extra_subject_id"
    const val EXTRA_MATERIAL_ID = "extra_material_id"
    const val EXTRA_PLAN_ID = "extra_plan_id"
    /** 일일 플래너 Intent 계약: 자정 기준 일수(`PlannerDate.epochDay`, Long) */
    const val EXTRA_EPOCH_DAY = "extra_epoch_day"
    const val EXTRA_PLAN_ITEM_ID = "extra_plan_item_id"
    const val EXTRA_CHAPTER_ID = "extra_chapter_id"
    const val EXTRA_STOPWATCH_LABEL = "extra_stopwatch_label"
    const val EXTRA_SCHEDULE_ITEM = "extra_schedule_management_item"
    const val EXTRA_GROUP_ID = "extra_group_id"
    const val EXTRA_ALL_SERVICES_DESTINATION = "extra_all_services_destination"
    const val EXTRA_SETTINGS_SCROLL_INDEX = "extra_settings_scroll_index"
    const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    const val EXTRA_SEARCH_QUERY = "extra_search_query"

    // -------------------------------------------------------------------------
    // 1. 기본 기능 (2)
    // -------------------------------------------------------------------------

    fun bellIntent(
        context: Context,
        infoSectionIndex: Int = -1,
        startNodeId: String? = null
    ): Intent = Intent(context, BellActivity::class.java).apply {
        if (infoSectionIndex >= 0) {
            putExtra(EXTRA_OPEN_INFO_SECTION, infoSectionIndex)
        }
        if (!startNodeId.isNullOrBlank()) {
            putExtra(EXTRA_BELL_START_NODE_ID, startNodeId)
        }
    }

    fun launchBell(
        context: Context,
        infoSectionIndex: Int = -1,
        startNodeId: String? = null
    ) {
        context.startActivity(bellIntent(context, infoSectionIndex, startNodeId))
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

    // -------------------------------------------------------------------------
    // 2. 공통 화면 (3)
    // -------------------------------------------------------------------------

    fun allServicesIntent(
        context: Context,
        destinationKey: String? = null,
        settingsScrollIndex: Int = -1
    ): Intent = Intent(context, AllServicesActivity::class.java).apply {
        if (!destinationKey.isNullOrBlank()) {
            putExtra(EXTRA_ALL_SERVICES_DESTINATION, destinationKey)
        }
        if (settingsScrollIndex >= 0) {
            putExtra(EXTRA_SETTINGS_SCROLL_INDEX, settingsScrollIndex)
        }
    }

    fun launchAllServices(
        context: Context,
        destinationKey: String? = null,
        settingsScrollIndex: Int = -1
    ) {
        context.startActivity(allServicesIntent(context, destinationKey, settingsScrollIndex))
    }

    fun searchIntent(
        context: Context,
        initialTab: Int = NavigationViewModel.BELL_TAB_INDEX,
        initialQuery: String? = null
    ): Intent = Intent(context, SearchActivity::class.java).apply {
        putExtra(EXTRA_INITIAL_TAB, initialTab)
        if (!initialQuery.isNullOrBlank()) {
            putExtra(EXTRA_SEARCH_QUERY, initialQuery)
        }
    }

    fun launchSearch(
        context: Context,
        initialTab: Int = NavigationViewModel.BELL_TAB_INDEX,
        initialQuery: String? = null
    ) {
        context.startActivity(searchIntent(context, initialTab, initialQuery))
    }

    fun navigationIntent(
        context: Context,
        tabIndex: Int = NavigationViewModel.BELL_TAB_INDEX
    ): Intent = Intent(context, NavigationActivity::class.java).apply {
        putExtra(TimerWakeLockService.EXTRA_OPEN_TAB, tabIndex)
    }

    fun launchNavigation(
        context: Context,
        tabIndex: Int = NavigationViewModel.BELL_TAB_INDEX
    ) {
        context.startActivity(navigationIntent(context, tabIndex))
    }

    // -------------------------------------------------------------------------
    // 3. 시험 운영 (4)
    // -------------------------------------------------------------------------

    fun bellManagementIntent(
        context: Context,
        infoSectionIndex: Int = -1
    ): Intent = Intent(context, BellManagementActivity::class.java).apply {
        putExtra(EXTRA_EXAM_ITEM, ExamOperationItemId.BELL_MANAGEMENT.name)
        if (infoSectionIndex >= 0) {
            putExtra(EXTRA_OPEN_INFO_SECTION, infoSectionIndex)
        }
    }

    fun launchBellManagement(
        context: Context,
        infoSectionIndex: Int = -1
    ) {
        context.startActivity(bellManagementIntent(context, infoSectionIndex))
    }

    fun examHallModeIntent(context: Context): Intent =
        Intent(context, ExamHallModeActivity::class.java).apply {
            putExtra(EXTRA_EXAM_ITEM, ExamOperationItemId.EXAM_HALL_MODE.name)
        }

    fun launchExamHallMode(context: Context) {
        context.startActivity(examHallModeIntent(context))
    }

    fun bellSoundManagementIntent(context: Context): Intent =
        Intent(context, BellSoundManagementActivity::class.java).apply {
            putExtra(EXTRA_EXAM_ITEM, ExamOperationItemId.BELL_SOUND_MANAGEMENT.name)
        }

    fun launchBellSoundManagement(context: Context) {
        context.startActivity(bellSoundManagementIntent(context))
    }

    fun examTimetableIntent(
        context: Context,
        infoSectionIndex: Int = -1
    ): Intent = Intent(context, ExamTimetableActivity::class.java).apply {
        putExtra(EXTRA_EXAM_ITEM, ExamOperationItemId.EXAM_TIMETABLE.name)
        if (infoSectionIndex >= 0) {
            putExtra(EXTRA_OPEN_INFO_SECTION, infoSectionIndex)
        }
    }

    fun launchExamTimetable(
        context: Context,
        infoSectionIndex: Int = -1
    ) {
        context.startActivity(examTimetableIntent(context, infoSectionIndex))
    }

    fun examOperationIntent(
        context: Context,
        item: ExamOperationItemId = ExamOperationItemId.BELL_MANAGEMENT,
        infoSectionIndex: Int = -1
    ): Intent = when (item) {
        ExamOperationItemId.BELL_MANAGEMENT -> bellManagementIntent(context, infoSectionIndex)
        ExamOperationItemId.EXAM_HALL_MODE -> examHallModeIntent(context)
        ExamOperationItemId.BELL_SOUND_MANAGEMENT -> bellSoundManagementIntent(context)
        ExamOperationItemId.EXAM_TIMETABLE -> examTimetableIntent(context, infoSectionIndex)
    }

    fun launchExamOperation(
        context: Context,
        item: ExamOperationItemId = ExamOperationItemId.BELL_MANAGEMENT,
        infoSectionIndex: Int = -1
    ) {
        context.startActivity(examOperationIntent(context, item, infoSectionIndex))
    }

    // -------------------------------------------------------------------------
    // 4. 학습 관리 (4)
    // -------------------------------------------------------------------------

    fun studyPlanIntent(context: Context): Intent =
        Intent(context, StudyPlanActivity::class.java)

    fun launchStudyPlan(context: Context) {
        context.startActivity(studyPlanIntent(context))
    }

    fun yearPlannerIntent(context: Context): Intent =
        Intent(context, YearPlannerActivity::class.java)

    fun launchYearPlanner(context: Context) {
        context.startActivity(yearPlannerIntent(context))
    }

    fun dayPlannerIntent(context: Context, epochDay: Long? = null): Intent =
        Intent(context, DayPlannerActivity::class.java).apply {
            if (epochDay != null) putExtra(EXTRA_EPOCH_DAY, epochDay)
        }

    fun launchDayPlanner(context: Context, epochDay: Long? = null) {
        context.startActivity(dayPlannerIntent(context, epochDay))
    }

    fun weeklyRoutineIntent(context: Context): Intent =
        Intent(context, WeeklyRoutineActivity::class.java)

    fun launchWeeklyRoutine(context: Context) {
        context.startActivity(weeklyRoutineIntent(context))
    }

    fun studyRecordIntent(context: Context): Intent =
        Intent(context, StudyRecordActivity::class.java)

    fun launchStudyRecord(context: Context) {
        context.startActivity(studyRecordIntent(context))
    }

    fun studyAppsIntent(context: Context): Intent =
        Intent(context, StudyAppsActivity::class.java)

    fun launchStudyApps(context: Context) {
        context.startActivity(studyAppsIntent(context))
    }

    fun launchConnectedAppsSettings(context: Context) {
        launchStudyApps(context)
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

    fun launchLearningItem(context: Context, item: LearningManagementItemId) {
        when (item) {
            LearningManagementItemId.STUDY_PLAN -> launchStudyPlan(context)
            LearningManagementItemId.SUBJECT_MANAGEMENT -> launchSubjectManagement(context)
            LearningManagementItemId.PROGRESS_MANAGEMENT -> launchProgressManagement(context)
            LearningManagementItemId.STUDY_RECORD -> launchStudyRecord(context)
        }
    }

    // -------------------------------------------------------------------------
    // 5. 일정 관리 (5)
    // -------------------------------------------------------------------------

    fun examScheduleIntent(context: Context): Intent =
        Intent(context, ExamScheduleActivity::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ITEM, ScheduleManagementItemId.EXAM_MOCK_SCHEDULE.name)
        }

    fun launchExamSchedule(context: Context) {
        context.startActivity(examScheduleIntent(context))
    }

    fun classScheduleIntent(context: Context): Intent =
        Intent(context, ClassScheduleActivity::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ITEM, ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE.name)
        }

    fun launchClassSchedule(context: Context) {
        context.startActivity(classScheduleIntent(context))
    }

    fun personalScheduleIntent(context: Context): Intent =
        Intent(context, PersonalScheduleActivity::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ITEM, ScheduleManagementItemId.PERSONAL_SCHEDULE.name)
        }

    fun launchPersonalSchedule(context: Context) {
        context.startActivity(personalScheduleIntent(context))
    }

    fun ddayIntent(context: Context): Intent =
        Intent(context, DdayActivity::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ITEM, ScheduleManagementItemId.D_DAY.name)
        }

    fun launchDday(context: Context) {
        context.startActivity(ddayIntent(context))
    }

    fun scheduleNotificationIntent(context: Context): Intent =
        Intent(context, ScheduleNotificationActivity::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ITEM, ScheduleManagementItemId.SCHEDULE_ALERTS.name)
        }

    fun launchScheduleNotification(context: Context) {
        context.startActivity(scheduleNotificationIntent(context))
    }

    fun scheduleManagementIntent(
        context: Context,
        item: ScheduleManagementItemId = ScheduleManagementItemId.EXAM_MOCK_SCHEDULE
    ): Intent = when (item) {
        ScheduleManagementItemId.EXAM_MOCK_SCHEDULE -> examScheduleIntent(context)
        ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE -> classScheduleIntent(context)
        ScheduleManagementItemId.PERSONAL_SCHEDULE -> personalScheduleIntent(context)
        ScheduleManagementItemId.D_DAY -> ddayIntent(context)
        ScheduleManagementItemId.SCHEDULE_ALERTS -> scheduleNotificationIntent(context)
    }

    fun launchScheduleManagement(
        context: Context,
        item: ScheduleManagementItemId = ScheduleManagementItemId.EXAM_MOCK_SCHEDULE
    ) {
        context.startActivity(scheduleManagementIntent(context, item))
    }

    // -------------------------------------------------------------------------
    // 6. 보조 독립 실행 진입점 (예약 · 그룹 관리 · 사운드 보관함) 및 MainActivity 탭 전환
    // -------------------------------------------------------------------------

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

    fun mainTabIntent(context: Context, tabIndex: Int): Intent =
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(TimerWakeLockService.EXTRA_OPEN_TAB, tabIndex)
        }

    fun mainAllServicesDestinationIntent(
        context: Context,
        destinationKey: String?
    ): Intent = Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(TimerWakeLockService.EXTRA_OPEN_TAB, NavigationViewModel.ALL_SERVICES_TAB_INDEX)
        if (!destinationKey.isNullOrBlank()) {
            putExtra(EXTRA_ALL_SERVICES_DESTINATION, destinationKey)
        }
    }

    fun launchMainAllServicesDestination(
        context: Context,
        destinationKey: String?
    ) {
        context.startActivity(mainAllServicesDestinationIntent(context, destinationKey))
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
