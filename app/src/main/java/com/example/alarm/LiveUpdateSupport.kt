package com.example.alarm

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import java.lang.reflect.Method

object LiveUpdateSupport {

    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    private const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"

    @Volatile
    private var reflectionInitialized = false
    private var canPostPromotedMethod: Method? = null
    private var setRequestPromotedOngoingMethod: Method? = null
    private var setShortCriticalTextStringMethod: Method? = null
    private var setShortCriticalTextCharSeqMethod: Method? = null
    private var isRequestPromotedOngoingMethod: Method? = null
    private var hasPromotableCharacteristicsMethod: Method? = null
    private var getShortCriticalTextMethod: Method? = null

    private fun ensureReflectionInitialized() {
        if (reflectionInitialized) return
        synchronized(this) {
            if (reflectionInitialized) return
            canPostPromotedMethod = runCatching {
                NotificationManager::class.java.getMethod("canPostPromotedNotifications")
            }.getOrNull()
            setRequestPromotedOngoingMethod = runCatching {
                Notification.Builder::class.java.getMethod(
                    "setRequestPromotedOngoing",
                    Boolean::class.javaPrimitiveType
                )
            }.getOrNull()
            setShortCriticalTextStringMethod = runCatching {
                Notification.Builder::class.java.getMethod(
                    "setShortCriticalText",
                    String::class.java
                )
            }.getOrNull()
            setShortCriticalTextCharSeqMethod = runCatching {
                Notification.Builder::class.java.getMethod(
                    "setShortCriticalText",
                    CharSequence::class.java
                )
            }.getOrNull()
            isRequestPromotedOngoingMethod = runCatching {
                Notification::class.java.getMethod("isRequestPromotedOngoing")
            }.getOrNull()
            hasPromotableCharacteristicsMethod = runCatching {
                Notification::class.java.getMethod("hasPromotableCharacteristics")
            }.getOrNull()
            getShortCriticalTextMethod = runCatching {
                Notification::class.java.getMethod("getShortCriticalText")
            }.getOrNull()
            reflectionInitialized = true
        }
    }

    /**
     * Live Update(ProgressStyle + Promoted Ongoing) 지원 여부.
     * - SDK 36.0, 36.1, 37+ : SDK 36.1 Live Update 코드 경로를 36.0까지 동일하게 확장 적용
     * - SDK 35 이하 : 일반 알림으로 분류
     */
    val isLiveUpdateSupported: Boolean
        get() = supportsLiveUpdate(Build.VERSION.SDK_INT)

    /** ProgressStyle, setShortCriticalText 사용 가능 (API 36.0 이상 통일, API 35 이하 일반 알림) */
    val hasProgressStyle: Boolean
        get() = supportsProgressStyle(Build.VERSION.SDK_INT)

    /**
     * Live Update 승격 요청 경로 활성화 여부.
     * SDK 36.1의 Live Update 코드를 SDK 36.0까지 그대로 확장하여 API 36 이상(36.0, 36.1, 37+)에서 동일하게 동작합니다.
     * SDK 35 이하만 일반 알림으로 분류됩니다.
     * 실제 36.0 프레임워크에 36.1 메서드가 없는 기기에서도 크래시하지 않도록
     * 아래 안전한 래퍼 메서드(`*Safely`)를 통해 호출합니다.
     */
    val canRequestPromotion: Boolean
        get() = supportsPromotion(Build.VERSION.SDK_INT)

    internal fun supportsLiveUpdate(sdkInt: Int): Boolean = sdkInt >= 36

    internal fun supportsProgressStyle(sdkInt: Int): Boolean = sdkInt >= 36

    internal fun supportsPromotion(sdkInt: Int): Boolean = sdkInt >= 36

    /** SDK 36.0~37+ 통합 안전한 승격 권한 조회 (LinkageError / NoSuchMethodError 방어) */
    fun canPostPromotedNotificationsSafely(nm: NotificationManager?): Boolean {
        if (!canRequestPromotion || nm == null) return false
        try {
            return nm.canPostPromotedNotifications()
        } catch (_: Throwable) {
            ensureReflectionInitialized()
            return try {
                (canPostPromotedMethod?.invoke(nm) as? Boolean) == true
            } catch (_: Throwable) {
                false
            }
        }
    }

    /** SDK 36.0~37+ 통합 안전한 승격 요청 설정 (직접 호출 실패 시 리플렉션 폴백) */
    fun applyRequestPromotedOngoingSafely(
        builder: Notification.Builder,
        request: Boolean = true
    ): Boolean {
        if (!canRequestPromotion) return false
        try {
            builder.setRequestPromotedOngoing(request)
            return true
        } catch (_: Throwable) {
            ensureReflectionInitialized()
            return try {
                val method = setRequestPromotedOngoingMethod ?: return false
                method.invoke(builder, request)
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    /** SDK 36.0~37+ 통합 안전한 상태바 칩 텍스트 설정 */
    fun applyShortCriticalTextSafely(
        builder: Notification.Builder,
        text: CharSequence
    ): Boolean {
        if (!hasProgressStyle) return false
        val textStr = text.toString()
        try {
            builder.setShortCriticalText(textStr)
            return true
        } catch (_: Throwable) {
            ensureReflectionInitialized()
            return try {
                when {
                    setShortCriticalTextStringMethod != null -> {
                        setShortCriticalTextStringMethod?.invoke(builder, textStr)
                        true
                    }
                    setShortCriticalTextCharSeqMethod != null -> {
                        setShortCriticalTextCharSeqMethod?.invoke(builder, text)
                        true
                    }
                    else -> false
                }
            } catch (_: Throwable) {
                false
            }
        }
    }

    /** SDK 36.0~37+ 통합 안전한 승격 요청 여부 조회 */
    fun isRequestPromotedOngoingSafely(notification: Notification): Boolean {
        val extraRequested = notification.extras?.getBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, false) == true
        if (!canRequestPromotion) return extraRequested
        return try {
            notification.isRequestPromotedOngoing() || extraRequested
        } catch (_: Throwable) {
            ensureReflectionInitialized()
            val reflected = try {
                (isRequestPromotedOngoingMethod?.invoke(notification) as? Boolean) == true
            } catch (_: Throwable) {
                false
            }
            reflected || extraRequested
        }
    }

    /** SDK 36.0~37+ 통합 안전한 hasPromotableCharacteristics 조회 */
    fun hasPromotableCharacteristicsSafely(notification: Notification): Boolean {
        if (!hasProgressStyle) return false
        return try {
            notification.hasPromotableCharacteristics()
        } catch (_: Throwable) {
            ensureReflectionInitialized()
            try {
                (hasPromotableCharacteristicsMethod?.invoke(notification) as? Boolean) == true
            } catch (_: Throwable) {
                false
            }
        }
    }

    /** SDK 36.0~37+ 통합 안전한 FLAG_PROMOTED_ONGOING 플래그 확인 */
    fun isPromotedOngoingFlagSet(notification: Notification): Boolean {
        return try {
            (notification.flags and Notification.FLAG_PROMOTED_ONGOING) != 0
        } catch (_: Throwable) {
            false
        }
    }

    /** SDK 36.0~37+ 통합 안전한 shortCriticalText 조회 */
    fun getShortCriticalTextSafely(notification: Notification): CharSequence? {
        val extraText = notification.extras?.getCharSequence(EXTRA_SHORT_CRITICAL_TEXT)
        if (!hasProgressStyle) return extraText
        return try {
            notification.shortCriticalText ?: extraText
        } catch (_: Throwable) {
            ensureReflectionInitialized()
            val reflected = try {
                getShortCriticalTextMethod?.invoke(notification) as? CharSequence
            } catch (_: Throwable) {
                null
            }
            reflected ?: extraText
        }
    }
}
