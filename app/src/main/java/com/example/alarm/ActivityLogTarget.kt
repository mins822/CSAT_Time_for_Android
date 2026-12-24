package com.example.alarm

/**
 * 개발자 로그 액티비티별 수집 대상의 기능 그룹 (개발자 옵션 화면 묶음 표시용).
 */
enum class ActivityLogFeatureGroup(val titleKo: String, val titleEn: String) {
    MAIN_SHELL("메인·공통 화면", "Main & Shared Screens"),
    BASIC_TIMER("기본 시계·타이머", "Clock & Timers"),
    EXAM_OPERATION("시험 운영", "Exam Operation"),
    LEARNING("학습 관리", "Learning Management"),
    SCHEDULE("일정 관리", "Schedule Management"),
    SOUND_RESERVATION("예약·그룹·사운드", "Reservations, Groups & Sounds"),
    SYSTEM("백그라운드·시스템", "Background & System");

    fun localizedTitle(isKorean: Boolean): String = if (isKorean) titleKo else titleEn
}

/**
 * 앱에 선언된 모든 Activity(26개) + 백그라운드(알람 서비스·리시버·프로세스) 로그 수집 대상 레지스트리.
 *
 * - [enabledPrefKey]: 해당 액티비티의 로그 수집 전체 On/Off
 * - [scopeMaskPrefKey]: 해당 액티비티 안에서 수집할 세부 측정 항목([ActivityLogScope]) 비트마스크
 */
enum class ActivityLogTarget(
    val className: String?,
    val group: ActivityLogFeatureGroup,
    val titleKo: String,
    val titleEn: String
) {
    MAIN("com.example.MainActivity", ActivityLogFeatureGroup.MAIN_SHELL, "메인 (타종 시계·하단 탭 셸)", "Main (Bell Clock & Tab Shell)"),
    NAVIGATION("com.mins822.csattime.navigation.NavigationActivity", ActivityLogFeatureGroup.MAIN_SHELL, "내비게이션 셸", "Navigation Shell"),
    ALL_SERVICES("com.mins822.csattime.allservices.AllServicesActivity", ActivityLogFeatureGroup.MAIN_SHELL, "전체 서비스", "All Services"),
    SEARCH("com.mins822.csattime.search.SearchActivity", ActivityLogFeatureGroup.MAIN_SHELL, "검색", "Search"),

    BELL("com.mins822.csattime.bell.BellActivity", ActivityLogFeatureGroup.BASIC_TIMER, "타종 시계", "Bell Clock"),
    STOPWATCH("com.mins822.csattime.stopwatch.StopwatchActivity", ActivityLogFeatureGroup.BASIC_TIMER, "스톱워치·타이머", "Stopwatch & Timer"),

    BELL_MANAGEMENT("com.mins822.csattime.bellmanagement.BellManagementActivity", ActivityLogFeatureGroup.EXAM_OPERATION, "타종 관리", "Bell Management"),
    EXAM_HALL("com.mins822.csattime.examhall.ExamHallModeActivity", ActivityLogFeatureGroup.EXAM_OPERATION, "시험장 모드", "Exam Hall Mode"),
    BELL_SOUND("com.mins822.csattime.bellsound.BellSoundManagementActivity", ActivityLogFeatureGroup.EXAM_OPERATION, "타종 음원 관리", "Bell Sound Management"),
    EXAM_TIMETABLE("com.mins822.csattime.examtimetable.ExamTimetableActivity", ActivityLogFeatureGroup.EXAM_OPERATION, "시험 시간표", "Exam Timetable"),

    STUDY_PLAN("com.mins822.csattime.studyplan.StudyPlanActivity", ActivityLogFeatureGroup.LEARNING, "학습 계획", "Study Plan"),
    YEAR_PLANNER("com.mins822.csattime.yearplanner.YearPlannerActivity", ActivityLogFeatureGroup.LEARNING, "연간 플래너", "Year Planner"),
    DAY_PLANNER("com.mins822.csattime.dayplanner.DayPlannerActivity", ActivityLogFeatureGroup.LEARNING, "일일 플래너", "Day Planner"),
    WEEKLY_ROUTINE("com.mins822.csattime.weeklyroutine.WeeklyRoutineActivity", ActivityLogFeatureGroup.LEARNING, "주간 루틴", "Weekly Routine"),
    STUDY_RECORD("com.mins822.csattime.studyrecord.StudyRecordActivity", ActivityLogFeatureGroup.LEARNING, "학습 기록", "Study Record"),
    PROGRESS("com.mins822.csattime.progress.ProgressManagementActivity", ActivityLogFeatureGroup.LEARNING, "진도 관리", "Progress Management"),
    SUBJECT("com.mins822.csattime.subject.SubjectManagementActivity", ActivityLogFeatureGroup.LEARNING, "과목 관리", "Subject Management"),
    STUDY_APPS("com.mins822.csattime.studyapps.StudyAppsActivity", ActivityLogFeatureGroup.LEARNING, "학습 앱", "Study Apps"),

    EXAM_SCHEDULE("com.mins822.csattime.examschedule.ExamScheduleActivity", ActivityLogFeatureGroup.SCHEDULE, "시험 일정", "Exam Schedule"),
    CLASS_SCHEDULE("com.mins822.csattime.classschedule.ClassScheduleActivity", ActivityLogFeatureGroup.SCHEDULE, "수업 시간표", "Class Schedule"),
    PERSONAL_SCHEDULE("com.mins822.csattime.personalschedule.PersonalScheduleActivity", ActivityLogFeatureGroup.SCHEDULE, "개인 일정", "Personal Schedule"),
    DDAY("com.mins822.csattime.dday.DdayActivity", ActivityLogFeatureGroup.SCHEDULE, "D-Day", "D-Day"),
    SCHEDULE_NOTIFICATION("com.mins822.csattime.schedulenotification.ScheduleNotificationActivity", ActivityLogFeatureGroup.SCHEDULE, "일정 알림", "Schedule Notifications"),

    RESERVATION("com.mins822.csattime.reservation.ReservationActivity", ActivityLogFeatureGroup.SOUND_RESERVATION, "예약", "Reservations"),
    GROUP_MANAGEMENT("com.mins822.csattime.group.GroupManagementActivity", ActivityLogFeatureGroup.SOUND_RESERVATION, "그룹 관리", "Group Management"),
    SOUND_LIBRARY("com.mins822.csattime.sound.SoundLibraryActivity", ActivityLogFeatureGroup.SOUND_RESERVATION, "사운드 라이브러리", "Sound Library"),

    BACKGROUND(null, ActivityLogFeatureGroup.SYSTEM, "백그라운드 (알람 서비스·리시버·화면 없음)", "Background (Alarm Service, Receivers, No UI)");

    val id: String get() = name.lowercase()
    val enabledPrefKey: String get() = "log_activity_enabled_$id"
    val scopeMaskPrefKey: String get() = "log_activity_scope_mask_$id"
    val shortTag: String get() = className?.substringAfterLast('.') ?: "Background"

    fun localizedTitle(isKorean: Boolean): String = if (isKorean) titleKo else titleEn

    companion object {
        private val byClassName: Map<String, ActivityLogTarget> by lazy {
            entries.filter { it.className != null }.associateBy { it.className!! }
        }

        val grouped: Map<ActivityLogFeatureGroup, List<ActivityLogTarget>> by lazy {
            ActivityLogFeatureGroup.entries.associateWith { g -> entries.filter { it.group == g } }
        }

        /** Activity 클래스 전체 이름으로 대상을 찾습니다. 등록되지 않은 Activity는 [BACKGROUND]가 아닌 null을 반환합니다. */
        fun fromClassName(className: String?): ActivityLogTarget? =
            className?.let { byClassName[it] }
    }
}

/**
 * 하나의 액티비티 안에서 세분화하여 켜고 끌 수 있는 측정 항목.
 * 각 [LogCategory]는 정확히 하나의 [ActivityLogScope]로 매핑됩니다.
 */
enum class ActivityLogScope(val titleKo: String, val titleEn: String) {
    LIFECYCLE("생명주기·시작", "Lifecycle & Startup"),
    TOUCH("화면 눌림·조작", "Touch & Interaction"),
    RESOURCE("리소스·메모리·프레임", "Resources & Frames"),
    AUDIO("오디오 기기·스피커·재생", "Audio Devices & Playback"),
    FILE_IO("파일 읽기/쓰기·DB", "File I/O & DB"),
    BACKUP("백업·불러오기", "Backup & Restore"),
    OTHER("렌더링·알림·기타", "Rendering, Notifications & Other");

    val bit: Int get() = 1 shl ordinal

    fun localizedTitle(isKorean: Boolean): String = if (isKorean) titleKo else titleEn

    companion object {
        val ALL_MASK: Int = entries.fold(0) { acc, s -> acc or s.bit }

        fun fromCategory(category: LogCategory): ActivityLogScope = when (category) {
            LogCategory.APP_LIFECYCLE,
            LogCategory.ACT_STARTUP,
            LogCategory.ACT_LIFECYCLE,
            LogCategory.DEVICE_PROFILE,
            LogCategory.DEVICE_MODE -> LIFECYCLE

            LogCategory.ACT_TOUCH,
            LogCategory.UI_INTERACTION,
            LogCategory.SCROLL,
            LogCategory.DRAG_REORDER,
            LogCategory.MULTI_SELECT,
            LogCategory.ALARM_EDIT -> TOUCH

            LogCategory.ACT_RESOURCE,
            LogCategory.RAM_USAGE,
            LogCategory.DATA_SIZE,
            LogCategory.THREAD_LAUNCH,
            LogCategory.HEAVY_COMPUTATION,
            LogCategory.RECOMPOSITION -> RESOURCE

            LogCategory.ACT_AUDIO_ROUTE,
            LogCategory.DEVICE,
            LogCategory.PLAYBACK,
            LogCategory.TEST_SOUND,
            LogCategory.REALTIME,
            LogCategory.APPROACH,
            LogCategory.SNOOZE,
            LogCategory.STOP_FINISH -> AUDIO

            LogCategory.FILE_IO,
            LogCategory.STORAGE_CLEANUP,
            LogCategory.IMAGE_LOAD,
            LogCategory.SOUND_TAB_LOAD -> FILE_IO

            LogCategory.BACKUP_RESTORE,
            LogCategory.STORAGE_RESTORE -> BACKUP

            else -> OTHER
        }
    }
}
