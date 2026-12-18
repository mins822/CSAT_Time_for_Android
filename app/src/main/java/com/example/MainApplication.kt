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

        // 0. 시작 경로에서 읽는 SharedPreferences 파일의 디스크 로드를 먼저 병렬로 시작합니다.
        //    getSharedPreferences()는 백그라운드 스레드에서 로드를 시작하고 즉시 반환(비차단)하므로,
        //    이후 initLogger()/ViewModel 초기화의 첫 읽기가 파일별 순차 로드가 아닌 병렬 로드를 기다립니다.
        getSharedPreferences(com.example.ui.screens.timer.CsatTimerViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        getSharedPreferences("app_settings", Context.MODE_PRIVATE)

        // 1. Initialize PlaybackLogger System Cache & Settings (최소 필수 전역 초기화만 수행)
        PlaybackLogger.initLogger(this)

        // 1-b. 0단계: 공용 DI 컨테이너 객체만 지연 준비 (학습/타이머 IO 초기화는 각 진입점 requires에서 수행)
        com.example.data.local.AppContainer.get(this)

        // 2. Check First Launch vs Subsequent Launch
        val prefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val isFirstLaunch = prefs.getBoolean("is_first_launch_done", false)
        if (!isFirstLaunch) {
            prefs.edit().putBoolean("is_first_launch_done", true).apply()
            if (PlaybackLogger.isAnyLoggingActive()) {
                PlaybackLogger.logEventIfEnabled(
                    this,
                    "APP_FIRST_LAUNCH_DETECTED",
                    "앱 최초 실행(First Launch) 감지! (장치: ${Build.MANUFACTURER} ${Build.MODEL}, Android SDK: ${Build.VERSION.SDK_INT}, 앱 버전: ${BuildConfig.VERSION_NAME})"
                )
            }
        } else if (PlaybackLogger.isAnyLoggingActive()) {
            PlaybackLogger.logEventIfEnabled(
                this,
                "APP_PROCESS_START",
                "앱 프로세스 실행 (Application onCreate) - 기존 사용자 론칭 (Android SDK: ${Build.VERSION.SDK_INT})"
            )
        }
    }
}
