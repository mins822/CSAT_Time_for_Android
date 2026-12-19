package com.example.ui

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppContainer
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

enum class ShaderKind {
    AMBIENT,
    CLOTH_LIFT,
    CSAT_MEMBRANE
}

/**
 * 독립 실행되는 기능별 Activity를 위한 공통 호스트 (설계서 §5 진입점별 비용 분리):
 * - [requires]에 명시된 [AppContainer.Need] 단위만 첫 프레임 이후 선택 초기화합니다.
 * - [shaders]에 명시된 셰이더 종류만 프리워밍하여 일정·학습 화면에서 타종 셰이더 비용을 제거합니다.
 */
@Composable
fun FeatureActivityHost(
    activity: ComponentActivity,
    requires: Set<AppContainer.Need> = emptySet(),
    shaders: Set<ShaderKind> = setOf(ShaderKind.AMBIENT, ShaderKind.CLOTH_LIFT),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val container = remember(context) { AppContainer.get(context) }
    val settingsRepo = remember(container) { container.appSettingsRepository }
    val themeMode by settingsRepo.themeMode.collectAsStateWithLifecycle()
    val dynamicColorEnabled by settingsRepo.dynamicColorEnabled.collectAsStateWithLifecycle()

    val initialCaps = remember { VulkanRenderEngine.peekCapabilities() }
    var vulkanCapabilities by remember { mutableStateOf(initialCaps) }
    var targetRefreshRateHz by remember { mutableFloatStateOf(60f) }
    val framePacingController = remember(activity) { VulkanFramePacingController(activity) }

    LaunchedEffect(activity, requires, shaders) {
        runCatching {
            activity.enableEdgeToEdge()
            targetRefreshRateHz = VulkanRenderEngine.configureVulkanAcceleratedWindow(activity)
            framePacingController.start(targetRefreshRateHz)
        }
        androidx.compose.runtime.withFrameNanos { }

        if (requires.isNotEmpty()) {
            container.ensureAsync(*requires.toTypedArray())
        }

        if (shaders.isNotEmpty()) {
            runCatching {
                val vulkanSources = buildList {
                    if (ShaderKind.AMBIENT in shaders) add(AMBIENT_VULKAN_SHADER_SOURCE)
                    if (ShaderKind.CLOTH_LIFT in shaders) add(CLOTH_LIFT_VULKAN_SHADER_SOURCE)
                }
                if (vulkanSources.isNotEmpty()) {
                    VulkanRenderEngine.warmUpVulkanShaders(
                        activity,
                        *vulkanSources.toTypedArray()
                    ) { resolvedCaps ->
                        activity.runOnUiThread { vulkanCapabilities = resolvedCaps }
                    }
                }
                if (ShaderKind.CLOTH_LIFT in shaders) prewarmClothLiftShaderAsync()
                if (ShaderKind.AMBIENT in shaders) prewarmAmbientVulkanShaderAsync()
                if (ShaderKind.CSAT_MEMBRANE in shaders) prewarmCsatMembraneShaderAsync()
            }
        }
    }

    DisposableEffect(lifecycleOwner, framePacingController) {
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
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { framePacingController.stop() }
        }
    }

    val glassBackdropHost = com.example.ui.components.rememberGlassBackdropHost()
    CompositionLocalProvider(
        LocalVulkanCapabilities provides vulkanCapabilities,
        LocalVulkanFramePacing provides framePacingController,
        com.example.ui.components.LocalGlassBackdrop provides glassBackdropHost
    ) {
        MyApplicationTheme(
            themeMode = themeMode,
            dynamicColor = dynamicColorEnabled
        ) {
            com.example.ui.utils.ProvideUnifiedViscoelasticEngine {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    content()
                }
            }
        }
    }
}
