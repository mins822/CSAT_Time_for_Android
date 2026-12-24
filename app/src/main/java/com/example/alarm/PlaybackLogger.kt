package com.example.alarm

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.FileWriter
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.LinkedHashSet
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

object PlaybackLogger {
    private const val TAG = "PlaybackLogger"

    // -------------------------------------------------------------------------
    // 1. Fast In-Memory Volatile Flags for Zero-Overhead Early Bypass
    // -------------------------------------------------------------------------
    @Volatile private var isLoggingEnabled: Boolean = false
    @Volatile private var isLoggingActive: Boolean = false

    // Granular Category Flags (O(1) array lookup indexed by LogCategory.ordinal)
    @Volatile private var categoryFlags: BooleanArray = BooleanArray(LogCategory.entries.size) { idx ->
        LogCategory.entries[idx].defaultEnabled
    }

    @Volatile private var isInitialized: Boolean = false
    @Volatile private var appContextRef: Context? = null
    private var preferenceChangeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun isCategoryEnabled(category: LogCategory): Boolean {
        val flags = categoryFlags
        val idx = category.ordinal
        return if (idx in flags.indices) flags[idx] else category.defaultEnabled
    }

    fun isAnyLoggingActive(): Boolean {
        return isLoggingEnabled && isLoggingActive
    }

    fun isCategoryLoggingActive(category: LogCategory): Boolean {
        return isLoggingEnabled && isLoggingActive && isCategoryEnabled(category)
    }

    // -------------------------------------------------------------------------
    // 2. Isolated Pipeline & Native Android Logcat Stream Collector
    // -------------------------------------------------------------------------
    private val isolatedDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PlaybackLogger-IsolatedThread").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val loggerScope = CoroutineScope(isolatedDispatcher)
    private val fileWriteLock = Any()

    @Volatile private var logcatProcess: java.lang.Process? = null
    @Volatile private var logcatReaderThread: Thread? = null
    private val capturedLogcatHashes: MutableSet<Int> = Collections.synchronizedSet(
        object : LinkedHashSet<Int>(4096) {
            override fun add(element: Int): Boolean {
                if (size >= 8000) {
                    val it = iterator()
                    if (it.hasNext()) {
                        it.next()
                        it.remove()
                    }
                }
                return super.add(element)
            }
        }
    )

    // Circular queue to hold isolated blocked logs when logging is disabled (Max 50 items, RAM only, 0 Disk I/O)
    private const val MAX_ISOLATED_BLOCKED_LOGS = 50
    private val isolatedBlockedLogs = ConcurrentLinkedQueue<String>()

    /**
     * Initializes the in-memory fast flags, registers SharedPreferences listener,
     * and manages the real-time Android internal logcat collector.
     */
    fun initLogger(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext
        val prefs = appContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

        updateFlagsFromPrefs(prefs)

        if (!isInitialized) {
            isInitialized = true
            preferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ ->
                updateFlagsFromPrefs(p)
            }
            prefs.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
        }
    }

    private fun updateFlagsFromPrefs(prefs: SharedPreferences) {
        isLoggingEnabled = prefs.getBoolean("playback_logging_enabled", false)
        isLoggingActive = prefs.getBoolean("playback_logging_active", false)

        val entries = LogCategory.entries
        val nextFlags = BooleanArray(entries.size) { idx ->
            val cat = entries[idx]
            prefs.getBoolean(cat.prefKey, cat.defaultEnabled)
        }
        categoryFlags = nextFlags

        // 액티비티별 On/Off 및 세부 측정 항목 필터 갱신
        ActivityLogTracker.reloadFromPrefs(prefs, isLoggingEnabled && isLoggingActive)
        val ctx = appContextRef
        if (isLoggingEnabled && isLoggingActive && isCategoryEnabled(LogCategory.ANDROID_LOGCAT) && ctx != null) {
            ensureLogcatCollectorRunning(ctx)
        } else {
            stopLogcatCollector()
        }
    }

    /**
     * 안드로이드 내장 로그캣(Logcat)에서 현재 앱 프로세스(PID)의 모든 시스템·렌더링·그래픽·레이아웃·오류 로그를
     * 실시간 스트리밍으로 수집하여 앱 내부 로그 파일에 함께 기록합니다.
     * ([LogCategory.ANDROID_LOGCAT] 항목이 활성화된 경우에만 동작)
     */
    private fun ensureLogcatCollectorRunning(context: Context) {
        if (!isCategoryEnabled(LogCategory.ANDROID_LOGCAT)) return
        val existingThread = logcatReaderThread
        if (existingThread != null && existingThread.isAlive) return

        synchronized(this) {
            if (!isCategoryEnabled(LogCategory.ANDROID_LOGCAT)) return
            val currentThread = logcatReaderThread
            if (currentThread != null && currentThread.isAlive) return

            val appContext = context.applicationContext
            val pid = Process.myPid()
            val thread = Thread({
                var proc: java.lang.Process? = null
                try {
                    val cmd = arrayOf("logcat", "-v", "threadtime", "--pid=$pid")
                    proc = Runtime.getRuntime().exec(cmd)
                    logcatProcess = proc
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line: String? = reader.readLine()
                        while (line != null && isLoggingEnabled && isLoggingActive && isCategoryEnabled(LogCategory.ANDROID_LOGCAT)) {
                            val trimmed = line.trimEnd()
                            if (trimmed.isNotEmpty() && !trimmed.contains("$TAG:")) {
                                val lineHash = trimmed.hashCode()
                                if (capturedLogcatHashes.add(lineHash)) {
                                    appendRawLineToLogFile(appContext, "[ANDROID_LOGCAT] $trimmed\n")
                                }
                            }
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                    // Fallback if --pid is unsupported on older devices
                    try {
                        val fallbackCmd = arrayOf("logcat", "-v", "threadtime")
                        proc = Runtime.getRuntime().exec(fallbackCmd)
                        logcatProcess = proc
                        val pidStr = pid.toString()
                        BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null && isLoggingEnabled && isLoggingActive && isCategoryEnabled(LogCategory.ANDROID_LOGCAT)) {
                                val trimmed = line.trimEnd()
                                if (trimmed.contains(pidStr) && !trimmed.contains("$TAG:")) {
                                    val lineHash = trimmed.hashCode()
                                    if (capturedLogcatHashes.add(lineHash)) {
                                        appendRawLineToLogFile(appContext, "[ANDROID_LOGCAT] $trimmed\n")
                                    }
                                }
                                line = reader.readLine()
                            }
                        }
                    } catch (_: Exception) {
                    }
                } finally {
                    try {
                        proc?.destroy()
                    } catch (_: Exception) {
                    }
                }
            }, "PlaybackLogger-LogcatCollector").apply {
                isDaemon = true
                start()
            }
            logcatReaderThread = thread
        }
    }

    private fun stopLogcatCollector() {
        try {
            logcatProcess?.destroy()
        } catch (_: Exception) {
        }
        logcatProcess = null
        logcatReaderThread = null
    }

    /**
     * 로그 파일 내보내기 직전 활성화된 Logcat 카테고리(앱 PID / 시스템 Live Update / 삼성 Now Bar)를
     * 각각 선택 상태에 따라 덤프하여 동기화합니다.
     */
    private fun flushLogcatSnapshotToFile(context: Context) {
        if (isCategoryEnabled(LogCategory.ANDROID_LOGCAT)) {
            val pid = Process.myPid()
            var proc: java.lang.Process? = null
            try {
                proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "--pid=$pid"))
                val sb = StringBuilder()
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trimEnd()
                        if (trimmed.isNotEmpty() && !trimmed.contains("$TAG:")) {
                            val lineHash = trimmed.hashCode()
                            if (capturedLogcatHashes.add(lineHash)) {
                                sb.append("[ANDROID_LOGCAT] ").append(trimmed).append('\n')
                            }
                        }
                        line = reader.readLine()
                    }
                }
                if (sb.isNotEmpty()) {
                    appendRawLineToLogFile(context, sb.toString())
                }
            } catch (_: Exception) {
            } finally {
                try {
                    proc?.destroy()
                } catch (_: Exception) {
                }
            }
        }

        // NotificationService, SystemUI 등 시스템 버퍼의 우리 앱 관련 알림·승격 Logcat 정밀 수집 동기화
        if (isCategoryEnabled(LogCategory.SYS_LOGCAT_LIVE_UPDATE)) {
            try {
                val sysCapture = LiveUpdateLogcatInspector.captureAppRelatedSystemLogcat(context)
                if (sysCapture.matchedLines.isNotEmpty()) {
                    val sysSb = StringBuilder()
                    for (matchedLine in sysCapture.matchedLines) {
                        val lineHash = ("SYS_NOTIF|$matchedLine").hashCode()
                        if (capturedLogcatHashes.add(lineHash)) {
                            sysSb.append("[SYS_LOGCAT_NOTIF] ").append(matchedLine).append('\n')
                        }
                    }
                    if (sysSb.isNotEmpty()) {
                        appendRawLineToLogFile(context, sysSb.toString())
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Samsung One UI Now Bar / OngoingActivity 전용 Logcat 동기화 (비삼성 기기에서는 즉시 no-op)
        if (isCategoryEnabled(LogCategory.SYS_LOGCAT_SAMSUNG_NOW_BAR)) {
            try {
                val samsungLines = SamsungNowBarLogcatBridge.collectSamsungNowBarLinesForExport(context)
                if (samsungLines.isNotEmpty()) {
                    val nowBarSb = StringBuilder()
                    for (matchedLine in samsungLines) {
                        val lineHash = ("SYS_LOGCAT_SAMSUNG_NOW_BAR|$matchedLine").hashCode()
                        if (capturedLogcatHashes.add(lineHash)) {
                            nowBarSb.append("[SYS_LOGCAT_SAMSUNG_NOW_BAR] ").append(matchedLine).append('\n')
                        }
                    }
                    if (nowBarSb.isNotEmpty()) {
                        appendRawLineToLogFile(context, nowBarSb.toString())
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    /**
     * LiveUpdateLogcatInspector / SamsungNowBarLogcatBridge가 추출한 시스템 Logcat 라인을
     * 해당 Logcat 카테고리 활성화 여부에 따라 중복 제거 후 앱 로그 파일에 기록합니다.
     */
    fun appendSystemLogcatLines(context: Context, tagPrefix: String, lines: List<String>) {
        if (!isInitialized) {
            initLogger(context)
        }
        if (!isLoggingEnabled || !isLoggingActive || lines.isEmpty()) {
            return
        }
        val category = LogCategory.classifySystemLogcatTag(tagPrefix)
        if (!isCategoryEnabled(category)) {
            return
        }
        val appContext = context.applicationContext
        loggerScope.launch {
            val sb = StringBuilder()
            for (raw in lines) {
                val trimmed = raw.trimEnd()
                if (trimmed.isEmpty()) continue
                val lineHash = ("$tagPrefix|$trimmed").hashCode()
                if (capturedLogcatHashes.add(lineHash)) {
                    sb.append('[').append(tagPrefix).append("] ").append(trimmed).append('\n')
                }
            }
            if (sb.isNotEmpty()) {
                appendRawLineToLogFile(appContext, sb.toString())
            }
        }
    }

    private fun appendRawLineToLogFile(context: Context, content: String): File {
        val fileName = getLogFileName(context)
        val appSpecificDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val appLogFile = File(appSpecificDir, fileName)
        synchronized(fileWriteLock) {
            try {
                if (appSpecificDir != null) {
                    if (!appSpecificDir.exists()) {
                        appSpecificDir.mkdirs()
                    }
                    FileWriter(appLogFile, true).use { writer ->
                        writer.append(content)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write to app-specific file: ${e.message}")
            }
        }
        return appLogFile
    }

    private val isoTimeFormatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    private fun isolateBlockedLog(reason: String, event: String, uri: String?) {
        val timestamp = synchronized(isoTimeFormatter) { isoTimeFormatter.format(Date()) }
        val uriInfo = uri?.let { " [URI: $it]" } ?: ""
        val entry = "[$timestamp] [ISOLATED_$reason] $event$uriInfo"

        isolatedBlockedLogs.add(entry)
        while (isolatedBlockedLogs.size > MAX_ISOLATED_BLOCKED_LOGS) {
            isolatedBlockedLogs.poll()
        }
    }

    fun getIsolatedBlockedEvents(): List<String> {
        return isolatedBlockedLogs.toList()
    }

    fun calculateEstimatedRamUsage(item: Any?): Long {
        if (item == null) return 0L
        var size = 16L
        when (item) {
            is String -> size += 24 + item.length * 2
            is Int -> size += 4
            is Long -> size += 8
            is Float -> size += 4
            is Double -> size += 8
            is Boolean -> size += 1
            is List<*> -> {
                size += 24
                item.forEach { size += calculateEstimatedRamUsage(it) }
            }
            is Map<*, *> -> {
                size += 32
                item.forEach { (k, v) ->
                    size += calculateEstimatedRamUsage(k) + calculateEstimatedRamUsage(v)
                }
            }
            else -> {
                size += item.toString().length * 2
            }
        }
        return size
    }

    fun getLogFileName(context: Context): String {
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val append = prefs.getBoolean("playback_logging_append", false)
        return if (append) {
            "AlarmPlaybackLogs_Continuous.txt"
        } else {
            prefs.getString("current_log_file_name", "AlarmPlaybackLogs.txt") ?: "AlarmPlaybackLogs.txt"
        }
    }

    fun startLoggingSession(context: Context): String {
        val appContext = context.applicationContext
        appContextRef = appContext
        val prefs = appContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val append = prefs.getBoolean("playback_logging_append", false)
        if (!append) {
            capturedLogcatHashes.clear()
        }
        val fileName = if (append) {
            "AlarmPlaybackLogs_Continuous.txt"
        } else {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            "AlarmPlaybackLogs_$timestamp.txt"
        }
        prefs.edit().putString("current_log_file_name", fileName).apply()
        updateFlagsFromPrefs(prefs)
        loggerScope.launch {
            if (isCategoryEnabled(LogCategory.APP_LIFECYCLE)) {
                logEvent(
                    appContext,
                    "LOGGING_SESSION_START: 내부 이벤트 및 선택된 Logcat(PID=${Process.myPid()}) 수집 시작 [파일: $fileName]"
                )
            }
            if (isCategoryEnabled(LogCategory.DEVICE_PROFILE)) {
                val deviceProfile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(appContext)
                logEvent(
                    appContext,
                    "DEVICE_SYSTEM_PROFILE: ${deviceProfile.toLogSummary()}"
                )
            }
            flushLogcatSnapshotToFile(appContext)
        }
        return fileName
    }

    fun logEvent(context: Context, event: String, uri: String? = null): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        val uriStr = uri?.let { " [URI: $it]" } ?: ""
        val logMessage = "[$timestamp] $event$uriStr\n"

        Log.d(TAG, logMessage.trimEnd())
        val appLogFile = appendRawLineToLogFile(context, logMessage)
        return appLogFile.absolutePath
    }

    fun exportLogToPublicDownloads(context: Context): String {
        flushLogcatSnapshotToFile(context)

        val fileName = getLogFileName(context)
        val appSpecificDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val appLogFile = File(appSpecificDir, fileName)

        if (appSpecificDir == null || !appLogFile.exists()) {
            return "로컬 로그 파일이 존재하지 않습니다."
        }

        var savedDisplayPath = "내 장치 > Download/$fileName"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                try {
                    val downloadUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
                    val selectionArgs = arrayOf(fileName)
                    resolver.delete(downloadUri, selection, selectionArgs)
                } catch (_: Exception) {
                }

                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val downloadUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                if (downloadUri != null) {
                    resolver.openOutputStream(downloadUri)?.use { outputStream ->
                        appLogFile.inputStream().use { inputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }
                    savedDisplayPath = "내 장치 > Download/$fileName"
                }
            } else {
                val publicDownloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!publicDownloadDir.exists()) {
                    publicDownloadDir.mkdirs()
                }
                val publicLogFile = File(publicDownloadDir, fileName)
                appLogFile.inputStream().use { inputStream ->
                    publicLogFile.outputStream().use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                savedDisplayPath = publicLogFile.absolutePath
            }
            Log.d(TAG, "Log file successfully exported to public Downloads: $savedDisplayPath")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export log to public Downloads: ${e.message}")
            savedDisplayPath = appLogFile.absolutePath
        }

        return savedDisplayPath
    }

    fun formatMediaPlayerError(what: Int, extra: Int): String {
        val whatStr = when (what) {
            1 -> "MEDIA_ERROR_UNKNOWN(1 - 알 수 없는 오디오 재생 오류)"
            100 -> "MEDIA_ERROR_SERVER_DIED(100 - 미디어 서버 서비스 종료됨)"
            -38 -> "INVALID_STATE(-38 - 플레이어 부적절한 상태)"
            else -> "UNKNOWN_WHAT($what)"
        }
        val extraStr = when (extra) {
            -1004 -> "MEDIA_ERROR_IO(-1004 - 오디오 파일 또는 I/O 입출력 오류)"
            -1007 -> "MEDIA_ERROR_MALFORMED(-1007 - 손상되었거나 비정상적인 미디어 파일)"
            -1010 -> "MEDIA_ERROR_UNSUPPORTED(-1010 - 지원하지 않는 오디오 인코딩/포맷)"
            -110 -> "MEDIA_ERROR_TIMED_OUT(-110 - 오디오 스트리밍 타임아웃)"
            -2147483648 -> "MEDIA_ERROR_SYSTEM(-2147483648 - 시스템 내부 하드웨어 오류)"
            -38 -> "INVALID_STATE(-38 - 미디어 플레이어 전이 상태 오류)"
            0 -> "EXTRA_NONE(0)"
            else -> "UNKNOWN_EXTRA($extra)"
        }
        return "에러코드(what)=$whatStr, 원인코드(extra)=$extraStr"
    }

    /**
     * Primary Logging Entrance with Ultra-Fast Zero-Cost Early Bypass and Granular LogCategory Filtering.
     *
     * @param target 이벤트를 귀속시킬 액티비티. null이면 현재 포그라운드 액티비티(없으면 백그라운드)로 귀속됩니다.
     */
    fun logEventIfEnabled(context: Context, event: String, uri: String? = null, target: ActivityLogTarget? = null) {
        if (!isInitialized) {
            initLogger(context)
        }

        if (!isLoggingEnabled || !isLoggingActive) {
            return
        }

        val category = LogCategory.classifyEvent(event)
        if (!isCategoryEnabled(category)) {
            return
        }

        // 액티비티별 필터 (해당 액티비티 또는 세부 측정 항목이 꺼져 있으면 버립니다)
        val resolvedTarget = ActivityLogTracker.resolveTarget(category, target) ?: return
        ActivityLogTracker.countAccepted(resolvedTarget)
        val taggedEvent = "$event ${ActivityLogTracker.tagFor(resolvedTarget)}"

        val appContext = context.applicationContext
        if (isCategoryEnabled(LogCategory.ANDROID_LOGCAT)) {
            ensureLogcatCollectorRunning(appContext)
        }

        loggerScope.launch {
            if (isLoggingEnabled && isLoggingActive && isCategoryEnabled(category)) {
                logEvent(appContext, taggedEvent, uri)
            }
        }
    }
}
