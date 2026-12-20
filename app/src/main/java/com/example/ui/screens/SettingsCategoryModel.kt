package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.utils.tr

/**
 * 설정 7대 카테고리 및 상위-세부정보(Master-Detail) 매핑 모델.
 * 기존 타종 및 재생(BELL_PLAYBACK)은 전체 서비스 > 타종 관리 영역으로 분리되었습니다.
 * 태블릿/폴더블 대화면에서는 좌측 1차 목록, 우측 2차 세부정보 패널로 분할되며,
 * 스마트폰에서는 단일 영역 목록 → 세부정보 화면 전환으로 동작합니다.
 */
enum class SettingsCategoryId(
    val title: String,
    val enTitle: String,
    val shortDescription: String,
    val enShortDescription: String,
    val icon: ImageVector,
    val developerOnly: Boolean = false
) {
    DISPLAY(
        title = "화면 · 테마",
        enTitle = "Display & Theme",
        shortDescription = "앱 테마, 타종 테마, 블러 효과, 앰비언트 배경",
        enShortDescription = "App theme, bell theme, blur effects, ambient backdrop",
        icon = Icons.Default.Palette
    ),
    VIBRATION(
        title = "진동",
        enTitle = "Vibration",
        shortDescription = "통합 진동, 알람 동시 진동, 터치 햅틱",
        enShortDescription = "Master vibration, schedule vibration, touch haptics",
        icon = Icons.Default.Vibration
    ),
    CONVENIENCE(
        title = "편의 기능",
        enTitle = "Convenience",
        shortDescription = "전체 검색, 제스처 검색, 최근 설정 기억, 진도 관리, 학습 알림",
        enShortDescription = "Global search, gesture search, recent settings, progress layout, study alerts",
        icon = Icons.Default.Tune
    ),
    STUDY_APPS(
        title = "학습 앱 연결 관리",
        enTitle = "Connected Study Apps",
        shortDescription = "학습 시작 시 바로 열 앱 등록 및 관리",
        enShortDescription = "Register and manage apps launched for study plans",
        icon = Icons.Default.Apps
    ),
    DATA_MANAGEMENT(
        title = "데이터 관리",
        enTitle = "Data Management",
        shortDescription = "사운드 목록, 앱 데이터 백업·복구, 저장공간",
        enShortDescription = "Sound library, app data backup & restore, storage",
        icon = Icons.Default.Backup
    ),
    PERMISSIONS(
        title = "권한",
        enTitle = "Permissions",
        shortDescription = "정확 알람, 알림, Android 16·17 Live Update",
        enShortDescription = "Exact alarm, notifications, Android 16/17 Live Updates",
        icon = Icons.Default.Security
    ),
    APP_INFO(
        title = "앱 정보",
        enTitle = "App Info",
        shortDescription = "수능 타종 정보, 앱 버전, 엔진 사양, 연락처",
        enShortDescription = "CSAT bell info, app version, engine specs, contact",
        icon = Icons.Default.Info
    ),
    DEVELOPER(
        title = "개발자 옵션",
        enTitle = "Developer Options",
        shortDescription = "개발자 모드, 진단 로깅, 편집기·테스트 도구",
        enShortDescription = "Developer mode, diagnostics, editor & test tools",
        icon = Icons.Default.DeveloperMode,
        developerOnly = true
    );

    @Composable
    fun localizedTitle(): String = tr(title, enTitle)

    @Composable
    fun localizedShortDescription(): String = tr(shortDescription, enShortDescription)

    companion object {
        const val SEARCH_INDEX_DISPLAY_APP_THEME = 1
        const val SEARCH_INDEX_DISPLAY_BELL_THEME = 11
        const val SEARCH_INDEX_DISPLAY_BLUR = 12

        const val SEARCH_INDEX_BELL_CONFIG = 20
        const val SEARCH_INDEX_BELL_PRESETS = 21
        const val SEARCH_INDEX_BELL_ENGLISH_AUDIO = 22
        const val SEARCH_INDEX_BELL_VOLUME = 23
        const val SEARCH_INDEX_BELL_GENERAL_AUDIO = 24
        const val SEARCH_INDEX_BELL_SCHEDULE = 25
        const val SEARCH_INDEX_BELL_KEEP_SCREEN_ON = 26
        const val SEARCH_INDEX_BELL_JSON = 27
        const val SEARCH_INDEX_EXAM_HALL = 28
        const val SEARCH_INDEX_EXAM_TIMETABLE = 29

        const val SEARCH_INDEX_VIBRATION = 30
        const val SEARCH_INDEX_CONVENIENCE_SEARCH = 40
        const val SEARCH_INDEX_CONVENIENCE_REMEMBER = 41
        const val SEARCH_INDEX_CONVENIENCE_PROGRESS_LAYOUT = 42
        const val SEARCH_INDEX_CONVENIENCE_GOAL_ALERT = 43
        const val SEARCH_INDEX_CONVENIENCE_MOCK_EXAM_LOG_RANGE = 44
        const val SEARCH_INDEX_DATA_MANAGEMENT = 50
        const val SEARCH_INDEX_PERMISSIONS = 60
        const val SEARCH_INDEX_APP_INFO_CSAT = 70
        const val SEARCH_INDEX_APP_INFO_VERSION = 71
        const val SEARCH_INDEX_DEVELOPER = 80
        const val SEARCH_INDEX_STUDY_APPS = 90

        fun fromIdOrDefault(id: String?, developerModeEnabled: Boolean): SettingsCategoryId {
            return fromNullableId(id, developerModeEnabled) ?: DISPLAY
        }

        fun fromNullableId(id: String?, developerModeEnabled: Boolean): SettingsCategoryId? {
            if (id.isNullOrBlank()) return null
            val normalizedId = when (id) {
                "AMBIENT" -> DISPLAY.name
                "BACKUP" -> DATA_MANAGEMENT.name
                else -> id
            }
            val matched = entries.firstOrNull { it.name == normalizedId } ?: return null
            return if (matched.developerOnly && !developerModeEnabled) null else matched
        }

        /** 기존 AUDIO / BELL_PLAYBACK 식별자를 시험 운영 > 타종 관리로 변환하는 호환 매핑 */
        fun legacyExamOperationItemForCategoryId(id: String?): ExamOperationItemId? {
            return when (id) {
                "AUDIO", "BELL_PLAYBACK" -> ExamOperationItemId.BELL_MANAGEMENT
                else -> null
            }
        }

        fun isExamOperationSearchIndex(scrollIndex: Int): Boolean {
            return scrollIndex == 4 || scrollIndex in 20..29
        }

        fun examOperationItemForSearchIndex(scrollIndex: Int): ExamOperationItemId? {
            return when (scrollIndex) {
                SEARCH_INDEX_BELL_CONFIG,
                SEARCH_INDEX_BELL_JSON,
                SEARCH_INDEX_BELL_PRESETS,
                SEARCH_INDEX_BELL_KEEP_SCREEN_ON -> ExamOperationItemId.BELL_MANAGEMENT
                SEARCH_INDEX_EXAM_HALL -> ExamOperationItemId.EXAM_HALL_MODE
                SEARCH_INDEX_BELL_ENGLISH_AUDIO,
                SEARCH_INDEX_BELL_VOLUME,
                SEARCH_INDEX_BELL_GENERAL_AUDIO,
                4 -> ExamOperationItemId.BELL_SOUND_MANAGEMENT
                SEARCH_INDEX_BELL_SCHEDULE,
                SEARCH_INDEX_EXAM_TIMETABLE -> ExamOperationItemId.EXAM_TIMETABLE
                else -> null
            }
        }

        fun visibleCategories(developerModeEnabled: Boolean): List<SettingsCategoryId> {
            return if (developerModeEnabled) {
                entries.toList()
            } else {
                entries.filterNot { it.developerOnly }
            }
        }

        fun fromSearchScrollIndex(scrollIndex: Int, developerModeEnabled: Boolean): SettingsCategoryId {
            return when (scrollIndex) {
                1, 2, 11, 12 -> DISPLAY
                8, in 30..39 -> VIBRATION
                3, 5, in 40..49 -> CONVENIENCE
                7, in 50..59 -> DATA_MANAGEMENT
                6, in 60..69 -> PERMISSIONS
                9, in 70..79 -> APP_INFO
                10, in 80..89 -> if (developerModeEnabled) DEVELOPER else APP_INFO
                in 90..99 -> STUDY_APPS
                else -> DISPLAY
            }
        }
    }
}
