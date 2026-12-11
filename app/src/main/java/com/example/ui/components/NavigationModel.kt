package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.runtime.Composable
import com.example.utils.isKoreanLocale

/**
 * 네비게이션 아이템 데이터 모델
 */
data class NavItemData(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tabIndex: Int
)

/**
 * 통합 기본 3아이콘 네비게이션 항목 (타종, 스톱워치, 전체 서비스)
 * - 태블릿/폴더블 사이드바, 스마트폰 하단 네비게이션 바, 모달 드로어 공통 사용
 */
fun defaultPrimaryNavItems(isKorean: Boolean = com.example.utils.isSystemKoreanLocale()): List<NavItemData> = listOf(
    NavItemData(if (isKorean) "타종" else "Bell", Icons.Filled.Alarm, Icons.Outlined.Alarm, 1),
    NavItemData(if (isKorean) "스톱워치" else "Stopwatch", Icons.Filled.Timer, Icons.Outlined.Timer, 2),
    NavItemData(if (isKorean) "전체 서비스" else "All Services", Icons.Filled.GridView, Icons.Outlined.GridView, 5)
)

@Composable
fun rememberPrimaryNavItems(): List<NavItemData> {
    val isKo = isKoreanLocale()
    return androidx.compose.runtime.remember(isKo) { defaultPrimaryNavItems(isKo) }
}

fun defaultBottomNavItems(isKorean: Boolean = com.example.utils.isSystemKoreanLocale()): List<NavItemData> =
    defaultPrimaryNavItems(isKorean)

fun defaultDrawerNavItems(isKorean: Boolean = com.example.utils.isSystemKoreanLocale()): List<NavItemData> =
    defaultPrimaryNavItems(isKorean)
