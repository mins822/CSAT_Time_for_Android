package com.example.alarm

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class DeviceSystemProfile(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val settingsDeviceName: String?,
    val androidRelease: String,
    val sdkInt: Int,
    val sdkIntFull: Int?,
    val sdkIntFullFormatted: String,
    val oneUiVersion: String,
    val oneUiRawProp: String?,
    val semPlatformInt: Int?,
    val settingsOneUiRaw: String?,
    val securityPatch: String,
    val buildDisplay: String
) {
    fun toLogSummary(): String {
        val namePart = settingsDeviceName?.takeIf { it.isNotBlank() }?.let { " | deviceName=$it" } ?: ""
        val oneUiMeta = buildList {
            oneUiRawProp?.takeIf { it.isNotBlank() }?.let { add("ro.build.version.oneui=$it") }
            semPlatformInt?.let { add("SEM_PLATFORM_INT=$it") }
            settingsOneUiRaw?.takeIf { it.isNotBlank() }?.let { add("settings=$it") }
        }.joinToString(", ")
        val oneUiPart = if (oneUiMeta.isNotEmpty()) "$oneUiVersion ($oneUiMeta)" else oneUiVersion
        return "manufacturer=$manufacturer | brand=$brand | model=$model | device=$device$namePart | " +
            "android=$androidRelease | SDK_INT=$sdkInt | SDK_INT_FULL=$sdkIntFullFormatted | " +
            "OneUI=$oneUiPart | securityPatch=$securityPatch | build=$buildDisplay"
    }
}

data class ParsedLogcatLine(
    val timestamp: String,
    val pid: Int,
    val tid: Int,
    val level: String,
    val tag: String,
    val message: String,
    val rawLine: String
)

data class SystemLogcatCaptureResult(
    val matchedLines: List<String>,
    val flagPromotedLines: List<String>,
    val externalSystemTagLineCount: Int,
    val totalScannedLines: Int
)

/**
 * Android 16+ Live Update(`FLAG_PROMOTED_ONGOING`) 지연 재검증 및
 * 기기·시스템 설정(제조사, 모델, SDK_INT_FULL, One UI 버전) · 시스템 Logcat(`NotificationService`, `SystemUI` 등)
 * 정밀 수집기.
 */
object LiveUpdateLogcatInspector {

    const val DIAG_LOGCAT_TAG = "CsatLiveUpdateDiag"
    const val DELAYED_RECHECK_MS = 1500L

    private val inspectorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingRecheckJobs = ConcurrentHashMap<Int, Job>()

    // logcat -v threadtime 표준 형식:
    // "11-27 09:50:12.345  1234  5678 D NotificationService: message..."
    private val THREADTIME_REGEX = Regex(
        """^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+([^:]+?)\s*:\s*(.*)$"""
    )

    // 시스템 알림·Live Update·Samsung Now Bar 관련 핵심 태그 (정확/접두 일치)
    private val SYSTEM_NOTIFICATION_TAG_PREFIXES = listOf(
        "NotificationService",
        "NotificationManagerService",
        "NotificationManager",
        "NotificationRecord",
        "NotificationHistory",
        "NotificationAttention",
        "NotificationRanking",
        "NotificationChannel",
        "NotificationListener",
        "NotificationShade",
        "NotificationEntry",
        "Notification",
        "PromotedNotification",
        "PromotedOngoing",
        "LiveUpdate",
        "LiveActivity",
        "SystemUI",
        "NotifPipeline",
        "NotifCollection",
        "NotifLiveData",
        "NotifShade",
        "Notif",
        "StatusBar",
        "OngoingActivity",
        "OngoingCall",
        "NowBar",
        "SubScreen",
        "Lockscreen",
        "Keyguard",
        "AppOps",
        DIAG_LOGCAT_TAG
    )

    private val PROMOTION_KEYWORDS = listOf(
        "FLAG_PROMOTED_ONGOING",
        "PROMOTED_ONGOING",
        "hasPromotableCharacteristics",
        "requestPromotedOngoing",
        "canPostPromotedNotifications",
        "POST_PROMOTED_NOTIFICATIONS",
        "ProgressStyle",
        "shortCriticalText",
        "promotedOngoing",
        "isPromoted",
        "demote",
        "LiveUpdate",
        "NowBar",
        "OngoingActivity"
    )

    /**
     * 기기 제조사, 모델, SDK_INT_FULL, One UI 버전을 시스템 설정(Settings.Global/System) 및
     * Build/SystemProperties에서 종합 수집합니다.
     */
    fun collectDeviceSystemProfile(context: Context): DeviceSystemProfile {
        val resolver = context.contentResolver
        val settingsDeviceName = runCatching {
            Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME)
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: runCatching {
                Settings.System.getString(resolver, "device_name")
            }.getOrNull()?.takeIf { it.isNotBlank() }

        val settingsOneUi = runCatching {
            Settings.System.getString(resolver, "one_ui_version")
                ?: Settings.Global.getString(resolver, "one_ui_version")
                ?: Settings.System.getString(resolver, "sem_platform_int")
                ?: Settings.Global.getString(resolver, "sem_platform_int")
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val sdkIntFull = readSdkIntFull()
        val sdkIntFullFormatted = formatSdkIntFull(Build.VERSION.SDK_INT, sdkIntFull)

        val semPlatformInt = readSemPlatformInt(settingsOneUi)
        val oneUiRawProp = readSystemProperty("ro.build.version.oneui")
            ?.takeIf { it.isNotBlank() }
            ?: readSystemProperty("ro.build.version.sep")?.takeIf { it.isNotBlank() }

        val oneUiVersion = formatOneUiVersion(
            manufacturer = Build.MANUFACTURER,
            oneUiRawProp = oneUiRawProp,
            semPlatformInt = semPlatformInt,
            settingsOneUiRaw = settingsOneUi
        )

        return DeviceSystemProfile(
            manufacturer = Build.MANUFACTURER ?: "unknown",
            brand = Build.BRAND ?: "unknown",
            model = Build.MODEL ?: "unknown",
            device = Build.DEVICE ?: "unknown",
            settingsDeviceName = settingsDeviceName,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            sdkIntFull = sdkIntFull,
            sdkIntFullFormatted = sdkIntFullFormatted,
            oneUiVersion = oneUiVersion,
            oneUiRawProp = oneUiRawProp,
            semPlatformInt = semPlatformInt,
            settingsOneUiRaw = settingsOneUi,
            securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "N/A",
            buildDisplay = Build.DISPLAY ?: "unknown"
        )
    }

    private fun readSdkIntFull(): Int? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                Build.VERSION.SDK_INT_FULL
            } else {
                val field = Build.VERSION::class.java.getDeclaredField("SDK_INT_FULL")
                field.getInt(null)
            }
        }.getOrNull()
    }

    internal fun formatSdkIntFull(sdkInt: Int, sdkIntFull: Int?): String {
        if (sdkIntFull == null || sdkIntFull <= 0) {
            return "N/A (SDK_INT=$sdkInt)"
        }
        val majorMinor = runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                val major = Build.getMajorSdkVersion(sdkIntFull)
                val minor = Build.getMinorSdkVersion(sdkIntFull)
                "$major.$minor"
            } else {
                val major = sdkIntFull / 100000
                val minor = sdkIntFull % 100000
                "$major.$minor"
            }
        }.getOrElse {
            val major = sdkIntFull / 100000
            val minor = sdkIntFull % 100000
            "$major.$minor"
        }
        return "$sdkIntFull ($majorMinor)"
    }

    private fun readSemPlatformInt(settingsRaw: String?): Int? {
        runCatching {
            val field = Build.VERSION::class.java.getDeclaredField("SEM_PLATFORM_INT")
            val value = field.getInt(null)
            if (value > 0) return value
        }
        readSystemProperty("ro.build.version.sep")?.toIntOrNull()?.let {
            if (it > 0) return it
        }
        settingsRaw?.toIntOrNull()?.let {
            if (it >= 90000) return it
        }
        return null
    }

    private fun readSystemProperty(key: String): String? {
        runCatching {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java, String::class.java)
            val result = getMethod.invoke(null, key, "") as? String
            if (!result.isNullOrBlank()) return result.trim()
        }
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("getprop", key))
            try {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    reader.readLine()?.trim()?.takeIf { it.isNotEmpty() }
                }
            } finally {
                runCatching { proc.destroy() }
            }
        }.getOrNull()
    }

    internal fun formatOneUiVersion(
        manufacturer: String?,
        oneUiRawProp: String?,
        semPlatformInt: Int?,
        settingsOneUiRaw: String?
    ): String {
        // 1) 설정 문자열이나 ro.build.version.oneui 에 점(.) 버전 문자열이 직접 들어있는 경우 (예: "8.0", "7.0.1")
        listOfNotNull(settingsOneUiRaw, oneUiRawProp).forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.contains(".") && trimmed.firstOrNull()?.isDigit() == true) {
                return trimmed
            }
        }

        // 2) ro.build.version.oneui 정수형 (예: 80000 -> 8.0, 60101 -> 6.1.1, 70000 -> 7.0)
        oneUiRawProp?.trim()?.toIntOrNull()?.let { propInt ->
            if (propInt in 10000..99999) {
                val major = propInt / 10000
                val minor = (propInt % 10000) / 100
                val patch = propInt % 100
                return if (patch > 0) "$major.$minor.$patch" else "$major.$minor"
            }
        }

        // 3) Samsung SEM_PLATFORM_INT (예: 150100 -> 6.1, 160000 -> 7.0, 170000 -> 8.0, 170500 -> 8.5)
        if (semPlatformInt != null && semPlatformInt >= 100000) {
            val adjusted = semPlatformInt - 90000
            val major = adjusted / 10000
            val minor = (adjusted % 10000) / 100
            val patch = adjusted % 100
            return if (patch > 0) "$major.$minor.$patch" else "$major.$minor"
        }

        val isSamsung = manufacturer.equals("samsung", ignoreCase = true)
        return if (isSamsung) "Unknown (Samsung)" else "N/A"
    }

    /**
     * 알림을 올린 직후 호출하면, 1.5초 뒤 한 번 더 `FLAG_PROMOTED_ONGOING` 및
     * 시스템 Logcat(`NotificationService`, `SystemUI` 등)을 정밀 점검하여 앱 로그에 기록합니다.
     */
    fun scheduleDelayedPromotionVerification(
        context: Context,
        notificationId: Int,
        channelId: String,
        sourceTag: String,
        postedNotification: Notification,
        initialFlagPromoted: Boolean,
        readinessSummary: String,
        delayMs: Long = DELAYED_RECHECK_MS
    ) {
        val appContext = context.applicationContext
        val postEpochMs = System.currentTimeMillis()
        val logcatWindowStartMs = (postEpochMs - 1000L).coerceAtLeast(0L)

        // T0 시점 Logcat 마커 기록 (지연 스냅샷에서 시간 경계 추적용)
        val initialHasPromotable = LiveUpdateSupport.hasPromotableCharacteristicsSafely(postedNotification)
        Log.i(
            DIAG_LOGCAT_TAG,
            "POST_T0 | source=$sourceTag | pkg=${appContext.packageName} | notifId=$notificationId | " +
                "channel=$channelId | FLAG_PROMOTED_ONGOING=$initialFlagPromoted | " +
                "hasPromotableCharacteristics=$initialHasPromotable"
        )

        pendingRecheckJobs.remove(notificationId)?.cancel()
        val job = inspectorScope.launch {
            delay(delayMs.coerceIn(1000L, 2000L))
            try {
                runDelayedVerificationNow(
                    context = appContext,
                    notificationId = notificationId,
                    channelId = channelId,
                    sourceTag = sourceTag,
                    postedNotification = postedNotification,
                    initialFlagPromoted = initialFlagPromoted,
                    readinessSummary = readinessSummary,
                    logcatWindowStartMs = logcatWindowStartMs,
                    delayMs = delayMs
                )
            } catch (e: Exception) {
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "LIVE_UPDATE_DELAYED_FLAG_CHECK_ERROR",
                    "source=$sourceTag | notifId=$notificationId | error=${e.message}"
                )
            } finally {
                pendingRecheckJobs.remove(notificationId)
            }
        }
        pendingRecheckJobs[notificationId] = job
    }

    private fun runDelayedVerificationNow(
        context: Context,
        notificationId: Int,
        channelId: String,
        sourceTag: String,
        postedNotification: Notification,
        initialFlagPromoted: Boolean,
        readinessSummary: String,
        logcatWindowStartMs: Long,
        delayMs: Long
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val activeSbn = runCatching {
            nm?.activeNotifications?.firstOrNull { it.id == notificationId }
        }.getOrNull()

        val activeNotif = activeSbn?.notification
        val activeFlags = activeNotif?.flags ?: 0
        val delayedFlagPromoted = if (Build.VERSION.SDK_INT >= 36 && activeNotif != null) {
            LiveUpdateSupport.isPromotedOngoingFlagSet(activeNotif)
        } else {
            false
        }
        val isOngoingEvent = activeNotif != null && (activeFlags and Notification.FLAG_ONGOING_EVENT) != 0
        val flagsHex = if (activeNotif != null) "0x${activeFlags.toString(16)}" else "NOT_ACTIVE"

        val canPostPromoted = LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
        val activeHasPromotable = activeNotif?.let {
            LiveUpdateSupport.hasPromotableCharacteristicsSafely(it)
        } ?: false
        val postedHasPromotable = LiveUpdateSupport.hasPromotableCharacteristicsSafely(postedNotification)
        val requestPromotedExtra = activeNotif?.extras?.getBoolean("android.requestPromotedOngoing", false)
            ?: postedNotification.extras?.getBoolean("android.requestPromotedOngoing", false)
            ?: false
        val shortCriticalText = LiveUpdateSupport.getShortCriticalTextSafely(activeNotif ?: postedNotification)
        val channelImportance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { nm?.getNotificationChannel(channelId)?.importance }.getOrNull()
        } else {
            null
        }

        val deviceProfile = collectDeviceSystemProfile(context)

        // 지연 재확인 결과를 Logcat에 명확히 기록한 뒤, Logcat에서 시스템/알림/FLAG_PROMOTED_ONGOING 항목을 정밀 추출
        Log.i(
            DIAG_LOGCAT_TAG,
            "DELAYED_RECHECK_T+${delayMs}ms | source=$sourceTag | pkg=${context.packageName} | notifId=$notificationId | " +
                "activeFound=${activeNotif != null} | FLAG_PROMOTED_ONGOING=$delayedFlagPromoted (T0=$initialFlagPromoted) | " +
                "FLAG_ONGOING_EVENT=$isOngoingEvent | flags=$flagsHex | " +
                "canPostPromoted=$canPostPromoted | hasPromotable(posted=$postedHasPromotable, active=$activeHasPromotable) | " +
                "requestPromotedExtra=$requestPromotedExtra | shortCriticalText=${shortCriticalText ?: "null"} | " +
                "channelImportance=$channelImportance | ${deviceProfile.toLogSummary()}"
        )

        val logcatCapture = captureAppRelatedSystemLogcat(
            context = context,
            notificationId = notificationId,
            channelId = channelId,
            sinceEpochMs = logcatWindowStartMs
        )

        val summaryMsg = buildString {
            append("source=").append(sourceTag)
            append(" | delayMs=").append(delayMs)
            append(" | notifId=").append(notificationId)
            append(" | activeFound=").append(activeNotif != null)
            append(" | FLAG_PROMOTED_ONGOING=").append(delayedFlagPromoted)
            append(" (T0=").append(initialFlagPromoted).append(')')
            append(" | FLAG_ONGOING_EVENT=").append(isOngoingEvent)
            append(" | flags=").append(flagsHex)
            append(" | canPostPromoted=").append(canPostPromoted)
            append(" | hasPromotable(posted=").append(postedHasPromotable)
            append(", active=").append(activeHasPromotable).append(')')
            append(" | requestPromotedExtra=").append(requestPromotedExtra)
            append(" | shortCriticalText=").append(shortCriticalText ?: "null")
            append(" | channel=").append(channelId).append("(imp=").append(channelImportance).append(')')
            append(" | readiness=").append(readinessSummary)
            append(" | logcatMatched=").append(logcatCapture.matchedLines.size)
            append(" (externalSystemTags=").append(logcatCapture.externalSystemTagLineCount)
            append(", promotedMentions=").append(logcatCapture.flagPromotedLines.size)
            append(", scanned=").append(logcatCapture.totalScannedLines).append(')')
            append(" | DEVICE=[").append(deviceProfile.toLogSummary()).append(']')
        }

        PlaybackLogger.logEventIfEnabled(
            context,
            "LIVE_UPDATE_DELAYED_FLAG_CHECK",
            summaryMsg
        )

        if (logcatCapture.matchedLines.isNotEmpty()) {
            PlaybackLogger.appendSystemLogcatLines(
                context = context,
                tagPrefix = "SYS_LOGCAT_LIVE_UPDATE",
                lines = logcatCapture.matchedLines
            )
        } else {
            PlaybackLogger.logEventIfEnabled(
                context,
                "SYS_LOGCAT_LIVE_UPDATE_EMPTY",
                "notifId=$notificationId | scanned=${logcatCapture.totalScannedLines} | 외부 NotificationService/SystemUI Logcat 미수신(안드로이드 앱 UID 샌드박스 격리 정책으로 비권한 프로세스에서는 system_server/SystemUI 버퍼 접근이 제한될 수 있음)"
            )
        }

        SamsungNowBarLogcatBridge.onDelayedVerificationCompleted(
            context = context,
            notificationId = notificationId,
            channelId = channelId,
            sourceTag = sourceTag,
            deviceProfile = deviceProfile,
            activeFound = activeNotif != null,
            delayedFlagPromoted = delayedFlagPromoted,
            initialFlagPromoted = initialFlagPromoted,
            postedHasPromotable = postedHasPromotable,
            activeHasPromotable = activeHasPromotable,
            canPostPromoted = canPostPromoted,
            requestPromotedExtra = requestPromotedExtra,
            logcatWindowStartMs = logcatWindowStartMs,
            delayMs = delayMs
        )
    }

    /**
     * `logcat -d -b main -b system -v threadtime`에서 우리 앱과 관련된
     * `NotificationService`, `NotificationManagerService`, `SystemUI`, `NowBar`, `OngoingActivity`,
     * `FLAG_PROMOTED_ONGOING` 관련 태그 라인만 정확하게 추출합니다.
     */
    fun captureAppRelatedSystemLogcat(
        context: Context,
        notificationId: Int? = null,
        channelId: String? = null,
        sinceEpochMs: Long? = null,
        maxLines: Int = 600
    ): SystemLogcatCaptureResult {
        val pkg = context.packageName
        val myPid = Process.myPid()
        val myUid = Process.myUid()
        val notifIds = buildSet {
            add(TimerWakeLockService.NOTIFICATION_ID)
            add(AlarmExecutionService.NOTIFICATION_ID)
            if (notificationId != null) add(notificationId)
        }
        val channelIds = buildSet {
            add(TimerWakeLockService.CHANNEL_ID)
            add(AlarmExecutionService.CHANNEL_ID)
            if (!channelId.isNullOrBlank()) add(channelId)
        }

        val cmd = buildList {
            add("logcat")
            add("-d")
            add("-b")
            add("main")
            add("-b")
            add("system")
            add("-v")
            add("threadtime")
            if (sinceEpochMs != null && sinceEpochMs > 0L) {
                val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                add("-T")
                add(fmt.format(Date(sinceEpochMs)))
            } else {
                add("-t")
                add(maxLines.toString())
            }
        }.toTypedArray()

        val matched = ArrayList<String>(64)
        val promotedMentions = ArrayList<String>(16)
        val seen = HashSet<String>(64)
        var externalSystemCount = 0
        var totalScanned = 0

        var proc: java.lang.Process? = null
        try {
            proc = Runtime.getRuntime().exec(cmd)
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    val trimmed = line.trimEnd()
                    totalScanned++
                    val parsed = parseThreadtimeLine(trimmed)
                    if (parsed != null && isRelevantSystemNotificationLog(
                            parsed = parsed,
                            packageName = pkg,
                            myPid = myPid,
                            myUid = myUid,
                            notificationIds = notifIds,
                            channelIds = channelIds
                        )
                    ) {
                        if (seen.add(trimmed)) {
                            matched.add(trimmed)
                            if (parsed.pid != myPid) {
                                externalSystemCount++
                            }
                            if (containsPromotionSignal(parsed.tag, parsed.message)) {
                                promotedMentions.add(trimmed)
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        } catch (_: Exception) {
            // Fallback without -T or -b system on older ROMs
            try {
                proc?.destroy()
                proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "-t", maxLines.toString()))
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trimEnd()
                        totalScanned++
                        val parsed = parseThreadtimeLine(trimmed)
                        if (parsed != null && isRelevantSystemNotificationLog(
                                parsed = parsed,
                                packageName = pkg,
                                myPid = myPid,
                                myUid = myUid,
                                notificationIds = notifIds,
                                channelIds = channelIds
                            )
                        ) {
                            if (seen.add(trimmed)) {
                                matched.add(trimmed)
                                if (parsed.pid != myPid) {
                                    externalSystemCount++
                                }
                                if (containsPromotionSignal(parsed.tag, parsed.message)) {
                                    promotedMentions.add(trimmed)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            } catch (_: Exception) {
            }
        } finally {
            runCatching { proc?.destroy() }
        }

        return SystemLogcatCaptureResult(
            matchedLines = matched,
            flagPromotedLines = promotedMentions,
            externalSystemTagLineCount = externalSystemCount,
            totalScannedLines = totalScanned
        )
    }

    internal fun parseThreadtimeLine(line: String): ParsedLogcatLine? {
        val m = THREADTIME_REGEX.matchEntire(line) ?: return null
        val pid = m.groupValues[2].toIntOrNull() ?: return null
        val tid = m.groupValues[3].toIntOrNull() ?: return null
        return ParsedLogcatLine(
            timestamp = m.groupValues[1],
            pid = pid,
            tid = tid,
            level = m.groupValues[4],
            tag = m.groupValues[5].trim(),
            message = m.groupValues[6],
            rawLine = line
        )
    }

    internal fun isTargetSystemNotificationTag(tag: String): Boolean {
        val clean = tag.trim()
        if (clean.isEmpty()) return false
        return SYSTEM_NOTIFICATION_TAG_PREFIXES.any { prefix ->
            clean.equals(prefix, ignoreCase = true) ||
                clean.startsWith(prefix, ignoreCase = true) ||
                clean.contains("NotificationService", ignoreCase = true) ||
                clean.contains("SystemUI", ignoreCase = true) ||
                clean.contains("PromotedNotif", ignoreCase = true) ||
                clean.contains("LiveUpdate", ignoreCase = true) ||
                clean.contains("OngoingActivity", ignoreCase = true) ||
                clean.contains("NowBar", ignoreCase = true)
        }
    }

    internal fun containsPromotionSignal(tag: String, message: String): Boolean {
        return PROMOTION_KEYWORDS.any { kw ->
            message.contains(kw, ignoreCase = true) || tag.contains(kw, ignoreCase = true)
        }
    }

    internal fun isRelevantSystemNotificationLog(
        parsed: ParsedLogcatLine,
        packageName: String,
        myPid: Int,
        myUid: Int,
        notificationIds: Set<Int>,
        channelIds: Set<String>
    ): Boolean {
        // PlaybackLogger 자체 로그 재귀 수집 방지
        if (parsed.tag.equals("PlaybackLogger", ignoreCase = true)) return false

        // 우리 진단 마커는 무조건 포함
        if (parsed.tag.equals(DIAG_LOGCAT_TAG, ignoreCase = true)) return true

        val isTargetTag = isTargetSystemNotificationTag(parsed.tag)
        val msg = parsed.message

        val mentionsPackage = packageName.isNotBlank() && msg.contains(packageName, ignoreCase = true)
        val mentionsChannel = channelIds.any { it.isNotBlank() && msg.contains(it, ignoreCase = true) }
        val mentionsUidOrPid = msg.contains("uid=$myUid", ignoreCase = true) ||
            msg.contains("uid $myUid", ignoreCase = true) ||
            msg.contains("pid=$myPid", ignoreCase = true) ||
            msg.contains("|$myUid|", ignoreCase = true)
        val mentionsNotifId = notificationIds.any { id ->
            msg.contains("id=$id", ignoreCase = true) ||
                msg.contains("|$id|", ignoreCase = true) ||
                msg.contains("notifId=$id", ignoreCase = true)
        }
        val mentionsPromotion = containsPromotionSignal(parsed.tag, msg)

        return when {
            // 1) NotificationService / SystemUI 등 핵심 시스템 태그이면서 우리 앱(패키지/UID/채널/알림ID)과 직접 관련된 로그
            isTargetTag && (mentionsPackage || mentionsChannel || mentionsUidOrPid) -> true
            // 2) NotificationService / SystemUI 등 핵심 시스템 태그이면서 우리 알림 ID + 승격 키워드 동시 언급
            isTargetTag && mentionsNotifId && mentionsPromotion -> true
            // 3) 우리 프로세스(myPid)에서 출력된 알림/승격 관련 태그
            parsed.pid == myPid && (isTargetTag || mentionsPromotion) -> true
            // 4) 외부 프로세스라도 패키지명과 승격 키워드를 함께 출력한 시스템 로그 (예: ActivityManager / AppOps / OEM 서비스)
            mentionsPackage && mentionsPromotion -> true
            else -> false
        }
    }
}
