package com.example.alarm

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * 실시간 알림(Promoted Notification) 설정 및 개발자 옵션 이동 전담 런처.
 *
 * - Android 16+(`canRequestPromotion`, SDK 36.0/36.1 통일)에서는 승격 설정 인텐트를 우선 시도하고,
 *   삼성 One UI 등에서 해당 인텐트를 지원하지 않는 경우 앱 알림 설정으로 안전하게 폴백합니다.
 * - Android 패키지 가시성 제한으로 `resolveActivity`가 null을 반환할 수 있으므로
 *   `startActivity` 예외 여부로 성공/실패를 판별합니다.
 */
object LiveUpdateSettingsLauncher {

    enum class LaunchTarget {
        PROMOTED_SETTINGS,
        APP_NOTIFICATION_SETTINGS,
        FAILED
    }

    /** 승격 설정 → 앱 알림 설정 순으로 시도. 성공하면 true. */
    fun open(context: Context): Boolean = openWithResult(context) != LaunchTarget.FAILED

    /**
     * 승격 설정 → 앱 알림 설정 순으로 시도하고 실제 열린 대상을 반환합니다.
     * 삼성 기기에서 승격 설정 인텐트가 실패하여 앱 알림 설정으로 폴백된 경우
     * 진단 Logcat 및 PlaybackLogger에 기록합니다.
     */
    fun openWithResult(context: Context): LaunchTarget {
        val pkg = context.packageName
        val candidates = buildList {
            if (LiveUpdateSupport.canRequestPromotion) {
                add(
                    LaunchTarget.PROMOTED_SETTINGS to Intent("android.settings.MANAGE_APP_PROMOTED_NOTIFICATIONS")
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                )
                add(
                    LaunchTarget.PROMOTED_SETTINGS to Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                )
            }
            add(
                LaunchTarget.APP_NOTIFICATION_SETTINGS to Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            )
        }

        for ((target, intent) in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) {
                if (target == LaunchTarget.APP_NOTIFICATION_SETTINGS && LiveUpdateSupport.canRequestPromotion) {
                    val profile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(context)
                    if (SamsungLiveUpdateGuide.isSamsung(profile)) {
                        val msg = "SETTINGS_FALLBACK | promoted settings intent unavailable on Samsung " +
                            "(OneUI=${profile.oneUiVersion}, SDK_INT_FULL=${profile.sdkIntFullFormatted}) -> opened APP_NOTIFICATION_SETTINGS"
                        Log.i(SamsungNowBarLogcatBridge.SAMSUNG_NOW_BAR_LOGCAT_TAG, msg)
                        PlaybackLogger.logEventIfEnabled(context, "SAMSUNG_NOW_BAR_SETTINGS_FALLBACK", msg)
                    }
                }
                return target
            }
        }
        return LaunchTarget.FAILED
    }

    /**
     * 개발자 옵션 화면으로 이동합니다.
     * 개발자 모드가 꺼져 있으면 열리지 않을 수 있으며, 실패해도 호출부 안내 문구는 유지해야 합니다.
     */
    fun openDeveloperOptions(context: Context): Boolean {
        val opened = runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess

        val profile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(context)
        if (SamsungLiveUpdateGuide.isSamsung(profile)) {
            val msg = "OPEN_DEVELOPER_OPTIONS | opened=$opened | OneUI=${profile.oneUiVersion} | " +
                "devOptionsEnabled=${SamsungNowBarLogcatBridge.isDeveloperOptionsEnabled(context)}"
            Log.i(SamsungNowBarLogcatBridge.SAMSUNG_NOW_BAR_LOGCAT_TAG, msg)
            PlaybackLogger.logEventIfEnabled(context, "SAMSUNG_NOW_BAR_DEV_OPTIONS_OPEN", msg)
        }
        return opened
    }
}
