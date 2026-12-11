package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.utils.tr

/**
 * 전체 서비스(All Services) 상위 영역 식별자 (타종 관리 / 학습 관리).
 * 설정 화면은 전체 서비스 우측 상단 바로가기를 통해 진입합니다.
 */
enum class ServiceCategoryId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector
) {
    BELL_MANAGEMENT(
        title = "타종 관리",
        enTitle = "Bell Management",
        shortDescription = "타종 설정, 타종 구성, 영어 듣기 평가 및 저장된 구성을 관리합니다.",
        enShortDescription = "Manage bell settings, sequences, listening audio, and presets.",
        icon = Icons.Default.Alarm
    ),
    LEARNING_MANAGEMENT(
        title = "학습 관리",
        enTitle = "Learning Management",
        shortDescription = "일정, 강좌 관리, 교재, 학습 정리 및 예약 관리 영역입니다.",
        enShortDescription = "Study schedule, courses, textbooks, summaries, and schedules.",
        icon = Icons.Default.School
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
                .map { it.trim() }
                .filter { it in validNames }
                .toSet()
        }

        fun normalizeExpandedEncoded(raw: String?): String =
            if (raw == null) defaultExpandedEncoded() else encodeExpandedSet(decodeExpandedSet(raw))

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
 * 전체 서비스 > 타종 관리 하위 기능 식별자.
 */
enum class BellManagementItemId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector
) {
    BELL_SETTINGS(
        title = "타종 설정",
        enTitle = "Bell Settings",
        shortDescription = "오디오 출력 스트림, 기본 음량, 미리듣기, 시작 예약, 화면 유지",
        enShortDescription = "Audio stream, volume, preview, scheduled start, and keep screen on",
        icon = Icons.Default.Tune
    ),
    BELL_CONFIGURATION(
        title = "타종 구성",
        enTitle = "Bell Configuration",
        shortDescription = "타종 구성 빌더, 구성 편집, JSON 가져오기·내보내기",
        enShortDescription = "Bell sequence builder, step editing, and JSON import/export",
        icon = Icons.Default.Alarm
    ),
    ENGLISH_LISTENING(
        title = "영어 듣기 평가 관리",
        enTitle = "English Listening Management",
        shortDescription = "영어 듣기 음원 선택·추가·삭제 및 듣기 음량 설정",
        enShortDescription = "Select or clear listening audio and adjust listening volume",
        icon = Icons.Default.Headphones
    ),
    SAVED_BELL_CONFIGURATIONS(
        title = "저장된 타종 구성",
        enTitle = "Saved Bell Presets",
        shortDescription = "저장된 구성 목록, 불러오기, 이름 변경, 복제, 삭제, 폴더 관리",
        enShortDescription = "Apply, rename, duplicate, delete, and organize saved presets",
        icon = Icons.Default.Bookmarks
    );

    @Composable
    fun localizedTitle(): String = tr(title, enTitle)

    @Composable
    fun localizedShortDescription(): String = tr(shortDescription, enShortDescription)
}

/**
 * 전체 서비스 > 학습 관리 하위 구조 식별자.
 */
enum class LearningManagementItemId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector,
    val isExternalScreen: Boolean = false
) {
    SCHEDULE(
        title = "일정",
        enTitle = "Schedule",
        shortDescription = "일정 관리",
        enShortDescription = "Study schedule management",
        icon = Icons.Default.CalendarMonth
    ),
    COURSE_MANAGEMENT(
        title = "강좌 관리",
        enTitle = "Course Management",
        shortDescription = "수강 강좌 관리",
        enShortDescription = "Course and lecture management",
        icon = Icons.Default.OndemandVideo
    ),
    TEXTBOOK(
        title = "교재",
        enTitle = "Textbooks",
        shortDescription = "교재 관리",
        enShortDescription = "Textbook management",
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    STUDY_SUMMARY(
        title = "학습 정리",
        enTitle = "Study Summary",
        shortDescription = "학습 내용 정리",
        enShortDescription = "Study notes and summaries",
        icon = Icons.Default.EditNote
    ),
    RESERVATION(
        title = "예약",
        enTitle = "Schedules",
        shortDescription = "시간별 사운드·타종 예약 관리 화면으로 이동합니다.",
        enShortDescription = "Open the sound schedule and group manager screen.",
        icon = Icons.AutoMirrored.Filled.EventNote,
        isExternalScreen = true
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
    data class Bell(val item: BellManagementItemId) : AllServicesDestination
    data class Learning(val item: LearningManagementItemId) : AllServicesDestination
    data object Settings : AllServicesDestination

    fun serialize(): String? = when (this) {
        Hub -> null
        is Bell -> "$PREFIX_BELL${item.name}"
        is Learning -> "$PREFIX_LEARNING${item.name}"
        Settings -> DEST_SETTINGS
    }

    companion object {
        private const val PREFIX_BELL = "BELL:"
        private const val PREFIX_LEARNING = "LEARNING:"
        private const val DEST_SETTINGS = "SETTINGS"

        fun deserialize(raw: String?): AllServicesDestination {
            if (raw.isNullOrBlank()) return Hub
            return when {
                raw == DEST_SETTINGS -> Settings
                raw.startsWith(PREFIX_BELL) -> {
                    val name = raw.removePrefix(PREFIX_BELL)
                    val matched = BellManagementItemId.entries.firstOrNull { it.name == name }
                    if (matched != null) Bell(matched) else Hub
                }
                raw.startsWith(PREFIX_LEARNING) -> {
                    val name = raw.removePrefix(PREFIX_LEARNING)
                    val matched = LearningManagementItemId.entries.firstOrNull { it.name == name }
                        ?.takeUnless { it.isExternalScreen }
                    if (matched != null) Learning(matched) else Hub
                }
                else -> Hub
            }
        }
    }
}
