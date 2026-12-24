package com.example.alarm

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.ViewTreeObserver
import android.view.Window
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicIntegerArray
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 개발자 옵션 UI가 액티비티별 필터 및 카운트를 반응형으로 관찰할 수 있도록 제공하는 스냅샷.
 */
data class ActivityLogFilterState(
    val enabledByTarget: Map<ActivityLogTarget, Boolean> = ActivityLogTarget.entries.associateWith { true },
    val scopeMaskByTarget: Map<ActivityLogTarget, Int> = ActivityLogTarget.entries.associateWith { ActivityLogScope.ALL_MASK },
    val countByTarget: Map<ActivityLogTarget, Int> = ActivityLogTarget.entries.associateWith { 0 }
)

/**
 * 콜드 스타트 구간별 측정 결과 (개발자 옵션에서 표시).
 */
data class StartupReport(
    val processToAppCreateMs: Long,
    val appOnCreateMs: Long,
    val appToActivityCreateMs: Long,
    val activityCreateToFirstFrameMs: Long,
    val totalToFirstFrameMs: Long,
    val firstActivity: String
) {
    fun toLogSummary(): String =
        "프로세스→Application ${processToAppCreateMs}ms, Application.onCreate ${appOnCreateMs}ms, " +
            "Application→Activity 생성 ${appToActivityCreateMs}ms, Activity 생성→첫 프레임 ${activityCreateToFirstFrameMs}ms, " +
            "총 ${totalToFirstFrameMs}ms (첫 화면: $firstActivity)"
}

/**
 * 액티비티별 개발자 로그 수집기.
 *
 * - 모든 Activity의 생명주기를 [Application.ActivityLifecycleCallbacks]로 자동 계측합니다.
 * - 로깅이 켜진 상태에서만 Window.Callback 래핑(화면 눌림/키), FrameMetrics(프레임 지연),
 *   AudioDeviceCallback(오디오 기기·스피커 연결), 주기적 리소스 스냅샷을 활성화합니다.
 * - 로깅이 꺼져 있으면 모든 진입점이 `@Volatile` 플래그 확인 한 번으로 즉시 반환합니다(시작 속도 영향 0).
 * - [PlaybackLogger.logEventIfEnabled]를 거치는 모든 이벤트에 현재 액티비티 태그(`[ACT:이름]`)를 붙이고,
 *   액티비티별 On/Off 및 세부 측정 항목([ActivityLogScope]) 필터를 적용합니다.
 */
object ActivityLogTracker {

    // ---------------------------------------------------------------------
    // 1. 필터 상태 (O(1) 조회)
    // ---------------------------------------------------------------------
    private val targets = ActivityLogTarget.entries

    @Volatile private var activityEnabled: BooleanArray = BooleanArray(targets.size) { true }
    @Volatile private var scopeMasks: IntArray = IntArray(targets.size) { ActivityLogScope.ALL_MASK }
    @Volatile private var loggingActive: Boolean = false

    private val acceptedCounts = AtomicIntegerArray(targets.size)

    private val _filterState = MutableStateFlow(ActivityLogFilterState())
    val filterState: StateFlow<ActivityLogFilterState> = _filterState.asStateFlow()

    @Volatile var currentTarget: ActivityLogTarget = ActivityLogTarget.BACKGROUND
        private set

    /** 단일 Activity 내부의 탭/패널 이름(예: MainActivity 내부 "BellTab"). */
    @Volatile var currentScreen: String? = null
        private set

    private fun publishFilterState() {
        val enabled = activityEnabled
        val masks = scopeMasks
        _filterState.value = ActivityLogFilterState(
            enabledByTarget = targets.associateWith { enabled[it.ordinal] },
            scopeMaskByTarget = targets.associateWith { masks[it.ordinal] },
            countByTarget = targets.associateWith { acceptedCounts.get(it.ordinal) }
        )
    }

    /** PlaybackLogger의 SharedPreferences 변경 리스너에서 호출되어 필터를 다시 읽습니다. */
    internal fun reloadFromPrefs(prefs: SharedPreferences, isLoggingActive: Boolean) {
        activityEnabled = BooleanArray(targets.size) { idx ->
            prefs.getBoolean(targets[idx].enabledPrefKey, true)
        }
        scopeMasks = IntArray(targets.size) { idx ->
            prefs.getInt(targets[idx].scopeMaskPrefKey, ActivityLogScope.ALL_MASK)
        }
        publishFilterState()
        val wasActive = loggingActive
        loggingActive = isLoggingActive
        if (wasActive && !isLoggingActive) {
            onLoggingDeactivated()
        } else if (!wasActive && isLoggingActive) {
            onLoggingActivated()
        }
    }

    fun setTargetEnabled(context: Context, target: ActivityLogTarget, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean(target.enabledPrefKey, enabled).apply()
        reloadFromPrefs(prefs, loggingActive)
    }

    fun setGroupEnabled(context: Context, group: ActivityLogFeatureGroup, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        ActivityLogTarget.grouped[group].orEmpty().forEach { editor.putBoolean(it.enabledPrefKey, enabled) }
        editor.apply()
        reloadFromPrefs(prefs, loggingActive)
    }

    fun setAllTargetsEnabled(context: Context, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        targets.forEach { editor.putBoolean(it.enabledPrefKey, enabled) }
        editor.apply()
        reloadFromPrefs(prefs, loggingActive)
    }

    fun setTargetScopeEnabled(context: Context, target: ActivityLogTarget, scope: ActivityLogScope, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val currentMask = prefs.getInt(target.scopeMaskPrefKey, ActivityLogScope.ALL_MASK)
        val nextMask = if (enabled) currentMask or scope.bit else currentMask and scope.bit.inv()
        prefs.edit().putInt(target.scopeMaskPrefKey, nextMask).apply()
        reloadFromPrefs(prefs, loggingActive)
    }

    fun setAllScopesForTarget(context: Context, target: ActivityLogTarget, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val nextMask = if (enabled) ActivityLogScope.ALL_MASK else 0
        prefs.edit().putInt(target.scopeMaskPrefKey, nextMask).apply()
        reloadFromPrefs(prefs, loggingActive)
    }

    fun refreshCountsSnapshot() {
        publishFilterState()
    }

    fun isTargetEnabled(target: ActivityLogTarget): Boolean =
        activityEnabled.getOrElse(target.ordinal) { true }

    fun isScopeEnabled(target: ActivityLogTarget, scope: ActivityLogScope): Boolean =
        isTargetEnabled(target) && (scopeMasks.getOrElse(target.ordinal) { ActivityLogScope.ALL_MASK } and scope.bit) != 0

    /** 로깅 활성 + 카테고리 활성 + (대상 액티비티 × 세부 항목) 활성 여부. */
    fun isActive(target: ActivityLogTarget, category: LogCategory): Boolean =
        PlaybackLogger.isCategoryLoggingActive(category) &&
            isScopeEnabled(target, ActivityLogScope.fromCategory(category))

    /**
     * 이벤트 귀속 대상 액티비티를 결정하고, 필터에 걸리면 null을 반환합니다.
     */
    internal fun resolveTarget(category: LogCategory, explicit: ActivityLogTarget?): ActivityLogTarget? {
        val target = explicit ?: currentTarget
        return if (isScopeEnabled(target, ActivityLogScope.fromCategory(category))) target else null
    }

    internal fun tagFor(target: ActivityLogTarget): String {
        val screen = if (target == currentTarget) currentScreen else null
        return if (screen.isNullOrBlank()) "[ACT:${target.shortTag}]" else "[ACT:${target.shortTag}/$screen]"
    }

    internal fun countAccepted(target: ActivityLogTarget) {
        acceptedCounts.incrementAndGet(target.ordinal)
    }

    fun acceptedCount(target: ActivityLogTarget): Int = acceptedCounts.get(target.ordinal)

    fun resetCounts() {
        for (i in 0 until acceptedCounts.length()) acceptedCounts.set(i, 0)
        publishFilterState()
    }

    /** MainActivity처럼 한 Activity 안에서 탭/패널을 전환할 때 하위 화면 이름을 기록합니다. */
    fun setCurrentScreen(context: Context, screen: String?) {
        if (currentScreen == screen) return
        val previous = currentScreen
        currentScreen = screen
        if (loggingActive && isActive(currentTarget, LogCategory.ACT_LIFECYCLE)) {
            PlaybackLogger.logEventIfEnabled(
                context,
                "ACT_LIFECYCLE_SCREEN_CHANGED: 화면 전환 ${previous ?: "-"} → ${screen ?: "-"}"
            )
        }
    }

    // ---------------------------------------------------------------------
    // 2. 외부 모듈용 계측 헬퍼 (파일 I/O · 백업 · 오디오)
    // ---------------------------------------------------------------------
    fun logFileIo(context: Context, event: String, detail: String) {
        if (!PlaybackLogger.isCategoryLoggingActive(LogCategory.FILE_IO)) return
        PlaybackLogger.logEventIfEnabled(context, "$event: $detail")
    }

    fun logBackup(context: Context, event: String, detail: String) {
        if (!PlaybackLogger.isCategoryLoggingActive(LogCategory.BACKUP_RESTORE)) return
        PlaybackLogger.logEventIfEnabled(context, "$event: $detail")
    }

    fun logAudio(context: Context, event: String, detail: String) {
        if (!PlaybackLogger.isCategoryLoggingActive(LogCategory.ACT_AUDIO_ROUTE)) return
        PlaybackLogger.logEventIfEnabled(context, "$event: $detail")
    }

    /** 파일 I/O 작업 소요 시간을 측정해 기록합니다. 로깅이 꺼져 있으면 측정 없이 바로 실행합니다. */
    inline fun <T> traceFileIo(context: Context, event: String, describe: (T) -> String, block: () -> T): T {
        if (!PlaybackLogger.isCategoryLoggingActive(LogCategory.FILE_IO)) return block()
        val start = SystemClock.elapsedRealtime()
        return try {
            val result = block()
            logFileIo(context, event, "${describe(result)} (${SystemClock.elapsedRealtime() - start}ms)")
            result
        } catch (t: Throwable) {
            logFileIo(context, "${event}_FAILED", "${t.javaClass.simpleName}: ${t.message} (${SystemClock.elapsedRealtime() - start}ms)")
            throw t
        }
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 0 -> "?"
        bytes < 1024 -> "${bytes}B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1fKB", bytes / 1024.0)
        else -> String.format(java.util.Locale.US, "%.2fMB", bytes / (1024.0 * 1024.0))
    }

    // ---------------------------------------------------------------------
    // 3. 콜드 스타트 측정 (항상 수행: uptime 몇 번 읽기 + 첫 Activity 1회 OnDraw 리스너)
    // ---------------------------------------------------------------------
    @Volatile private var appOnCreateStartUptime = 0L
    @Volatile private var appOnCreateEndUptime = 0L
    @Volatile private var firstActivityCreateUptime = 0L
    @Volatile private var firstFrameReported = false

    private val _startupReport = MutableStateFlow<StartupReport?>(null)
    val startupReport: StateFlow<StartupReport?> = _startupReport.asStateFlow()

    fun markApplicationOnCreateStart() {
        appOnCreateStartUptime = SystemClock.uptimeMillis()
    }

    fun markApplicationOnCreateEnd() {
        appOnCreateEndUptime = SystemClock.uptimeMillis()
    }

    private fun processStartUptime(): Long =
        runCatching { android.os.Process.getStartUptimeMillis() }.getOrDefault(appOnCreateStartUptime)

    private fun reportFirstFrame(context: Context, activityName: String, frameUptime: Long) {
        if (firstFrameReported) return
        firstFrameReported = true
        val processStart = processStartUptime()
        val appStart = if (appOnCreateStartUptime > 0) appOnCreateStartUptime else processStart
        val appEnd = if (appOnCreateEndUptime > 0) appOnCreateEndUptime else appStart
        val actCreate = if (firstActivityCreateUptime > 0) firstActivityCreateUptime else appEnd
        val report = StartupReport(
            processToAppCreateMs = (appStart - processStart).coerceAtLeast(0),
            appOnCreateMs = (appEnd - appStart).coerceAtLeast(0),
            appToActivityCreateMs = (actCreate - appEnd).coerceAtLeast(0),
            activityCreateToFirstFrameMs = (frameUptime - actCreate).coerceAtLeast(0),
            totalToFirstFrameMs = (frameUptime - processStart).coerceAtLeast(0),
            firstActivity = activityName
        )
        _startupReport.value = report
        if (loggingActive) {
            PlaybackLogger.logEventIfEnabled(context, "STARTUP_COLD_START_FIRST_FRAME: ${report.toLogSummary()}")
        }
    }

    // ---------------------------------------------------------------------
    // 4. 설치 및 Activity 생명주기 자동 계측
    // ---------------------------------------------------------------------
    @Volatile private var installed = false
    @Volatile private var appContextRef: Context? = null
    private var startedCount = 0
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private class ActivityState(val target: ActivityLogTarget) {
        var createStartUptime = 0L
        var createdUptime = 0L
        var resumedUptime = 0L
        var firstFrameLogged = false
        var frameProbeInstalled = false
        var touchWrapped = false
        var frameStats: FrameStatsCollector? = null
    }

    private val activityStates = WeakHashMap<Activity, ActivityState>()

    private fun stateOf(activity: Activity): ActivityState? {
        val existing = activityStates[activity]
        if (existing != null) return existing
        val target = ActivityLogTarget.fromClassName(activity.javaClass.name) ?: return null
        return ActivityState(target).also { activityStates[activity] = it }
    }

    fun install(application: Application) {
        if (installed) return
        installed = true
        appContextRef = application.applicationContext
        application.registerActivityLifecycleCallbacks(lifecycleCallbacks)
        application.registerComponentCallbacks(componentCallbacks)
    }

    private fun logFor(activity: Context, target: ActivityLogTarget, event: String) {
        PlaybackLogger.logEventIfEnabled(activity, event, null, target)
    }

    private val lifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
            val state = stateOf(activity) ?: return
            state.createStartUptime = SystemClock.uptimeMillis()
            if (firstActivityCreateUptime == 0L) firstActivityCreateUptime = state.createStartUptime
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            val state = stateOf(activity) ?: return
            if (state.createStartUptime == 0L) state.createStartUptime = SystemClock.uptimeMillis()
            if (firstActivityCreateUptime == 0L) firstActivityCreateUptime = state.createStartUptime
            // API 29+는 onActivityPostCreated(서브클래스 onCreate 완료 시점)에서 기록합니다.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) handleCreated(activity, state, savedInstanceState)
        }

        override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
            val state = stateOf(activity) ?: return
            handleCreated(activity, state, savedInstanceState)
        }

        private fun handleCreated(activity: Activity, state: ActivityState, savedInstanceState: Bundle?) {
            val now = SystemClock.uptimeMillis()
            state.createdUptime = now
            if (!loggingActive) return
            if (isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                logFor(
                    activity, state.target,
                    "ACT_LIFECYCLE_CREATED: onCreate 완료 (${now - state.createStartUptime}ms, " +
                        "상태복원=${savedInstanceState != null}, taskId=${activity.taskId}) ${describeIntent(activity.intent)}"
                )
            }
            if (isActive(state.target, LogCategory.ACT_RESOURCE)) {
                logFor(activity, state.target, "ACT_RESOURCE_SNAPSHOT_CREATED: ${resourceSnapshot(activity)}")
            }
        }

        override fun onActivityStarted(activity: Activity) {
            startedCount++
            val state = stateOf(activity) ?: return
            if (!state.frameProbeInstalled) {
                state.frameProbeInstalled = true
                installFirstFrameProbe(activity, state)
            }
            if (loggingActive && isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                logFor(activity, state.target, "ACT_LIFECYCLE_STARTED: 화면 표시 시작 (표시 중 Activity ${startedCount}개)")
            }
        }

        override fun onActivityResumed(activity: Activity) {
            val state = stateOf(activity) ?: return
            val now = SystemClock.uptimeMillis()
            state.resumedUptime = now
            if (currentTarget != state.target) currentScreen = null
            currentTarget = state.target
            if (!loggingActive) return
            if (isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                val sinceCreate = if (state.createdUptime > 0) now - state.createStartUptime else -1
                logFor(activity, state.target, "ACT_LIFECYCLE_RESUMED: 상호작용 가능 (생성 시작→Resume ${sinceCreate}ms)")
            }
            attachActiveProbes(activity, state)
        }

        override fun onActivityPaused(activity: Activity) {
            val state = stateOf(activity) ?: return
            detachFrameStats(activity, state)
            if (!loggingActive) return
            if (isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                val dwell = if (state.resumedUptime > 0) SystemClock.uptimeMillis() - state.resumedUptime else -1
                logFor(activity, state.target, "ACT_LIFECYCLE_PAUSED: 포커스 이탈 (체류 ${dwell}ms, 종료중=${activity.isFinishing})")
            }
            if (isActive(state.target, LogCategory.ACT_RESOURCE)) {
                logFor(activity, state.target, "ACT_RESOURCE_SNAPSHOT_PAUSED: ${resourceSnapshot(activity)}")
            }
        }

        override fun onActivityStopped(activity: Activity) {
            startedCount = (startedCount - 1).coerceAtLeast(0)
            val state = stateOf(activity)
            if (state != null && loggingActive && isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                logFor(activity, state.target, "ACT_LIFECYCLE_STOPPED: 화면 숨김 (구성변경=${activity.isChangingConfigurations})")
            }
            if (startedCount == 0) {
                val previous = currentTarget
                currentTarget = ActivityLogTarget.BACKGROUND
                currentScreen = null
                stopPeriodicResourceSnapshots()
                if (loggingActive && isActive(ActivityLogTarget.BACKGROUND, LogCategory.ACT_LIFECYCLE)) {
                    logFor(activity, ActivityLogTarget.BACKGROUND, "ACT_LIFECYCLE_APP_BACKGROUND: 앱이 백그라운드로 전환됨 (마지막 화면: ${previous.shortTag})")
                }
            }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
            val state = stateOf(activity) ?: return
            if (loggingActive && isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                logFor(activity, state.target, "ACT_LIFECYCLE_SAVE_STATE: 상태 저장 (키 ${outState.size()}개)")
            }
        }

        override fun onActivityDestroyed(activity: Activity) {
            val state = activityStates.remove(activity) ?: return
            if (loggingActive && isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                logFor(
                    activity, state.target,
                    "ACT_LIFECYCLE_DESTROYED: 소멸 (종료요청=${activity.isFinishing}, 구성변경=${activity.isChangingConfigurations})"
                )
            }
        }
    }

    /** Activity의 onNewIntent에서 호출하면 인텐트 수신 내역을 기록합니다. */
    fun logNewIntent(activity: Activity, intent: Intent?) {
        if (!loggingActive) return
        val target = ActivityLogTarget.fromClassName(activity.javaClass.name) ?: return
        if (!isActive(target, LogCategory.ACT_LIFECYCLE)) return
        logFor(activity, target, "ACT_LIFECYCLE_NEW_INTENT: ${describeIntent(intent)}")
    }

    private fun describeIntent(intent: Intent?): String {
        if (intent == null) return "[intent=null]"
        val keys = runCatching { intent.extras?.keySet()?.sorted()?.joinToString(",") }.getOrNull()
        return "[action=${intent.action ?: "-"}, data=${intent.data?.scheme ?: "-"}, " +
            "flags=0x${Integer.toHexString(intent.flags)}, extras=${keys ?: "-"}]"
    }

    private fun installFirstFrameProbe(activity: Activity, state: ActivityState) {
        val needColdStart = !firstFrameReported
        val needLaunchTiming = loggingActive && isActive(state.target, LogCategory.ACT_LIFECYCLE)
        if (!needColdStart && !needLaunchTiming) return
        val decor = runCatching { activity.window?.decorView }.getOrNull() ?: return
        val observer = decor.viewTreeObserver
        val listener = object : ViewTreeObserver.OnDrawListener {
            var fired = false
            override fun onDraw() {
                if (fired) return
                fired = true
                val frameUptime = SystemClock.uptimeMillis()
                val self = this
                mainHandler.postAtFrontOfQueue {
                    runCatching { decor.viewTreeObserver.removeOnDrawListener(self) }
                }
                if (needColdStart) reportFirstFrame(activity, state.target.shortTag, frameUptime)
                if (!state.firstFrameLogged && loggingActive && isActive(state.target, LogCategory.ACT_LIFECYCLE)) {
                    state.firstFrameLogged = true
                    logFor(
                        activity, state.target,
                        "ACT_LIFECYCLE_FIRST_FRAME: 첫 프레임 표시 (생성 시작→첫 프레임 ${frameUptime - state.createStartUptime}ms)"
                    )
                }
            }
        }
        runCatching { if (observer.isAlive) observer.addOnDrawListener(listener) }
    }

    // ---------------------------------------------------------------------
    // 5. 로깅 활성 시에만 붙는 정밀 프로브
    // ---------------------------------------------------------------------
    private fun attachActiveProbes(activity: Activity, state: ActivityState) {
        val target = state.target
        if (!state.touchWrapped && isActive(target, LogCategory.ACT_TOUCH)) {
            val window = activity.window
            val existing = window?.callback
            if (window != null && existing != null && existing !is TouchLoggingWindowCallback) {
                window.callback = TouchLoggingWindowCallback(existing, activity.applicationContext, target, activity.resources.displayMetrics.density)
                state.touchWrapped = true
            }
        }
        if (isActive(target, LogCategory.ACT_RESOURCE)) {
            logFor(activity, target, "ACT_RESOURCE_SNAPSHOT_RESUMED: ${resourceSnapshot(activity)}")
            attachFrameStats(activity, state)
            startPeriodicResourceSnapshots()
        }
        if (isActive(target, LogCategory.ACT_AUDIO_ROUTE)) {
            ensureAudioDeviceCallback(activity.applicationContext)
            logFor(activity, target, "AUDIO_ROUTE_SNAPSHOT: ${audioSnapshot(activity.applicationContext)}")
        }
    }

    private fun onLoggingActivated() {
        // 로깅이 켜진 즉시 현재 화면의 프로브를 붙이기 위해 다음 Resume을 기다리지 않고 메인 스레드에서 처리합니다.
        mainHandler.post {
            val entry = activityStates.entries.firstOrNull { it.value.target == currentTarget && it.value.resumedUptime > 0 }
            if (entry != null) attachActiveProbes(entry.key, entry.value)
        }
    }

    private fun onLoggingDeactivated() {
        mainHandler.post {
            stopPeriodicResourceSnapshots()
            unregisterAudioDeviceCallback()
            activityStates.forEach { (activity, state) -> detachFrameStats(activity, state) }
        }
    }

    // --- 리소스 스냅샷 ---
    fun resourceSnapshot(context: Context): String {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        val nativeKb = Debug.getNativeHeapAllocatedSize() / 1024
        val threads = Thread.activeCount()
        val cfg = context.resources.configuration
        val refresh = runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                (context as? Activity)?.display
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay
            }
            display?.refreshRate?.roundToInt()
        }.getOrNull()
        val memInfo = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        }.getOrNull()
        val sysMem = memInfo?.let { "기기RAM 여유 ${it.availMem / (1024 * 1024)}MB/${it.totalMem / (1024 * 1024)}MB, 저메모리=${it.lowMemory}" } ?: "기기RAM ?"
        val orientation = if (cfg.orientation == Configuration.ORIENTATION_LANDSCAPE) "가로" else "세로"
        val night = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return "Java힙 ${usedMb}MB/${maxMb}MB, Native힙 ${nativeKb}KB, 스레드 ${threads}개, $sysMem, " +
            "화면 ${cfg.screenWidthDp}x${cfg.screenHeightDp}dp(sw${cfg.smallestScreenWidthDp}dp, $orientation, 다크=$night), 주사율 ${refresh ?: "?"}Hz"
    }

    private var periodicRunning = false
    private const val PERIODIC_SNAPSHOT_MS = 20_000L
    private val periodicRunnable = object : Runnable {
        override fun run() {
            if (!periodicRunning) return
            val ctx = appContextRef
            val target = currentTarget
            if (ctx != null && loggingActive && target != ActivityLogTarget.BACKGROUND && isActive(target, LogCategory.ACT_RESOURCE)) {
                val activity = activityStates.entries.firstOrNull { it.value.target == target }?.key
                logFor(ctx, target, "ACT_RESOURCE_SNAPSHOT_PERIODIC: ${resourceSnapshot(activity ?: ctx)}")
                mainHandler.postDelayed(this, PERIODIC_SNAPSHOT_MS)
            } else {
                periodicRunning = false
            }
        }
    }

    private fun startPeriodicResourceSnapshots() {
        if (periodicRunning) return
        periodicRunning = true
        mainHandler.postDelayed(periodicRunnable, PERIODIC_SNAPSHOT_MS)
    }

    private fun stopPeriodicResourceSnapshots() {
        periodicRunning = false
        mainHandler.removeCallbacks(periodicRunnable)
    }

    // --- 프레임 지연(Jank) 통계 ---
    private val frameMetricsThread: HandlerThread by lazy {
        HandlerThread("ActivityLog-FrameMetrics").apply { start() }
    }
    private val frameMetricsHandler: Handler by lazy { Handler(frameMetricsThread.looper) }

    private class FrameStatsCollector(val budgetNs: Long) : Window.OnFrameMetricsAvailableListener {
        @Volatile var total = 0
        @Volatile var janky = 0
        @Volatile var frozen = 0
        @Volatile var maxNs = 0L
        @Volatile var sumNs = 0L

        override fun onFrameMetricsAvailable(window: Window?, frameMetrics: FrameMetrics?, dropCountSinceLastInvocation: Int) {
            val m = frameMetrics ?: return
            val duration = m.getMetric(FrameMetrics.TOTAL_DURATION)
            total++
            sumNs += duration
            if (duration > budgetNs) janky++
            if (duration > 700_000_000L) frozen++
            if (duration > maxNs) maxNs = duration
        }
    }

    private fun attachFrameStats(activity: Activity, state: ActivityState) {
        if (state.frameStats != null) return
        val window = activity.window ?: return
        val refresh = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display?.refreshRate
            else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay.refreshRate
            }
        }.getOrNull()?.takeIf { it > 1f } ?: 60f
        val collector = FrameStatsCollector(budgetNs = (1_000_000_000L / refresh).toLong())
        runCatching {
            window.addOnFrameMetricsAvailableListener(collector, frameMetricsHandler)
            state.frameStats = collector
        }
    }

    private fun detachFrameStats(activity: Activity, state: ActivityState) {
        val collector = state.frameStats ?: return
        state.frameStats = null
        runCatching { activity.window?.removeOnFrameMetricsAvailableListener(collector) }
        if (loggingActive && collector.total > 0 && isActive(state.target, LogCategory.ACT_RESOURCE)) {
            val avgMs = collector.sumNs / collector.total / 1_000_000.0
            val jankPct = collector.janky * 100.0 / collector.total
            logFor(
                activity, state.target,
                "ACT_RESOURCE_FRAME_STATS: 프레임 ${collector.total}개, 지연 ${collector.janky}개(" +
                    String.format(java.util.Locale.US, "%.1f", jankPct) + "%), 멈춤(>700ms) ${collector.frozen}개, " +
                    "평균 " + String.format(java.util.Locale.US, "%.2f", avgMs) + "ms, 최대 ${collector.maxNs / 1_000_000}ms " +
                    "(예산 ${collector.budgetNs / 1_000_000.0}ms)"
            )
        }
    }

    private val componentCallbacks = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) {
            val ctx = appContextRef ?: return
            if (loggingActive && isActive(currentTarget, LogCategory.ACT_LIFECYCLE)) {
                PlaybackLogger.logEventIfEnabled(
                    ctx,
                    "ACT_LIFECYCLE_CONFIG_CHANGED: ${newConfig.screenWidthDp}x${newConfig.screenHeightDp}dp, " +
                        "sw${newConfig.smallestScreenWidthDp}dp, 방향=${if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) "가로" else "세로"}, " +
                        "글꼴배율=${newConfig.fontScale}"
                )
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() {
            val ctx = appContextRef ?: return
            if (loggingActive && isActive(currentTarget, LogCategory.ACT_RESOURCE)) {
                PlaybackLogger.logEventIfEnabled(ctx, "ACT_RESOURCE_LOW_MEMORY: 시스템 저메모리 경고 — ${resourceSnapshot(ctx)}")
            }
        }

        override fun onTrimMemory(level: Int) {
            val ctx = appContextRef ?: return
            if (loggingActive && isActive(currentTarget, LogCategory.ACT_RESOURCE)) {
                PlaybackLogger.logEventIfEnabled(ctx, "ACT_RESOURCE_TRIM_MEMORY: ${trimLevelName(level)}(level=$level) — ${resourceSnapshot(ctx)}")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun trimLevelName(level: Int): String = when (level) {
        ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
        ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
        ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
        ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
        else -> "UNKNOWN"
    }

    // --- 오디오 기기·스피커 ---
    @Volatile private var audioCallback: AudioDeviceCallback? = null

    private fun ensureAudioDeviceCallback(context: Context) {
        if (audioCallback != null) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val callback = object : AudioDeviceCallback() {
            private var initial = true
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                val list = addedDevices?.filter { it.isSink }.orEmpty()
                if (list.isEmpty()) { initial = false; return }
                if (loggingActive && isActive(currentTarget, LogCategory.ACT_AUDIO_ROUTE)) {
                    val label = if (initial) "AUDIO_ROUTE_DEVICES_INITIAL: 현재 연결된 출력 기기" else "AUDIO_ROUTE_DEVICE_CONNECTED: 출력 기기 연결됨"
                    PlaybackLogger.logEventIfEnabled(context, "$label ${list.joinToString { describeDevice(it) }} | ${audioVolumeSummary(am)}")
                }
                initial = false
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                val list = removedDevices?.filter { it.isSink }.orEmpty()
                if (list.isEmpty()) return
                if (loggingActive && isActive(currentTarget, LogCategory.ACT_AUDIO_ROUTE)) {
                    PlaybackLogger.logEventIfEnabled(
                        context,
                        "AUDIO_ROUTE_DEVICE_DISCONNECTED: 출력 기기 해제됨 ${list.joinToString { describeDevice(it) }} | ${audioVolumeSummary(am)}"
                    )
                }
            }
        }
        runCatching {
            am.registerAudioDeviceCallback(callback, mainHandler)
            audioCallback = callback
        }
    }

    private fun unregisterAudioDeviceCallback() {
        val callback = audioCallback ?: return
        audioCallback = null
        val ctx = appContextRef ?: return
        runCatching { (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(callback) }
    }

    fun audioSnapshot(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "AudioManager 없음"
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).joinToString { describeDevice(it) } }.getOrDefault("?")
        val ringer = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "무음"
            AudioManager.RINGER_MODE_VIBRATE -> "진동"
            else -> "소리"
        }
        val mode = when (am.mode) {
            AudioManager.MODE_IN_CALL -> "통화중"
            AudioManager.MODE_IN_COMMUNICATION -> "VoIP"
            AudioManager.MODE_RINGTONE -> "벨울림"
            else -> "일반"
        }
        val communicationDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { am.communicationDevice?.let { describeDevice(it) } }.getOrNull() ?: "-"
        } else "-"
        return "출력 기기=[$outputs], ${audioVolumeSummary(am)}, 벨소리모드=$ringer, 오디오모드=$mode, " +
            "음악재생중=${am.isMusicActive}, 통신기기=$communicationDevice"
    }

    private fun audioVolumeSummary(am: AudioManager): String {
        fun vol(stream: Int): String = runCatching { "${am.getStreamVolume(stream)}/${am.getStreamMaxVolume(stream)}" }.getOrDefault("?")
        return "볼륨(미디어 ${vol(AudioManager.STREAM_MUSIC)}, 알람 ${vol(AudioManager.STREAM_ALARM)}, 벨 ${vol(AudioManager.STREAM_RING)}, 알림 ${vol(AudioManager.STREAM_NOTIFICATION)})"
    }

    fun describeDevice(device: AudioDeviceInfo): String {
        val name = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "-"
        return "${audioDeviceTypeName(device.type)}($name, id=${device.id})"
    }

    fun audioDeviceTypeName(type: Int): String = when (type) {
        1 -> "내장 이어피스"
        2 -> "내장 스피커"
        3 -> "유선 헤드셋"
        4 -> "유선 헤드폰"
        5 -> "아날로그 라인"
        6 -> "디지털 라인"
        7 -> "블루투스 SCO(통화)"
        8 -> "블루투스 A2DP(미디어)"
        9 -> "HDMI"
        10 -> "HDMI ARC"
        11 -> "USB 기기"
        12 -> "USB 액세서리"
        13 -> "도크"
        14 -> "FM"
        15 -> "내장 마이크"
        18 -> "텔레포니"
        19 -> "AUX 라인"
        20 -> "IP"
        21 -> "버스"
        22 -> "USB 헤드셋"
        23 -> "보청기"
        24 -> "내장 스피커(안전)"
        25 -> "원격 서브믹스"
        26 -> "BLE 헤드셋"
        27 -> "BLE 스피커"
        29 -> "HDMI eARC"
        30 -> "BLE 브로드캐스트"
        31 -> "도크(아날로그)"
        else -> "기타(type=$type)"
    }

    // ---------------------------------------------------------------------
    // 6. 화면 눌림 · 하드웨어 키 Window.Callback 래퍼
    // ---------------------------------------------------------------------
    private class TouchLoggingWindowCallback(
        private val delegate: Window.Callback,
        private val appContext: Context,
        private val target: ActivityLogTarget,
        private val density: Float
    ) : Window.Callback by delegate {

        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L
        private var maxPointers = 1
        private var maxDistancePx = 0f

        override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
            val handled = delegate.dispatchTouchEvent(event)
            if (event != null && loggingActive && isActive(target, LogCategory.ACT_TOUCH)) {
                record(event, handled)
            }
            return handled
        }

        private fun record(event: MotionEvent, handled: Boolean) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    downTime = event.eventTime
                    maxPointers = 1
                    maxDistancePx = 0f
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount > maxPointers) maxPointers = event.pointerCount
                }
                MotionEvent.ACTION_MOVE -> {
                    val d = hypot(event.rawX - downX, event.rawY - downY)
                    if (d > maxDistancePx) maxDistancePx = d
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dxDp = (event.rawX - downX) / density
                    val dyDp = (event.rawY - downY) / density
                    val maxDp = maxDistancePx / density
                    val duration = event.eventTime - downTime
                    val gesture = when {
                        event.actionMasked == MotionEvent.ACTION_CANCEL -> "CANCEL"
                        maxPointers > 1 -> "MULTI_TOUCH"
                        maxDp > 24f -> if (abs(dxDp) >= abs(dyDp)) {
                            if (dxDp > 0) "SWIPE_RIGHT" else "SWIPE_LEFT"
                        } else {
                            if (dyDp > 0) "SWIPE_DOWN" else "SWIPE_UP"
                        }
                        duration >= 500L -> "LONG_PRESS"
                        else -> "TAP"
                    }
                    val metrics = appContext.resources.displayMetrics
                    val region = screenRegion(downX, downY, metrics.widthPixels, metrics.heightPixels)
                    PlaybackLogger.logEventIfEnabled(
                        appContext,
                        "ACT_TOUCH_$gesture: 위치(${(downX / density).roundToInt()},${(downY / density).roundToInt()})dp→" +
                            "(${(event.rawX / density).roundToInt()},${(event.rawY / density).roundToInt()})dp, 영역=$region, " +
                            "누름 ${duration}ms, 최대이동 ${maxDp.roundToInt()}dp, 손가락 ${maxPointers}개, 처리됨=$handled",
                        null,
                        target
                    )
                }
            }
        }

        private fun screenRegion(x: Float, y: Float, w: Int, h: Int): String {
            if (w <= 0 || h <= 0) return "?"
            val col = when { x < w / 3f -> "좌"; x < w * 2f / 3f -> "중앙"; else -> "우" }
            val row = when { y < h / 3f -> "상단"; y < h * 2f / 3f -> "중단"; else -> "하단" }
            return "$row-$col"
        }

        override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
            val handled = delegate.dispatchKeyEvent(event)
            if (event != null && event.action == KeyEvent.ACTION_UP && loggingActive && isActive(target, LogCategory.ACT_TOUCH)) {
                val extra = when (event.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> {
                        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        am?.let { ", 미디어볼륨 ${it.getStreamVolume(AudioManager.STREAM_MUSIC)}/${it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}" } ?: ""
                    }
                    else -> ""
                }
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "ACT_KEY_${KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")}: 하드웨어 키 입력 (처리됨=$handled, 반복=${event.repeatCount}$extra)",
                    null,
                    target
                )
            }
            return handled
        }

        override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) {
            delegate.onProvideKeyboardShortcuts(data, menu, deviceId)
        }

        @SuppressLint("NewApi")
        override fun onPointerCaptureChanged(hasCapture: Boolean) {
            delegate.onPointerCaptureChanged(hasCapture)
        }
    }
}
