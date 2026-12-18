package com.example.ui.screens.timer

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 타종 설정(`csat_timer_custom_settings_v2`) 읽기/쓰기 전용 경량 스냅샷.
 *
 * - 실행 엔진([CsatTimerViewModel])을 생성하지 않고도 설정 요약, 예약 자동 시작 설정,
 *   볼륨, 화면 켜짐 유지 등 타종 설정 상태를 관찰·갱신할 수 있게 합니다.
 */
data class CsatSettingsSnapshot(
    val activePresetId: String = "kor",
    val bellVolume: Float = 0.85f,
    val englishVolume: Float = 0.9f,
    val keepScreenOn: Boolean = true,
    val scheduledStartHm: String = "08:40",
    val scheduledStartActive: Boolean = false,
    val timetableMode: String = "FULL"
)

/**
 * Application 범위 경량 타종 설정 저장소 (설계서 §4 R2).
 *
 * - [CsatTimerViewModel.PREFS_NAME]과 동일한 SharedPreferences를 단일 원본으로 사용하며
 *   변경 리스너를 통해 다중 Activity 간 설정 변경을 즉시 동기화합니다.
 */
class CsatSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, Context.MODE_PRIVATE)

    private val _snapshot = MutableStateFlow(readSnapshot())
    val snapshot: StateFlow<CsatSettingsSnapshot> = _snapshot.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _snapshot.value = readSnapshot()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun readSnapshot(): CsatSettingsSnapshot = CsatSettingsSnapshot(
        activePresetId = prefs.getString("activePresetId", "kor") ?: "kor",
        bellVolume = prefs.getFloat("bellVolume", 0.85f).coerceIn(0f, 1f),
        englishVolume = prefs.getFloat("englishVolume", 0.9f).coerceIn(0f, 1f),
        keepScreenOn = prefs.getBoolean("keepScreenOn", true),
        scheduledStartHm = prefs.getString("scheduledStartHm", "08:40") ?: "08:40",
        scheduledStartActive = prefs.getBoolean("scheduledStartActive", false),
        timetableMode = prefs.getString("timetableMode", "FULL") ?: "FULL"
    )

    fun setScheduledStart(hm: String, active: Boolean) {
        prefs.edit()
            .putString("scheduledStartHm", hm)
            .putBoolean("scheduledStartActive", active)
            .apply()
        _snapshot.value = readSnapshot()
    }

    fun setBellVolume(volume: Float) {
        prefs.edit().putFloat("bellVolume", volume.coerceIn(0f, 1f)).apply()
        _snapshot.value = readSnapshot()
    }

    fun setEnglishVolume(volume: Float) {
        prefs.edit().putFloat("englishVolume", volume.coerceIn(0f, 1f)).apply()
        _snapshot.value = readSnapshot()
    }

    fun setKeepScreenOn(enabled: Boolean) {
        prefs.edit().putBoolean("keepScreenOn", enabled).apply()
        _snapshot.value = readSnapshot()
    }

    fun setTimetableMode(mode: String) {
        prefs.edit().putString("timetableMode", mode).apply()
        _snapshot.value = readSnapshot()
    }
}
