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
        shortDescription = "시험 시간표에 따른 타종과 시험 진행 환경을 관리합니다.",
        enShortDescription = "Manage bells, exam hall mode, sound sources, and timetables.",
        icon = Icons.Default.Alarm
    ),
    LEARNING_MANAGEMENT(
        title = "학습 관리",
        enTitle = "Learning Management",
        shortDescription = "학습 계획, 학습 기록, 진도 및 과목 관리를 제공합니다.",
        enShortDescription = "Manage study plans, study records, progress, and subjects.",
        icon = Icons.Default.School
    ),
    SCHEDULE_MANAGEMENT(
        title = "일정 관리",
        enTitle = "Schedule Management",
        shortDescription = "시험, 수업, 학원, 개인 일정 및 D-Day 알림을 관리합니다.",
        enShortDescription = "Manage exam, class, personal schedules, D-Day, and alerts.",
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
        shortDescription = "타종 시간, 간격, 영역별 타종 및 저장된 구성 설정",
        enShortDescription = "Bell timing, intervals, sequence builder, and saved presets",
        icon = Icons.Default.Tune
    ),
    EXAM_HALL_MODE(
        title = "시험장 모드",
        enTitle = "Exam Hall Mode",
        shortDescription = "시험 환경에 맞춘 타종 및 진행 기능",
        enShortDescription = "Exam hall ambiance, seating, and synchronized playback",
        icon = Icons.Default.Groups
    ),
    BELL_SOUND_MANAGEMENT(
        title = "타종 음원 관리",
        enTitle = "Bell Sound Management",
        shortDescription = "타종 음원 선택, 영어 듣기 음원 및 출력 스트림 관리",
        enShortDescription = "Select bell/listening audio and manage output stream & volume",
        icon = Icons.Default.Headphones
    ),
    EXAM_TIMETABLE(
        title = "시험 진행 시간표",
        enTitle = "Exam Timetable",
        shortDescription = "시험 진행에 사용되는 시간표 및 타종 기준 관리",
        enShortDescription = "Manage exam timetable mode, scheduled start, and bell steps",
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
        shortDescription = "학습 목표 및 계획 관리",
        enShortDescription = "Manage study goals and weekly plans",
        icon = Icons.Default.EditCalendar
    ),
    STUDY_RECORD(
        title = "학습 기록",
        enTitle = "Study Records",
        shortDescription = "학습 내역 및 결과 기록",
        enShortDescription = "Log study history and outcomes",
        icon = Icons.Default.EditNote
    ),
    PROGRESS_MANAGEMENT(
        title = "진도 관리",
        enTitle = "Progress Management",
        shortDescription = "학습 진행 상황 및 진도 관리",
        enShortDescription = "Track study progress and milestones",
        icon = Icons.AutoMirrored.Filled.TrendingUp
    ),
    SUBJECT_MANAGEMENT(
        title = "과목 관리",
        enTitle = "Subject Management",
        shortDescription = "과목별 학습 항목 관리",
        enShortDescription = "Manage study items by subject",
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
        shortDescription = "수능, 모의고사, 기타 시험 일정",
        enShortDescription = "CSAT, mock exams, and other test dates",
        icon = Icons.Default.Event
    ),
    CLASS_ACADEMY_SCHEDULE(
        title = "수업 및 학원 일정",
        enTitle = "Class & Academy Schedule",
        shortDescription = "정규 수업, 학원 수업, 특강 및 기타 교육 일정",
        enShortDescription = "Regular classes, academy lessons, and lectures",
        icon = Icons.Default.School
    ),
    PERSONAL_SCHEDULE(
        title = "개인 일정",
        enTitle = "Personal Schedule",
        shortDescription = "사용자가 직접 등록하는 개인 일정",
        enShortDescription = "Personal tasks and custom schedules",
        icon = Icons.Default.CalendarToday
    ),
    D_DAY(
        title = "D-Day",
        enTitle = "D-Day",
        shortDescription = "주요 일정까지 남은 날짜 관리",
        enShortDescription = "Count down days remaining to key dates",
        icon = Icons.Default.HourglassTop
    ),
    SCHEDULE_ALERTS(
        title = "일정 알림",
        enTitle = "Schedule Alerts",
        shortDescription = "일정별 알림 및 사전 알림 관리",
        enShortDescription = "Manage schedule reminders and advance alerts",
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
