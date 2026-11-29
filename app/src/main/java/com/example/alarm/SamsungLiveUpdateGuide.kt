package com.example.alarm

import android.content.Context
import com.example.utils.tr
import java.util.concurrent.ConcurrentHashMap

/**
 * 지연 재확인(T+1.5s) 시점에 확정된 Live Update / Now Bar 승격 판정 스냅샷.
 * 알림 게시 직후(T0)가 아니라 지연 재확인 결과를 단일 판정 근거로 통일하기 위해 보관합니다.
 */
data class DelayedPromotionVerdict(
    val notificationId: Int,
    val sourceTag: String,
    val checkedAtEpochMs: Long,
    val activeFound: Boolean,
    val delayedFlagPromoted: Boolean,
    val initialFlagPromoted: Boolean,
    val hasPromotableCharacteristics: Boolean,
    val canPostPromoted: Boolean?,
    val requestPromotedExtra: Boolean,
    val tier: SamsungLiveUpdateGuide.Tier,
    val oneUiVersion: String,
    val sdkInt: Int,
    val sdkIntFullFormatted: String,
    val developerOptionsEnabled: Boolean?,
    val nowBarLogcatMatchedCount: Int,
    val shouldShowDevOptionGuide: Boolean
)

/**
 * Samsung One UI (8.0 → 8.5 → 9.0+) Now Bar / Live Update 정책 판정 및 안내 전담 유틸리티.
 *
 * 순정 Android Live Update 로직을 건드리지 않고 삼성 One UI 단계 판정,
 * API 36.0 로그 전용 지연 재확인 여부, 개발자 옵션 안내 조건을 순수 함수로 관리합니다.
 * 36.1 전용 Notification.Builder 메서드는 이 파일에서 직접 호출하지 않습니다.
 */
object SamsungLiveUpdateGuide {

    enum class Tier {
        NOT_SAMSUNG,
        UNKNOWN,
        BEFORE_8,
        ONE_UI_8_0,
        ONE_UI_8_5,
        ONE_UI_9_PLUS
    }

    @Volatile
    var lastDelayedVerdict: DelayedPromotionVerdict? = null
        private set

    private val verdictsByNotificationId = ConcurrentHashMap<Int, DelayedPromotionVerdict>()

    fun recordDelayedVerdict(verdict: DelayedPromotionVerdict) {
        lastDelayedVerdict = verdict
        verdictsByNotificationId[verdict.notificationId] = verdict
    }

    fun getDelayedVerdict(notificationId: Int? = null): DelayedPromotionVerdict? {
        if (notificationId != null) {
            return verdictsByNotificationId[notificationId]
        }
        return lastDelayedVerdict
    }

    internal fun clearDelayedVerdictsForTest() {
        lastDelayedVerdict = null
        verdictsByNotificationId.clear()
    }

    fun isSamsung(profile: DeviceSystemProfile): Boolean =
        profile.manufacturer.equals("samsung", ignoreCase = true)

    /** DeviceSystemProfile.oneUiVersion 은 "8.0", "8.5", "9.0", "Unknown (Samsung)", "N/A" 등으로 전달됩니다. */
    fun tierOf(profile: DeviceSystemProfile): Tier {
        if (!isSamsung(profile)) return Tier.NOT_SAMSUNG
        return tierOfVersion(profile.oneUiVersion)
    }

    internal fun tierOfVersion(version: String): Tier {
        val parts = version.trim().split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return Tier.UNKNOWN
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return when {
            major < 8 -> Tier.BEFORE_8
            major == 8 && minor < 5 -> Tier.ONE_UI_8_0
            major == 8 -> Tier.ONE_UI_8_5
            else -> Tier.ONE_UI_9_PLUS
        }
    }

    /**
     * One UI 8.0 (API 36.0 추정) 등 승격 요청 API(`setRequestPromotedOngoing`)가 없는 SDK 36 삼성 기기에서
     * `android.requestPromotedOngoing` extra만으로 삼성 측 승격 플래그가 붙는지 확인하기 위한
     * 로그 전용 지연 재확인 실행 여부입니다. 순정 Android에서는 항상 false입니다.
     */
    fun shouldRunLogOnlyDelayedRecheck(
        profile: DeviceSystemProfile,
        canRequestPromotion: Boolean,
        sdkInt: Int
    ): Boolean {
        if (canRequestPromotion) return false
        if (sdkInt < 36) return false
        return tierOf(profile) != Tier.NOT_SAMSUNG
    }

    /**
     * 표준 요건(`hasPromotableCharacteristics`)은 충족했는데 지연 재확인에서도
     * `FLAG_PROMOTED_ONGOING`이 없으면 삼성 허용 계층(허용 목록 / 개발자 옵션) 때문일 가능성이 있습니다.
     *
     * @param canPostPromoted API 36.0에서는 의미가 없으므로 `null`로 전달하여 검사를 생략합니다.
     * @param delayedFlagPromoted 알림 직후(T0) 값이 아닌 지연 재확인 결과만 전달해야 합니다.
     */
    fun shouldShowDevOptionGuide(
        tier: Tier,
        hasPromotableCharacteristics: Boolean,
        canPostPromoted: Boolean?,
        delayedFlagPromoted: Boolean
    ): Boolean {
        if (tier == Tier.NOT_SAMSUNG || tier == Tier.BEFORE_8) return false
        if (delayedFlagPromoted) return false
        if (!hasPromotableCharacteristics) return false
        return canPostPromoted != false
    }

    fun policyStageLabel(tier: Tier): String = when (tier) {
        Tier.NOT_SAMSUNG -> "Non-Samsung (Standard Android)"
        Tier.BEFORE_8 -> "One UI < 8.0 (SDK <= 35 Normal Notification)"
        Tier.ONE_UI_8_0 -> "Stage 1: One UI 8.0 (SDK 36.0 unified 36.1 Live Update API + Samsung allow layer)"
        Tier.ONE_UI_8_5 -> "Stage 2: One UI 8.5 (SDK 36.1 Live Update API + Samsung allow layer)"
        Tier.ONE_UI_9_PLUS -> "Stage 3: One UI 9.0+ (cumulative + Dev option ON/OFF verification)"
        Tier.UNKNOWN -> "Samsung One UI (version unknown)"
    }

    fun displayTierBadge(tier: Tier, profile: DeviceSystemProfile): String = when (tier) {
        Tier.NOT_SAMSUNG -> "Android"
        Tier.UNKNOWN -> "Samsung One UI"
        else -> "One UI ${profile.oneUiVersion}"
    }

    fun guideTitle(context: Context): String = context.tr(
        "Samsung One UI Now Bar / 실시간 정보 안내",
        "Samsung One UI Now Bar / Live Notifications Guide"
    )

    fun guideText(context: Context): String = context.tr(
        "삼성 기기에서는 개발자 옵션의 \"모든 앱의 실시간 정보 보기\"를 켜야 " +
            "상태바와 Now Bar에 표시될 수 있습니다. (이 앱에서 대신 켤 수 없습니다)",
        "On Samsung devices, enable \"Live notifications for all apps\" in Developer options " +
            "for the status bar chip and Now Bar to appear. (The app cannot enable it for you.)"
    )

    fun fallbackToastText(context: Context): String = context.tr(
        "앱 알림 설정으로 이동했습니다. 삼성 기기에서 Now Bar가 보이지 않으면 개발자 옵션의 \"모든 앱의 실시간 정보 보기\"도 확인해 주세요.",
        "Opened app notification settings. On Samsung devices, also check \"Live notifications for all apps\" in Developer options."
    )

    fun devOptionsUnavailableToastText(context: Context): String = context.tr(
        "개발자 옵션이 꺼져 있어 바로 열 수 없습니다. 설정 > 휴대전화 정보 > 소프트웨어 정보에서 빌드번호를 7회 탭해 활성화해 주세요.",
        "Developer options are disabled. Enable them in Settings > About phone > Software information > tap Build number 7 times."
    )
}
