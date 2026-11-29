package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.utils.isKoreanLocale

/**
 * 설정 화면 목록-세부정보(List-Detail) 레이아웃의 대분류(Master Category) 정의.
 */
enum class SettingsCategoryId(
    val title: String,
    val titleEn: String,
    val shortDescription: String,
    val shortDescriptionEn: String,
    val icon: ImageVector
) {
    DISPLAY(
        title = "테마",
        titleEn = "Appearance",
        shortDescription = "화면 모드, 동적 색상 및 앰비언트 배경",
        shortDescriptionEn = "Theme mode, dynamic color, and ambient background",
        icon = Icons.Default.Palette
    ),
    AUDIO(
        title = "재생 설정",
        titleEn = "Playback",
        shortDescription = "오디오 스트림 모드 및 기본 미디어 음량",
        shortDescriptionEn = "Audio stream mode and default media volume",
        icon = Icons.AutoMirrored.Filled.VolumeUp
    ),
    VIBRATION(
        title = "진동",
        titleEn = "Vibration",
        shortDescription = "알람 동시 진동 및 내비게이션·터치 햅틱 세부 선택",
        shortDescriptionEn = "Schedule vibration and navigation/touch haptics",
        icon = Icons.Default.Vibration
    ),
    CONVENIENCE(
        title = "편의 기능",
        titleEn = "Convenience",
        shortDescription = "통합·제스처 검색 및 최근 알람 설정 기억",
        shortDescriptionEn = "Global/gesture search and recent schedule memory",
        icon = Icons.Default.SettingsSuggest
    ),
    PERMISSIONS(
        title = "권한",
        titleEn = "Permissions",
        shortDescription = "정확한 알람 권한 및 Android 16/17 Live Update",
        shortDescriptionEn = "Exact alarm permission and Android 16/17 Live Update",
        icon = Icons.Default.Security
    ),
    BACKUP(
        title = "데이터 관리",
        titleEn = "Data & Sounds",
        shortDescription = "사운드 목록 관리 및 데이터 백업·복구",
        shortDescriptionEn = "Sound library and backup/restore",
        icon = Icons.Default.Download
    ),
    APP_INFO(
        title = "앱 정보",
        titleEn = "App Info",
        shortDescription = "버전 정보, 엔진 사양 및 개발자 연락처",
        shortDescriptionEn = "Version, engine specs, and developer contact",
        icon = Icons.Default.Info
    ),
    DEVELOPER(
        title = "개발자 옵션",
        titleEn = "Developer Options",
        shortDescription = "실시간 진단, 로깅 제어 및 테스트 그룹 도구",
        shortDescriptionEn = "Diagnostics, logging, and test group tools",
        icon = Icons.Default.Analytics
    );

    @Composable
    fun localizedTitle(): String = if (isKoreanLocale()) title else titleEn

    @Composable
    fun localizedShortDescription(): String = if (isKoreanLocale()) shortDescription else shortDescriptionEn

    companion object {
        fun fromIdOrDefault(id: String?, developerModeEnabled: Boolean): SettingsCategoryId {
            if (id == "AMBIENT") return DISPLAY
            val matched = entries.firstOrNull { it.name == id } ?: DISPLAY
            return if (matched == DEVELOPER && !developerModeEnabled) DISPLAY else matched
        }

        fun fromNullableId(id: String?, developerModeEnabled: Boolean): SettingsCategoryId? {
            if (id.isNullOrBlank()) return null
            if (id == "AMBIENT") return DISPLAY
            val matched = entries.firstOrNull { it.name == id } ?: return null
            return if (matched == DEVELOPER && !developerModeEnabled) null else matched
        }

        fun visibleCategories(developerModeEnabled: Boolean): List<SettingsCategoryId> {
            return if (developerModeEnabled) {
                entries
            } else {
                entries.filter { it != DEVELOPER }
            }
        }

        /** SearchOverlay.kt의 scrollIndex 값을 대분류 식별자로 매핑합니다. */
        fun fromSearchScrollIndex(scrollIndex: Int, developerModeEnabled: Boolean): SettingsCategoryId {
            return when (scrollIndex) {
                1, 2 -> DISPLAY
                3 -> CONVENIENCE
                4 -> AUDIO
                5 -> CONVENIENCE
                6 -> PERMISSIONS
                7 -> BACKUP
                8 -> VIBRATION
                9 -> APP_INFO
                10 -> if (developerModeEnabled) DEVELOPER else DISPLAY
                else -> DISPLAY
            }
        }
    }
}
