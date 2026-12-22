package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.utils.tr

/**
 * 전체 서비스(All Services) 최상위 3대 범주:
 * - 시험 운영 (EXAM_OPERATION): 시험 진행 및 타종 시스템 관리
 * - 학습 관리 (LEARNING_MANAGEMENT): 학습 계획, 학습 기록, 진도, 과목 관리
 * - 일정 관리 (SCHEDULE_MANAGEMENT): 시험·수업·학원·개인 일정, D-Day 및 일정 알림 관리
 * 공통 설정 화면은 전체 서비스 우측 상단 바로가기를 통해 종속 진입합니다.
 */
enum class ServiceCategoryId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector
) {
    EXAM_OPERATION(
        title = "시험 운영",
        enTitle = "Exam Operation",
        shortDescription = "타종 · 시험장 · 시간표",
        enShortDescription = "Bell · Exam Hall · Timetable",
        icon = Icons.Default.Alarm
    ),
    LEARNING_MANAGEMENT(
        title = "학습 관리",
        enTitle = "Learning Management",
        shortDescription = "계획 · 기록 · 진도 · 과목",
        enShortDescription = "Plan · Record · Progress · Subject",
        icon = Icons.Default.School
    ),
    SCHEDULE_MANAGEMENT(
        title = "일정 관리",
        enTitle = "Schedule Management",
        shortDescription = "시험 · 수업 · 개인 · D-Day",
        enShortDescription = "Exam · Class · Personal · D-Day",
        icon = Icons.Default.CalendarMonth
    );

    @Composable
    fun localizedTitle(): String = tr(title, enTitle)

    @Composable
    fun localizedShortDescription(): String = tr(shortDescription, enShortDescription)

    companion object {
        val defaultExpandedIds: Set<String> = entries.map { it.name }.toSet()

        fun defaultExpandedEncoded(): String = encodeExpandedSet(defaultExpandedIds)

        fun encodeExpandedSet(expanded: Set<String>): String =
            entries.map { it.name }.filter { it in expanded }.joinToString(",")

        fun decodeExpandedSet(encoded: String?): Set<String> {
            if (encoded == null) return defaultExpandedIds
            if (encoded.isBlank()) return emptySet()
            val validNames = entries.map { it.name }.toSet()
            return encoded.split(",")
                .map { token ->
                    when (val trimmed = token.trim()) {
                        "BELL_MANAGEMENT" -> EXAM_OPERATION.name
                        else -> trimmed
                    }
                }
                .filter { it in validNames }
                .toSet()
        }

        fun normalizeExpandedEncoded(raw: String?): String {
            if (raw == null) return defaultExpandedEncoded()
            if (raw.trim() == "BELL_MANAGEMENT,LEARNING_MANAGEMENT") {
                return defaultExpandedEncoded()
            }
            return encodeExpandedSet(decodeExpandedSet(raw))
        }

        fun toggleExpandedEncoded(currentEncoded: String?, categoryName: String): String {
            val current = decodeExpandedSet(currentEncoded).toMutableSet()
            if (entries.any { it.name == categoryName }) {
                if (!current.add(categoryName)) {
                    current.remove(categoryName)
                }
            }
            return encodeExpandedSet(current)
        }
    }
}

/**
 * 전체 서비스 > 시험 운영 하위 기능 식별자.
 */
enum class ExamOperationItemId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector
) {
    BELL_MANAGEMENT(
        title = "타종 관리",
        enTitle = "Bell Management",
        shortDescription = "시간 · 간격 · 구성",
        enShortDescription = "Time · Interval · Setup",
        icon = Icons.Default.Tune
    ),
    EXAM_HALL_MODE(
        title = "시험장 모드",
        enTitle = "Exam Hall Mode",
        shortDescription = "타종 · 시험 진행",
        enShortDescription = "Bell · Exam Run",
        icon = Icons.Default.Groups
    ),
    BELL_SOUND_MANAGEMENT(
        title = "타종 음원 관리",
        enTitle = "Bell Sound Management",
        shortDescription = "음원 · 듣기 · 출력",
        enShortDescription = "Audio · Listening · Output",
        icon = Icons.Default.Headphones
    ),
    EXAM_TIMETABLE(
        title = "시험 진행 시간표",
        enTitle = "Exam Timetable",
        shortDescription = "시간표 · 타종 기준",
        enShortDescription = "Timetable · Bell Rule",
        icon = Icons.Default.Schedule
    );

    @Composable
    fun localizedTitle(): String = tr(title, enTitle)

    @Composable
    fun localizedShortDescription(): String = tr(shortDescription, enShortDescription)
}

/**
 * 전체 서비스 > 학습 관리 하위 기능 식별자.
 */
enum class LearningManagementItemId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector
) {
    STUDY_PLAN(
        title = "학습 계획",
        enTitle = "Study Plan",
        shortDescription = "일일 · 주간 · 연간",
        enShortDescription = "Daily · Weekly · Annual",
        icon = Icons.Default.EditCalendar
    ),
    STUDY_RECORD(
        title = "학습 기록",
        enTitle = "Study Records",
        shortDescription = "내역 · 결과",
        enShortDescription = "History · Results",
        icon = Icons.Default.EditNote
    ),
    PROGRESS_MANAGEMENT(
        title = "진도 관리",
        enTitle = "Progress Management",
        shortDescription = "현황 · 진도",
        enShortDescription = "Status · Progress",
        icon = Icons.AutoMirrored.Filled.TrendingUp
    ),
    SUBJECT_MANAGEMENT(
        title = "과목 관리",
        enTitle = "Subject Management",
        shortDescription = "과목 · 학습 항목",
        enShortDescription = "Subjects · Study Items",
        icon = Icons.AutoMirrored.Filled.MenuBook
    );

    @Composable
    fun localizedTitle(): String = tr(title, enTitle)

    @Composable
    fun localizedShortDescription(): String = tr(shortDescription, enShortDescription)
}

/**
 * 전체 서비스 > 일정 관리 하위 기능 식별자.
 */
enum class ScheduleManagementItemId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector
) {
    EXAM_MOCK_SCHEDULE(
        title = "시험 및 모의고사 일정",
        enTitle = "Exam & Mock Test Schedule",
        shortDescription = "수능 · 모의고사 · 시험",
        enShortDescription = "CSAT · Mock · Exam",
        icon = Icons.Default.Event
    ),
    CLASS_ACADEMY_SCHEDULE(
        title = "수업 및 학원 일정",
        enTitle = "Class & Academy Schedule",
        shortDescription = "수업 · 학원 · 특강",
        enShortDescription = "Class · Academy · Lecture",
        icon = Icons.Default.School
    ),
    PERSONAL_SCHEDULE(
        title = "개인 일정",
        enTitle = "Personal Schedule",
        shortDescription = "직접 등록",
        enShortDescription = "Custom Entry",
        icon = Icons.Default.CalendarToday
    ),
    D_DAY(
        title = "D-Day",
        enTitle = "D-Day",
        shortDescription = "남은 날짜",
        enShortDescription = "Days Left",
        icon = Icons.Default.HourglassTop
    ),
    SCHEDULE_ALERTS(
        title = "일정 알림",
        enTitle = "Schedule Alerts",
        shortDescription = "알림 · 사전 알림",
        enShortDescription = "Alert · Reminder",
        icon = Icons.Default.NotificationsActive
    );

    @Composable
    fun localizedTitle(): String = tr(title, enTitle)

    @Composable
    fun localizedShortDescription(): String = tr(shortDescription, enShortDescription)
}

/**
 * 전체 서비스 화면 내 현재 탐색 대상.
 */
sealed interface AllServicesDestination {
    data object Hub : AllServicesDestination
    data class ExamOperation(val item: ExamOperationItemId) : AllServicesDestination
    data class Learning(val item: LearningManagementItemId) : AllServicesDestination
    data class Schedule(val item: ScheduleManagementItemId) : AllServicesDestination
    data object Settings : AllServicesDestination

    fun serialize(): String? = when (this) {
        Hub -> null
        is ExamOperation -> "$PREFIX_EXAM${item.name}"
        is Learning -> "$PREFIX_LEARNING${item.name}"
        is Schedule -> "$PREFIX_SCHEDULE${item.name}"
        Settings -> DEST_SETTINGS
    }

    companion object {
        private const val PREFIX_EXAM = "EXAM:"
        private const val PREFIX_LEGACY_BELL = "BELL:"
        private const val PREFIX_LEARNING = "LEARNING:"
        private const val PREFIX_SCHEDULE = "SCHEDULE:"
        private const val DEST_SETTINGS = "SETTINGS"

        fun deserialize(raw: String?): AllServicesDestination {
            if (raw.isNullOrBlank()) return Hub
            return when {
                raw == DEST_SETTINGS -> Settings
                raw.startsWith(PREFIX_EXAM) -> {
                    val name = raw.removePrefix(PREFIX_EXAM)
                    val matched = ExamOperationItemId.entries.firstOrNull { it.name == name }
                    if (matched != null) ExamOperation(matched) else Hub
                }
                raw.startsWith(PREFIX_LEGACY_BELL) -> {
                    val name = raw.removePrefix(PREFIX_LEGACY_BELL)
                    when (name) {
                        "ENGLISH_LISTENING" -> ExamOperation(ExamOperationItemId.BELL_SOUND_MANAGEMENT)
                        "BELL_SETTINGS",
                        "BELL_CONFIGURATION",
                        "SAVED_BELL_CONFIGURATIONS" -> ExamOperation(ExamOperationItemId.BELL_MANAGEMENT)
                        else -> Hub
                    }
                }
                raw.startsWith(PREFIX_LEARNING) -> {
                    val name = raw.removePrefix(PREFIX_LEARNING)
                    val matched = LearningManagementItemId.entries.firstOrNull { it.name == name }
                    if (matched != null) Learning(matched) else Hub
                }
                raw.startsWith(PREFIX_SCHEDULE) -> {
                    val name = raw.removePrefix(PREFIX_SCHEDULE)
                    val matched = ScheduleManagementItemId.entries.firstOrNull { it.name == name }
                    if (matched != null) Schedule(matched) else Hub
                }
                else -> Hub
            }
        }
    }
}
