package com.example.ui.graphics

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.RuntimeShader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Display
import android.view.FrameMetrics
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.BuildConfig
import com.example.alarm.PlaybackLogger
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 디바이스의 실제 Vulkan GPU 하드웨어 역량 및 최적 렌더링 티어 정의.
 */
enum class VulkanRenderTier {
    /** Android 13+(API 33+) + Vulkan 1.1+ HWUI Skia-Vulkan SPIR-V 단일 패스 셰이더 & VkImage 레이어 캐싱 */
    VULKAN_SPIRV_ULTRA,
    /** Vulkan 하드웨어 가속 및 GPU 오프스크린 텍스처 레이어 캐싱 활성화 */
    VULKAN_HARDWARE,
    /** 레거시 OpenGL ES 호환 경로 */
    GLES_COMPAT
}

@Immutable
data class VulkanRenderCapabilities(
    val isVulkanSupported: Boolean,
    val hardwareLevel: Int,
    val majorVersion: Int,
    val minorVersion: Int,
    val patchVersion: Int,
    val computeLevel: Int,
    val deqpLevel: Int,
    val supportsSpirvRuntimeShader: Boolean,
    val tier: VulkanRenderTier
) {
    /** API 33+ Skia-Vulkan 백엔드에서 단일 패스 AGSL -> SPIR-V 셰이더 활성화 여부 */
    val useSinglePassSpirvShaders: Boolean
        get() = supportsSpirvRuntimeShader

    /** 정적 ClothLift 껍데기를 GPU 상주 VkImage(GraphicsLayer Offscreen)에 캐싱할지 여부 */
    val useGpuLayerCaching: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (isVulkanSupported || supportsSpirvRuntimeShader)

    /** GPU 등급별 적응형 셀프 쉐도우 레이마칭 스텝 수 */
    val clothShadowSteps: Int
        get() = when {
            tier == VulkanRenderTier.VULKAN_SPIRV_ULTRA && hardwareLevel >= 1 -> 8
            tier == VulkanRenderTier.VULKAN_SPIRV_ULTRA -> 7
            else -> 6
        }

    /** Ambient 단일 패스 셰이더 동시 잉크 리플 상한 */
    val maxAmbientInkDrops: Int
        get() = if (tier == VulkanRenderTier.VULKAN_SPIRV_ULTRA) 8 else 6

    val versionString: String
        get() = if (isVulkanSupported) "$majorVersion.$minorVersion.$patchVersion" else "N/A"
}

/** Compose 트리 전역에서 O(1)으로 Vulkan 역량 및 ADPF 페이싱 컨트롤러에 접근하기 위한 CompositionLocal */
val LocalVulkanCapabilities = staticCompositionLocalOf<VulkanRenderCapabilities> {
    VulkanRenderEngine.peekCapabilities()
}

val LocalVulkanFramePacing = staticCompositionLocalOf<VulkanFramePacingController?> { null }

/**
 * Android Vulkan 하드웨어 감지, SPIR-V 셰이더 비동기 사전 컴파일(Warm-up),
 * HWUI Vulkan 스왑체인·윈도우 가속 설정, 고주사율(60/90/120Hz+) 협상 및
 * ADPF(PerformanceHintManager) 프레임 페이싱을 통합 관리합니다.
 */
object VulkanRenderEngine {

    @Volatile
    private var cachedCapabilities: VulkanRenderCapabilities? = null

    @Volatile
    var currentTargetRefreshRateHz: Float = 60f
        private set

    private val shaderWarmupStarted = AtomicBoolean(false)
    private val warmupExecutor = Executors.newSingleThreadExecutor { r ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            r.run()
        }, "VulkanShaderWarmup").apply {
            priority = Thread.MIN_PRIORITY + 1
            isDaemon = true
        }
    }

    /**
     * 기기의 Vulkan 하드웨어 버전·레벨·컴퓨트·dEQP 지원 여부를 쿼리하고 캐싱합니다.
     */
    fun getCapabilities(context: Context): VulkanRenderCapabilities {
        cachedCapabilities?.let { return it }
        synchronized(this) {
            cachedCapabilities?.let { return it }
            val pm = context.applicationContext.packageManager
            val hasVulkanLevel = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
            val hasVulkanVersion = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
            val isSupported = hasVulkanLevel || hasVulkanVersion

            var level = -1
            var rawVersion = 0
            var compute = 0
            var deqp = 0

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching {
                    val features = pm.systemAvailableFeatures
                    for (fi in features) {
                        when (fi.name) {
                            PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL -> level = fi.version
                            PackageManager.FEATURE_VULKAN_HARDWARE_VERSION -> rawVersion = fi.version
                            PackageManager.FEATURE_VULKAN_HARDWARE_COMPUTE -> compute = fi.version
                            PackageManager.FEATURE_VULKAN_DEQP_LEVEL -> deqp = fi.version
                        }
                    }
                }
            }

            // Vulkan API 버전 비트 언패킹: VK_MAKE_VERSION(major, minor, patch)
            val major = if (rawVersion != 0) (rawVersion ushr 22) and 0x3FF else if (isSupported) 1 else 0
            val minor = if (rawVersion != 0) (rawVersion ushr 12) and 0x3FF else 0
            val patch = if (rawVersion != 0) rawVersion and 0xFFF else 0

            val supportsSpirvAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            val tier = when {
                supportsSpirvAgsl && isSupported -> VulkanRenderTier.VULKAN_SPIRV_ULTRA
                supportsSpirvAgsl -> VulkanRenderTier.VULKAN_SPIRV_ULTRA
                isSupported -> VulkanRenderTier.VULKAN_HARDWARE
                else -> VulkanRenderTier.GLES_COMPAT
            }

            val result = VulkanRenderCapabilities(
                isVulkanSupported = isSupported,
                hardwareLevel = level,
                majorVersion = major,
                minorVersion = minor,
                patchVersion = patch,
                computeLevel = compute,
                deqpLevel = deqp,
                supportsSpirvRuntimeShader = supportsSpirvAgsl,
                tier = tier
            )
            cachedCapabilities = result
            return result
        }
    }

    /**
     * 이미 감지된 역량을 즉시 반환하며, 미초기화 시 보수적 기본값을 반환합니다.
     */
    fun peekCapabilities(): VulkanRenderCapabilities {
        cachedCapabilities?.let { return it }
        val supportsAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        return VulkanRenderCapabilities(
            isVulkanSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
            hardwareLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) 1 else 0,
            majorVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 1 else 0,
            minorVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 1 else 0,
            patchVersion = 0,
            computeLevel = 0,
            deqpLevel = 0,
            supportsSpirvRuntimeShader = supportsAgsl,
            tier = if (supportsAgsl) VulkanRenderTier.VULKAN_SPIRV_ULTRA else VulkanRenderTier.GLES_COMPAT
        )
    }

    /**
     * 첫 프레임 표시 이후 저우선순위 백그라운드 스레드에서 Vulkan 역량 조회 및 AGSL(SPIR-V) 셰이더
     * 사전 컴파일을 실행하여 앱 시작 경로·첫 프레임과 경합하지 않도록 분리합니다.
     */
    fun warmUpVulkanShaders(
        context: Context,
        vararg shaderSources: String,
        onCapabilitiesReady: ((VulkanRenderCapabilities) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        if (!shaderWarmupStarted.compareAndSet(false, true)) {
            onCapabilitiesReady?.invoke(peekCapabilities())
            return
        }

        warmupExecutor.execute {
            val caps = getCapabilities(appCtx)
            onCapabilitiesReady?.invoke(caps)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@execute

            val startNs = System.nanoTime()
            var compiledCount = 0
            for (src in shaderSources) {
                if (src.isBlank()) continue
                runCatching {
                    RuntimeShader(src)
                    compiledCount++
                }
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            PlaybackLogger.logEventIfEnabled(
                appCtx,
                "VULKAN_RENDER_PIPELINE_INIT",
                "Vulkan GPU 파이프라인 지연 초기화 완료 (Vulkan ${caps.versionString}, Level=${caps.hardwareLevel}, Compute=${caps.computeLevel}, Tier=${caps.tier}, SPIR-V 셰이더 ${compiledCount}종 사전 컴파일 ${String.format("%.2f", elapsedMs)}ms)"
            )
        }
    }

    /**
     * Vulkan HWUI GPU 가속 윈도우 플래그, 8-bit sRGB 최적 스왑체인 색공간,
     * 최고 주사율(60/90/120Hz+) 및 Android 14+ 터치 주사율 부스트를 일괄 구성합니다.
     */
    fun configureVulkanAcceleratedWindow(activity: Activity): Float {
        runCatching {
            val window = activity.window ?: return 60f
            // HWUI Vulkan 하드웨어 가속 파이프라인 강제 활성화
            window.setFlags(
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            )
            // 120Hz 고속 스크롤 시 불필요한 FP16 광색역 스왑체인 대역폭 낭비 방지 (표준 8-bit RGBA_8888 스왑체인)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            }
            // 루트 DecorView가 소프트웨어 레이어로 폴백되지 않도록 LAYER_TYPE_NONE 보장
            window.decorView.setLayerType(View.LAYER_TYPE_NONE, null)
            // Android 15+(API 35) Edge-to-Edge 규격 호환: API 30+에서 지원 중단된 SHORT_EDGES 대신 ALWAYS 보장
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val lp = window.attributes
                if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    window.attributes = lp
                }
            }
        }
        return configureHighRefreshRateWindow(activity)
    }

    /**
     * 60/90/120Hz+ 고주사율 디스플레이 모드를 능동적으로 협상합니다.
     * - 현재 해상도(physicalWidth x physicalHeight)와 동일한 지원 모드 중 최고 주사율(120Hz+)을 우선 선택합니다.
     * - Android 14+(API 34+) 터치 주사율 부스트(`frameRateBoostOnTouchEnabled`)를 함께 활성화하여
     *   ARR/비ARR 기기 모두에서 120fps 애니메이션과 스크롤을 안정적으로 유지합니다.
     */
    fun configureHighRefreshRateWindow(activity: Activity): Float {
        var activeRefreshHz = 60f
        runCatching {
            val window = activity.window ?: return 60f
            val display = resolveActivityDisplay(activity)
            val lp = window.attributes
            var attrsChanged = false

            if (display != null) {
                activeRefreshHz = display.refreshRate.coerceAtLeast(60f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val currentMode = display.mode
                    val supportedModes = display.supportedModes
                    val bestMode = supportedModes
                        .filter { mode ->
                            mode.physicalWidth == currentMode.physicalWidth &&
                                mode.physicalHeight == currentMode.physicalHeight
                        }
                        .maxByOrNull { it.refreshRate }
                        ?: supportedModes.maxByOrNull { it.refreshRate }

                    if (bestMode != null && bestMode.refreshRate > 61f) {
                        activeRefreshHz = bestMode.refreshRate.coerceAtLeast(activeRefreshHz)
                        if (lp.preferredDisplayModeId != bestMode.modeId) {
                            lp.preferredDisplayModeId = bestMode.modeId
                            attrsChanged = true
                        }
                        if (kotlin.math.abs(lp.preferredRefreshRate - bestMode.refreshRate) > 0.5f) {
                            lp.preferredRefreshRate = bestMode.refreshRate
                            attrsChanged = true
                        }
                    } else {
                        if (lp.preferredDisplayModeId != 0) {
                            lp.preferredDisplayModeId = 0
                            attrsChanged = true
                        }
                        if (lp.preferredRefreshRate != 0f) {
                            lp.preferredRefreshRate = 0f
                            attrsChanged = true
                        }
                    }
                }
            }

            if (attrsChanged) {
                window.attributes = lp
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                window.frameRateBoostOnTouchEnabled = true
            }
        }
        val resolvedHz = activeRefreshHz.coerceIn(60f, 240f)
        currentTargetRefreshRateHz = resolvedHz
        return resolvedHz
    }

    internal fun resolveActivityDisplay(activity: Activity): Display? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
    }
}

/**
 * 프레임 페이싱/진단 컨트롤러.
 * - Android 16+ HWUI는 이미 UI + RenderThread + CommonPool 스레드로 자체 ADPF 힌트 세션을
 *   정확히 관리하므로, 앱 차원의 중복 PerformanceHintManager 세션 생성과 가짜 작업시간 보고를 제거했습니다.
 * - 릴리스 빌드에서는 백그라운드 HandlerThread 및 FrameMetrics 리스너를 전혀 부착하지 않아
 *   불필요한 CPU/열/배터리 오버헤드가 0%입니다.
 * - 디버그 빌드(BuildConfig.DEBUG)에서만 프레임 단계별 Jank 분해 로그를 제공합니다.
 */
class VulkanFramePacingController(
    private val activity: Activity
) {
    private var metricsThread: HandlerThread? = null
    private var frameMetricsListener: Window.OnFrameMetricsAvailableListener? = null
    @Volatile
    private var targetDurationNanos: Long = 16_666_666L
    private var isStarted: Boolean = false

    fun start(targetRefreshHz: Float) {
        if (isStarted) return
        val liveHz = runCatching {
            VulkanRenderEngine.resolveActivityDisplay(activity)?.refreshRate
        }.getOrNull() ?: targetRefreshHz
        val safeHz = maxOf(liveHz, targetRefreshHz, VulkanRenderEngine.currentTargetRefreshRateHz)
            .coerceIn(60f, 240f)
        targetDurationNanos = (1_000_000_000.0 / safeHz).toLong().coerceAtLeast(4_000_000L)
        isStarted = true

        // 릴리스 빌드에서는 FrameMetrics 리스너 및 백그라운드 스레드 오버헤드 완전 차단
        if (BuildConfig.DEBUG && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            attachDebugFrameMetricsLogger()
        }
    }

    /**
     * HWUI 자체 ADPF 세션과 충돌하던 가짜 작업시간 보고를 제거하여 no-op으로 유지합니다.
     */
    fun notifyScrollActive(active: Boolean) = Unit

    private fun attachDebugFrameMetricsLogger() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val window = activity.window ?: return
        val thread = HandlerThread("DebugFrameMetrics", Process.THREAD_PRIORITY_BACKGROUND).apply {
            start()
        }
        metricsThread = thread
        val handler = Handler(thread.looper)

        val listener = Window.OnFrameMetricsAvailableListener { _, fm, _ ->
            val total = fm.getMetric(FrameMetrics.TOTAL_DURATION)
            val budgetNs = targetDurationNanos
            if (total > budgetNs) {
                Log.w(
                    "JANK",
                    "total=${String.format("%.2f", total / 1e6)}ms " +
                        "anim=${String.format("%.2f", fm.getMetric(FrameMetrics.ANIMATION_DURATION) / 1e6)} " +
                        "layout=${String.format("%.2f", fm.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) / 1e6)} " +
                        "draw=${String.format("%.2f", fm.getMetric(FrameMetrics.DRAW_DURATION) / 1e6)} " +
                        "sync=${String.format("%.2f", fm.getMetric(FrameMetrics.SYNC_DURATION) / 1e6)} " +
                        "cmd=${String.format("%.2f", fm.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) / 1e6)} " +
                        "gpu=${String.format("%.2f", fm.getMetric(FrameMetrics.GPU_DURATION) / 1e6)}"
                )
            }
        }
        frameMetricsListener = listener
        runCatching {
            window.addOnFrameMetricsAvailableListener(listener, handler)
        }
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false

        val listener = frameMetricsListener
        frameMetricsListener = null
        if (listener != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                activity.window?.removeOnFrameMetricsAvailableListener(listener)
            }
        }

        metricsThread?.quitSafely()
        metricsThread = null
    }
}
