package com.example.alarm

import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SamsungNowBarLogcatResult(
    val matchedLines: List<String>,
    val externalSystemTagLineCount: Int,
    val totalScannedLines: Int
)

/**
 * Samsung One UI Now Bar / Ongoing Activity 전용 Logcat 연동 및 지연 재확인 브리지.
 *
 * - 순정 Android(비삼성 기기)에서는 지연 판정 스냅샷 기록 외의 삼성 전용 Logcat 수집 및
 *   추가 로그 기록을 실행하지 않습니다.
 * - 삼성 기기에서는 API 36.0(One UI 8.0) 로그 전용 지연 재확인, One UI 8.5/9.0+ 개발자 옵션
 *   활성 여부·매니페스트 메타데이터·Now Bar/OngoingActivity/FaceWidget Logcat 추출 결과를
 *   Logcat(`CsatSamsungNowBarDiag`)과 `PlaybackLogger`에 함께 기록합니다.
 */
object SamsungNowBarLogcatBridge {

    const val SAMSUNG_NOW_BAR_LOGCAT_TAG = "CsatSamsungNowBarDiag"

    private const val META_SAMSUNG_ONGOING_ACTIVITY = "com.samsung.android.support.ongoing_activity"

    private val SAMSUNG_NOW_BAR_TAG_PREFIXES = listOf(
        SAMSUNG_NOW_BAR_LOGCAT_TAG,
        "NowBar",
        "OngoingActivity",
        "FaceWidget",
        "SubscreenNotification",
        "SubScreen",
        "SemNotification",
        "SecNotification",
        "LiveNotification",
        "StatusBarChip",
        "PromotedOngoing",
        "PromotedNotification",
        "LiveUpdate",
        "NotificationService",
        "NotificationManagerService",
        "SystemUI",
        "Keyguard",
        "Lockscreen"
    )

    private val SAMSUNG_NOW_BAR_KEYWORDS = listOf(
        "NowBar",
        "now_bar",
        "nowbar",
        "OngoingActivity",
        "ongoing_activity",
        META_SAMSUNG_ONGOING_ACTIVITY,
        "LiveNotification",
        "live_notifications",
        "allow_live_notifications",
        "FaceWidget",
        "SubScreen",
        "SubscreenNotification",
        "FLAG_PROMOTED_ONGOING",
        "PROMOTED_ONGOING",
        "requestPromotedOngoing",
        "hasPromotableCharacteristics",
        "canPostPromotedNotifications",
        "promotedOngoing",
        "isPromoted",
        "demote",
        "whitelist",
        "allowlist",
        "capsule"
    )

    /**
     * API 36.0(승격 요청 API 미지원) 삼성 기기에서도 `android.requestPromotedOngoing` extra만으로
     * 삼성 측 승격 플래그가 붙는지 확인하기 위해 로그 전용 지연 재확인을 예약합니다.
     * TimerWakeLockService와 AlarmExecutionService가 동일한 진입점을 공유합니다.
     */
    fun maybeScheduleLogOnlyRecheckOnApi36Samsung(
        context: Context,
        notificationId: Int,
        channelId: String,
        serviceName: String,
        postedNotification: Notification,
        deviceProfile: DeviceSystemProfile? = null
    ): Boolean {
        val profile = deviceProfile ?: LiveUpdateLogcatInspector.collectDeviceSystemProfile(context)
        if (!SamsungLiveUpdateGuide.shouldRunLogOnlyDelayedRecheck(
                profile = profile,
                canRequestPromotion = LiveUpdateSupport.canRequestPromotion,
                sdkInt = Build.VERSION.SDK_INT
            )
        ) {
            return false
        }

        val tier = SamsungLiveUpdateGuide.tierOf(profile)
        val devOptionsEnabled = isDeveloperOptionsEnabled(context)
        val ongoingMeta = readSamsungOngoingActivityManifestMeta(context)
        val sourceTag = "$serviceName(36.0-samsung, log-only)"

        Log.i(
            SAMSUNG_NOW_BAR_LOGCAT_TAG,
            "SCHEDULE_36_0_LOG_ONLY | source=$sourceTag | notifId=$notificationId | channel=$channelId | " +
                "tier=$tier | stage=${SamsungLiveUpdateGuide.policyStageLabel(tier)} | " +
                "devOptionsEnabled=$devOptionsEnabled | ongoingActivityMeta=$ongoingMeta | " +
                "requestPromotedExtra=${postedNotification.extras?.getBoolean("android.requestPromotedOngoing", false)} | " +
                profile.toLogSummary()
        )

        PlaybackLogger.logEventIfEnabled(
            context,
            "SAMSUNG_NOW_BAR_CHECK",
            "phase=SCHEDULE_36_0_LOG_ONLY | source=$sourceTag | tier=$tier | OneUI=${profile.oneUiVersion} | " +
                "SDK_INT_FULL=${profile.sdkIntFullFormatted} | devOptionsEnabled=$devOptionsEnabled | " +
                "ongoingActivityMeta=$ongoingMeta | note=36.0에서는 setRequestPromotedOngoing 미호출(extra만 설정), 지연 재확인 예약"
        )

        LiveUpdateLogcatInspector.scheduleDelayedPromotionVerification(
            context = context,
            notificationId = notificationId,
            channelId = channelId,
            sourceTag = sourceTag,
            postedNotification = postedNotification,
            initialFlagPromoted = false,
            readinessSummary = "INFO(36.0 log-only)"
        )
        return true
    }

    /**
     * `LiveUpdateLogcatInspector` 지연 재확인 완료 직후 호출됩니다.
     * - 모든 기기: 지연 재확인 판정 스냅샷을 단일 기준(`SamsungLiveUpdateGuide.lastDelayedVerdict`)으로 저장
     * - 삼성 기기: One UI 단계, 개발자 옵션 상태, Now Bar 관련 시스템 Logcat을 수집해
     *   Logcat(`CsatSamsungNowBarDiag`)과 `PlaybackLogger`에 기록
     */
    fun onDelayedVerificationCompleted(
        context: Context,
        notificationId: Int,
        channelId: String,
        sourceTag: String,
        deviceProfile: DeviceSystemProfile,
        activeFound: Boolean,
        delayedFlagPromoted: Boolean,
        initialFlagPromoted: Boolean,
        postedHasPromotable: Boolean,
        activeHasPromotable: Boolean,
        canPostPromoted: Boolean,
        requestPromotedExtra: Boolean,
        logcatWindowStartMs: Long,
        delayMs: Long
    ) {
        val tier = SamsungLiveUpdateGuide.tierOf(deviceProfile)
        val effectiveHasPromotable = activeHasPromotable || postedHasPromotable
        val canPostPromotedForGuide: Boolean? = if (LiveUpdateSupport.canRequestPromotion) {
            canPostPromoted
        } else {
            null
        }
        val shouldShowGuide = SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
            tier = tier,
            hasPromotableCharacteristics = effectiveHasPromotable,
            canPostPromoted = canPostPromotedForGuide,
            delayedFlagPromoted = delayedFlagPromoted
        )

        // 순정 Android 등 비삼성 기기: 지연 판정 스냅샷만 갱신하고 삼성 전용 Logcat 작업은 생략
        if (tier == SamsungLiveUpdateGuide.Tier.NOT_SAMSUNG) {
            SamsungLiveUpdateGuide.recordDelayedVerdict(
                DelayedPromotionVerdict(
                    notificationId = notificationId,
                    sourceTag = sourceTag,
                    checkedAtEpochMs = System.currentTimeMillis(),
                    activeFound = activeFound,
                    delayedFlagPromoted = delayedFlagPromoted,
                    initialFlagPromoted = initialFlagPromoted,
                    hasPromotableCharacteristics = effectiveHasPromotable,
                    canPostPromoted = canPostPromotedForGuide,
                    requestPromotedExtra = requestPromotedExtra,
                    tier = tier,
                    oneUiVersion = deviceProfile.oneUiVersion,
                    sdkInt = deviceProfile.sdkInt,
                    sdkIntFullFormatted = deviceProfile.sdkIntFullFormatted,
                    developerOptionsEnabled = null,
                    nowBarLogcatMatchedCount = 0,
                    shouldShowDevOptionGuide = false
                )
            )
            return
        }

        val devOptionsEnabled = isDeveloperOptionsEnabled(context)
        val ongoingMeta = readSamsungOngoingActivityManifestMeta(context)
        val observedSamsungLiveSetting = readObservedSamsungLiveSettingSnapshot(context)

        val diagLine = buildString {
            append("NOW_BAR_DELAYED_T+").append(delayMs).append("ms")
            append(" | source=").append(sourceTag)
            append(" | notifId=").append(notificationId)
            append(" | channel=").append(channelId)
            append(" | tier=").append(tier)
            append(" | stage=").append(SamsungLiveUpdateGuide.policyStageLabel(tier))
            append(" | OneUI=").append(deviceProfile.oneUiVersion)
            append(" | SDK_INT_FULL=").append(deviceProfile.sdkIntFullFormatted)
            append(" | activeFound=").append(activeFound)
            append(" | FLAG_PROMOTED_ONGOING(delayed)=").append(delayedFlagPromoted)
            append(" (T0=").append(initialFlagPromoted).append(')')
            append(" | hasPromotable=").append(effectiveHasPromotable)
            append(" (posted=").append(postedHasPromotable).append(", active=").append(activeHasPromotable).append(')')
            append(" | canPostPromoted=").append(canPostPromotedForGuide?.toString() ?: "N/A(<=35)")
            append(" | requestPromotedExtra=").append(requestPromotedExtra)
            append(" | devOptionsEnabled=").append(devOptionsEnabled)
            append(" | ongoingActivityMeta=").append(ongoingMeta)
            if (observedSamsungLiveSetting != null) {
                append(" | samsungLiveSettings=[").append(observedSamsungLiveSetting).append(']')
            }
            append(" | shouldShowDevOptionGuide=").append(shouldShowGuide)
        }

        // 1) Android Logcat에 Samsung Now Bar 전용 마커 기록
        Log.i(SAMSUNG_NOW_BAR_LOGCAT_TAG, diagLine)

        // 2) Samsung Now Bar / OngoingActivity / FaceWidget / SystemUI Logcat 정밀 추출
        val nowBarCapture = captureSamsungNowBarLogcat(
            context = context,
            notificationId = notificationId,
            channelId = channelId,
            sinceEpochMs = logcatWindowStartMs
        )

        // 3) 진단 화면에서 사용할 지연 재확인 판정 스냅샷 갱신
        SamsungLiveUpdateGuide.recordDelayedVerdict(
            DelayedPromotionVerdict(
                notificationId = notificationId,
                sourceTag = sourceTag,
                checkedAtEpochMs = System.currentTimeMillis(),
                activeFound = activeFound,
                delayedFlagPromoted = delayedFlagPromoted,
                initialFlagPromoted = initialFlagPromoted,
                hasPromotableCharacteristics = effectiveHasPromotable,
                canPostPromoted = canPostPromotedForGuide,
                requestPromotedExtra = requestPromotedExtra,
                tier = tier,
                oneUiVersion = deviceProfile.oneUiVersion,
                sdkInt = deviceProfile.sdkInt,
                sdkIntFullFormatted = deviceProfile.sdkIntFullFormatted,
                developerOptionsEnabled = devOptionsEnabled,
                nowBarLogcatMatchedCount = nowBarCapture.matchedLines.size,
                shouldShowDevOptionGuide = shouldShowGuide
            )
        )

        // 4) 앱 로그 파일(PlaybackLogger)에 Samsung Now Bar 검증 요약 및 Logcat 라인 기록
        val loggerMsg = buildString {
            append(diagLine)
            append(" | nowBarLogcatMatched=").append(nowBarCapture.matchedLines.size)
            append(" (externalSystemTags=").append(nowBarCapture.externalSystemTagLineCount)
            append(", scanned=").append(nowBarCapture.totalScannedLines).append(')')
        }
        PlaybackLogger.logEventIfEnabled(context, "SAMSUNG_NOW_BAR_CHECK", loggerMsg)

        if (nowBarCapture.matchedLines.isNotEmpty()) {
            PlaybackLogger.appendSystemLogcatLines(
                context = context,
                tagPrefix = "SYS_LOGCAT_SAMSUNG_NOW_BAR",
                lines = nowBarCapture.matchedLines
            )
        } else {
            PlaybackLogger.logEventIfEnabled(
                context,
                "SAMSUNG_NOW_BAR_LOGCAT_EMPTY",
                "notifId=$notificationId | tier=$tier | scanned=${nowBarCapture.totalScannedLines} | " +
                    "외부 Samsung NowBar/OngoingActivity Logcat 미수신(UID 샌드박스 제한 시 adb dumpsys notification --noredact 병행 필요)"
            )
        }
    }

    /**
     * 로그 파일 내보내기(`PlaybackLogger.flushLogcatSnapshotToFile`) 시 삼성 기기에서만
     * Now Bar 관련 Logcat 라인을 동기 수집하여 반환합니다. 비삼성 기기에서는 빈 리스트를 반환합니다.
     */
    fun collectSamsungNowBarLinesForExport(context: Context): List<String> {
        val profile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(context)
        if (!SamsungLiveUpdateGuide.isSamsung(profile)) return emptyList()
        return runCatching {
            captureSamsungNowBarLogcat(context = context).matchedLines
        }.getOrDefault(emptyList())
    }

    fun isDeveloperOptionsEnabled(context: Context): Boolean? {
        return runCatching {
            val value = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                -1
            )
            when (value) {
                1 -> true
                0 -> false
                else -> null
            }
        }.getOrNull()
    }

    fun readSamsungOngoingActivityManifestMeta(context: Context): Boolean? {
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    context.packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(
                    context.packageName,
                    PackageManager.GET_META_DATA
                )
            }
            val meta = appInfo.metaData ?: return@runCatching null
            if (meta.containsKey(META_SAMSUNG_ONGOING_ACTIVITY)) {
                meta.getBoolean(META_SAMSUNG_ONGOING_ACTIVITY, false)
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * 기기에서 읽기 가능한 삼성 실시간 정보/Now Bar 관련 설정 키가 노출되는 경우에만
     * 관측 값을 문자열로 요약합니다. (비공개 키가 없으면 null 반환)
     */
    private fun readObservedSamsungLiveSettingSnapshot(context: Context): String? {
        val resolver = context.contentResolver
        val candidateKeys = listOf(
            "lockscreen_show_live_notifications",
            "now_bar_enabled",
            "show_live_notifications_for_all_apps",
            "live_notifications_for_all_apps"
        )
        val found = buildList {
            for (key in candidateKeys) {
                val value = runCatching { Settings.Secure.getString(resolver, key) }.getOrNull()
                    ?: runCatching { Settings.System.getString(resolver, key) }.getOrNull()
                    ?: runCatching { Settings.Global.getString(resolver, key) }.getOrNull()
                if (!value.isNullOrBlank()) {
                    add("$key=$value")
                }
            }
        }
        return found.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    fun captureSamsungNowBarLogcat(
        context: Context,
        notificationId: Int? = null,
        channelId: String? = null,
        sinceEpochMs: Long? = null,
        maxLines: Int = 600
    ): SamsungNowBarLogcatResult {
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

        val matched = ArrayList<String>(48)
        val seen = HashSet<String>(48)
        var externalSystemCount = 0
        var totalScanned = 0

        fun scanStream(stream: java.io.InputStream) {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    val trimmed = line.trimEnd()
                    totalScanned++
                    val parsed = LiveUpdateLogcatInspector.parseThreadtimeLine(trimmed)
                    if (parsed != null && isRelevantSamsungNowBarLog(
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
                        }
                    }
                    line = reader.readLine()
                }
            }
        }

        var proc: java.lang.Process? = null
        try {
            proc = Runtime.getRuntime().exec(cmd)
            scanStream(proc.inputStream)
        } catch (_: Exception) {
            try {
                proc?.destroy()
                proc = Runtime.getRuntime().exec(
                    arrayOf("logcat", "-d", "-v", "threadtime", "-t", maxLines.toString())
                )
                scanStream(proc.inputStream)
            } catch (_: Exception) {
            }
        } finally {
            runCatching { proc?.destroy() }
        }

        return SamsungNowBarLogcatResult(
            matchedLines = matched,
            externalSystemTagLineCount = externalSystemCount,
            totalScannedLines = totalScanned
        )
    }

    internal fun isSamsungNowBarTag(tag: String): Boolean {
        val clean = tag.trim()
        if (clean.isEmpty()) return false
        return SAMSUNG_NOW_BAR_TAG_PREFIXES.any { prefix ->
            clean.equals(prefix, ignoreCase = true) ||
                clean.startsWith(prefix, ignoreCase = true) ||
                clean.contains("NowBar", ignoreCase = true) ||
                clean.contains("OngoingActivity", ignoreCase = true) ||
                clean.contains("FaceWidget", ignoreCase = true) ||
                clean.contains("LiveNotification", ignoreCase = true) ||
                clean.contains("SubscreenNotification", ignoreCase = true)
        }
    }

    internal fun containsSamsungNowBarSignal(tag: String, message: String): Boolean {
        return SAMSUNG_NOW_BAR_KEYWORDS.any { kw ->
            message.contains(kw, ignoreCase = true) || tag.contains(kw, ignoreCase = true)
        }
    }

    internal fun isRelevantSamsungNowBarLog(
        parsed: ParsedLogcatLine,
        packageName: String,
        myPid: Int,
        myUid: Int,
        notificationIds: Set<Int>,
        channelIds: Set<String>
    ): Boolean {
        // PlaybackLogger 재귀 수집 방지
        if (parsed.tag.equals("PlaybackLogger", ignoreCase = true)) return false

        // Samsung Now Bar 전용 진단 마커는 무조건 포함
        if (parsed.tag.equals(SAMSUNG_NOW_BAR_LOGCAT_TAG, ignoreCase = true)) return true

        val isTargetTag = isSamsungNowBarTag(parsed.tag)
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
        val mentionsNowBarSignal = containsSamsungNowBarSignal(parsed.tag, msg)

        return when {
            isTargetTag && (mentionsPackage || mentionsChannel || mentionsUidOrPid) -> true
            isTargetTag && mentionsNotifId && mentionsNowBarSignal -> true
            parsed.pid == myPid && (isTargetTag || mentionsNowBarSignal) -> true
            mentionsPackage && mentionsNowBarSignal -> true
            else -> false
        }
    }
}
