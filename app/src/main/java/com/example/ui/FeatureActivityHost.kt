package com.example.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.AMBIENT_VULKAN_SHADER_SOURCE
import com.example.ui.components.CLOTH_LIFT_VULKAN_SHADER_SOURCE
import com.example.ui.components.prewarmAmbientVulkanShaderAsync
import com.example.ui.components.prewarmClothLiftShaderAsync
import com.example.ui.graphics.LocalVulkanCapabilities
import com.example.ui.graphics.LocalVulkanFramePacing
import com.example.ui.graphics.VulkanFramePacingController
import com.example.ui.graphics.VulkanRenderEngine
import com.example.ui.screens.timer.prewarmCsatMembraneShaderAsync
import com.example.ui.theme.MyApplicationTheme

/**
 * 독립 실행되는 기능별 Activity를 위한 공통 호스트:
 * - MainActivity와 동일한 테마(app_settings), Vulkan GPU/ADPF 프레임 페이싱, Edge-to-Edge를 자동 구성합니다.
 */
@Composable
fun FeatureActivityHost(
    activity: ComponentActivity,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val appPrefs = remember {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    }
    var themeMode by remember { mutableIntStateOf(appPrefs.getInt("themeMode", 0)) }
    var dynamicColorEnabled by remember { mutableStateOf(appPrefs.getBoolean("dynamicColorEnabled", true)) }

    val initialCaps = remember { VulkanRenderEngine.peekCapabilities() }
    var vulkanCapabilities by remember { mutableStateOf(initialCaps) }
    var targetRefreshRateHz by remember { mutableFloatStateOf(60f) }
    val framePacingController = remember(activity) { VulkanFramePacingController(activity) }

    LaunchedEffect(activity) {
        runCatching {
            activity.enableEdgeToEdge()
            targetRefreshRateHz = VulkanRenderEngine.configureVulkanAcceleratedWindow(activity)
            framePacingController.start(targetRefreshRateHz)
        }
        androidx.compose.runtime.withFrameNanos { }
        runCatching {
            VulkanRenderEngine.warmUpVulkanShaders(
                activity,
                AMBIENT_VULKAN_SHADER_SOURCE,
                CLOTH_LIFT_VULKAN_SHADER_SOURCE
            ) { resolvedCaps ->
                activity.runOnUiThread { vulkanCapabilities = resolvedCaps }
            }
            prewarmClothLiftShaderAsync()
            prewarmAmbientVulkanShaderAsync()
            prewarmCsatMembraneShaderAsync()
        }
    }

    DisposableEffect(lifecycleOwner, framePacingController, appPrefs) {
        val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "themeMode" -> themeMode = appPrefs.getInt("themeMode", 0)
                "dynamicColorEnabled" -> dynamicColorEnabled = appPrefs.getBoolean("dynamicColorEnabled", true)
            }
        }
        appPrefs.registerOnSharedPreferenceChangeListener(prefListener)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    runCatching { framePacingController.start(targetRefreshRateHz) }
                }
                Lifecycle.Event.ON_STOP -> {
                    runCatching { framePacingController.stop() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            appPrefs.unregisterOnSharedPreferenceChangeListener(prefListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { framePacingController.stop() }
        }
    }

    CompositionLocalProvider(
        LocalVulkanCapabilities provides vulkanCapabilities,
        LocalVulkanFramePacing provides framePacingController
    ) {
        MyApplicationTheme(
            themeMode = themeMode,
            dynamicColor = dynamicColorEnabled
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                content()
            }
        }
    }
}
