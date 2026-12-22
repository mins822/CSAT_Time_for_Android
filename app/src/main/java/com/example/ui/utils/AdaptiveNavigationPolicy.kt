package com.example.ui.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/**
 * 폼팩터별 적응형 내비게이션 배치 정책 결과.
 *
 * - 스마트폰 / 접힌 폴더블 (`< 600dp`): 하단 바 + 일반 본문 레이아웃
 * - 펼친 폴더블 (`>= 600dp`, 힌지 하드웨어 또는 Jetpack WindowManager `FoldingFeature` 감지):
 *   **하단 바** (가운데 정렬, 최대 폭 제한) + **넓은 본문 레이아웃** (`isWideContentLayout = true`)
 * - 태블릿 (`>= 600dp`, 비폴더블): **사이드바 레일** + 넓은 본문 레이아웃
 * - 태블릿 분할 화면 (`< 600dp`): 하단 바 + 일반 본문 레이아웃
 */
data class AdaptiveNavigationState(
    val isWideContentLayout: Boolean,
    val useSidebarNavigation: Boolean,
    val isFoldableDevice: Boolean
) {
    val useBottomNavigation: Boolean get() = !useSidebarNavigation
}

internal const val ADAPTIVE_WIDE_BREAKPOINT_DP = 600

/**
 * 현재 창 폭([windowWidthDp])과 폴더블 판정 신호([hasFoldableHardware], [hasActiveFoldingFeature])를 바탕으로
 * 본문 레이아웃 폭과 내비게이션 위치(하단 바 vs 사이드바)를 순수 함수로 계산합니다.
 * - 특정 기종명 문자열이나 화면 비율 하드코딩에 의존하지 않습니다.
 */
fun resolveAdaptiveNavigationState(
    windowWidthDp: Int,
    hasFoldableHardware: Boolean,
    hasActiveFoldingFeature: Boolean
): AdaptiveNavigationState {
    val isWide = windowWidthDp >= ADAPTIVE_WIDE_BREAKPOINT_DP
    val isFoldable = hasFoldableHardware || hasActiveFoldingFeature
    val useSidebar = isWide && !isFoldable
    return AdaptiveNavigationState(
        isWideContentLayout = isWide,
        useSidebarNavigation = useSidebar,
        isFoldableDevice = isFoldable
    )
}

/**
 * Android 표준 힌지 기능/센서 API를 이용해 폴더블 기기 여부를 판정합니다.
 * - API 30+: `PackageManager.FEATURE_SENSOR_HINGE_ANGLE` 및 `Sensor.TYPE_HINGE_ANGLE`
 */
fun detectFoldableHardware(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    val hasHingeFeature = runCatching {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
    }.getOrDefault(false)
    if (hasHingeFeature) return true
    return runCatching {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sensorManager?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) != null
    }.getOrDefault(false)
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

/**
 * Jetpack WindowManager `WindowInfoTracker`의 `FoldingFeature`와 시스템 힌지 센서 정보를 결합해
 * 현재 화면 크기에 맞는 [AdaptiveNavigationState]를 실시간 관찰합니다.
 */
@Composable
fun rememberAdaptiveNavigationState(windowWidthDp: Int): AdaptiveNavigationState {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val hasFoldableHardware = remember(context) { detectFoldableHardware(context) }
    var hasActiveFoldingFeature by remember(activity) { mutableStateOf(false) }

    LaunchedEffect(activity) {
        if (activity == null) return@LaunchedEffect
        runCatching {
            WindowInfoTracker.getOrCreate(activity)
                .windowLayoutInfo(activity)
                .collect { layoutInfo ->
                    hasActiveFoldingFeature = layoutInfo.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .isNotEmpty()
                }
        }
    }

    return remember(windowWidthDp, hasFoldableHardware, hasActiveFoldingFeature) {
        resolveAdaptiveNavigationState(
            windowWidthDp = windowWidthDp,
            hasFoldableHardware = hasFoldableHardware,
            hasActiveFoldingFeature = hasActiveFoldingFeature
        )
    }
}
