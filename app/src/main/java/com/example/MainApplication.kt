package com.example

import android.app.Application
import android.content.Context
import android.os.Build
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.util.LruCache
import com.example.alarm.PlaybackLogger

class MainApplication : Application(), ComponentCallbacks2 {

    private val bitmapCache = object : LruCache<String, Bitmap>(cacheSizeKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                bitmapCache.evictAll()
            }

            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                bitmapCache.trimToSize(maxOf(1, bitmapCache.maxSize() / 2))
            }

            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                bitmapCache.evictAll()
            }
        }
    }

    private fun cacheSizeKb(): Int {
        return (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    }

    override fun onCreate() {
        super.onCreate()
        
        // 1. Initialize PlaybackLogger System Cache & Settings (최소 필수 전역 초기화만 수행)
        PlaybackLogger.initLogger(this)
        com.example.billing.PremiumBillingManager.init(this)
        // Vulkan 역량 감지·SPIR-V 셰이더 사전 컴파일·ClothLift 공용 셰이더 생성은
        // MainActivity 첫 프레임 표시 이후 저우선순위 백그라운드 단계로 분리합니다.

        // 2. Check First Launch vs Subsequent Launch
        val prefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val isFirstLaunch = prefs.getBoolean("is_first_launch_done", false)
        if (!isFirstLaunch) {
            prefs.edit().putBoolean("is_first_launch_done", true).apply()
            PlaybackLogger.logEventIfEnabled(
                this,
                "APP_FIRST_LAUNCH_DETECTED",
                "앱 최초 실행(First Launch) 감지! (장치: ${Build.MANUFACTURER} ${Build.MODEL}, Android SDK: ${Build.VERSION.SDK_INT}, 앱 버전: ${getAppVersionName()})"
            )
        } else {
            PlaybackLogger.logEventIfEnabled(
                this,
                "APP_PROCESS_START",
                "앱 프로세스 실행 (Application onCreate) - 기존 사용자 론칭 (Android SDK: ${Build.VERSION.SDK_INT})"
            )
        }
    }

    private fun getAppVersionName(): String {
        return try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            pInfo.versionName ?: "1.0.0"
        } catch (e: Exception) {
            "1.0.0"
        }
    }
}
