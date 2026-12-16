package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * `app_settings` SharedPreferences를 감싸는 공용 설정 파사드.
 *
 * - 기존 저장소(`app_settings`)와 키를 그대로 유지하여 백그라운드 서비스
 *   (`AlarmExecutionService`, `TimerWakeLockService`, `AudioDeviceResolver` 등)의
 *   동기식 읽기와 100% 호환됩니다.
 * - 여러 Activity가 동시에 같은 설정을 구독·갱신할 수 있도록 StateFlow / callbackFlow를 제공합니다.
 */
class AppSettingsRepository(context: Context) {

    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(readThemeMode())
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(readDynamicColorEnabled())
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    private val _progressAllDisplayMode = MutableStateFlow(readProgressAllDisplayMode())
    val progressAllDisplayMode: StateFlow<ProgressAllDisplayMode> = _progressAllDisplayMode.asStateFlow()

    private val _progressPrimaryFirstType = MutableStateFlow(readProgressPrimaryFirstType())
    val progressPrimaryFirstType: StateFlow<MaterialType> = _progressPrimaryFirstType.asStateFlow()

    private val _rememberGroupTimeoutMinutes = MutableStateFlow(readRememberGroupTimeoutMinutes())
    val rememberGroupTimeoutMinutes: StateFlow<Int> = _rememberGroupTimeoutMinutes.asStateFlow()

    private val _enableTempSaveSettings = MutableStateFlow(readEnableTempSaveSettings())
    val enableTempSaveSettings: StateFlow<Boolean> = _enableTempSaveSettings.asStateFlow()

    private val _liveNotificationsEnabled = MutableStateFlow(readLiveNotificationsEnabled())
    val liveNotificationsEnabled: StateFlow<Boolean> = _liveNotificationsEnabled.asStateFlow()

    private val _devDisableLiveNotifications = MutableStateFlow(readDevDisableLiveNotifications())
    val devDisableLiveNotifications: StateFlow<Boolean> = _devDisableLiveNotifications.asStateFlow()

    private val _blockNotificationSettingsRedirect = MutableStateFlow(readBlockNotificationSettingsRedirect())
    val blockNotificationSettingsRedirect: StateFlow<Boolean> = _blockNotificationSettingsRedirect.asStateFlow()

    private val _developerModeEnabled = MutableStateFlow(readDeveloperModeEnabled())
    val developerModeEnabled: StateFlow<Boolean> = _developerModeEnabled.asStateFlow()

    private val _defaultVibrate = MutableStateFlow(readDefaultVibrate())
    val defaultVibrate: StateFlow<Boolean> = _defaultVibrate.asStateFlow()

    private val _defaultVolume = MutableStateFlow(readDefaultVolume())
    val defaultVolume: StateFlow<Float> = _defaultVolume.asStateFlow()

    // SharedPreferences는 리스너를 WeakReference로 보관하므로 강한 참조 유지 필수
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            null -> refreshAll()
            KEY_THEME_MODE -> _themeMode.value = readThemeMode()
            KEY_DYNAMIC_COLOR -> _dynamicColorEnabled.value = readDynamicColorEnabled()
            KEY_PROGRESS_ALL_DISPLAY_MODE -> _progressAllDisplayMode.value = readProgressAllDisplayMode()
            KEY_PROGRESS_PRIMARY_FIRST_TYPE -> _progressPrimaryFirstType.value = readProgressPrimaryFirstType()
            KEY_REMEMBER_GROUP_TIMEOUT -> _rememberGroupTimeoutMinutes.value = readRememberGroupTimeoutMinutes()
            KEY_ENABLE_TEMP_SAVE -> _enableTempSaveSettings.value = readEnableTempSaveSettings()
            KEY_LIVE_NOTIFICATIONS_ENABLED -> _liveNotificationsEnabled.value = readLiveNotificationsEnabled()
            KEY_DEV_DISABLE_LIVE_NOTIFICATIONS -> _devDisableLiveNotifications.value = readDevDisableLiveNotifications()
            KEY_BLOCK_NOTIFICATION_REDIRECT -> _blockNotificationSettingsRedirect.value = readBlockNotificationSettingsRedirect()
            KEY_DEVELOPER_MODE -> _developerModeEnabled.value = readDeveloperModeEnabled()
            KEY_DEFAULT_VIBRATE -> _defaultVibrate.value = readDefaultVibrate()
            KEY_DEFAULT_VOLUME -> _defaultVolume.value = readDefaultVolume()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun refreshAll() {
        _themeMode.value = readThemeMode()
        _dynamicColorEnabled.value = readDynamicColorEnabled()
        _progressAllDisplayMode.value = readProgressAllDisplayMode()
        _progressPrimaryFirstType.value = readProgressPrimaryFirstType()
        _rememberGroupTimeoutMinutes.value = readRememberGroupTimeoutMinutes()
        _enableTempSaveSettings.value = readEnableTempSaveSettings()
        _liveNotificationsEnabled.value = readLiveNotificationsEnabled()
        _devDisableLiveNotifications.value = readDevDisableLiveNotifications()
        _blockNotificationSettingsRedirect.value = readBlockNotificationSettingsRedirect()
        _developerModeEnabled.value = readDeveloperModeEnabled()
        _defaultVibrate.value = readDefaultVibrate()
        _defaultVolume.value = readDefaultVolume()
    }

    fun <T> observeKey(targetKey: String, reader: (SharedPreferences) -> T): Flow<T> = callbackFlow {
        trySend(reader(prefs))
        val cb = SharedPreferences.OnSharedPreferenceChangeListener { sp, changedKey ->
            if (changedKey == null || changedKey == targetKey) {
                trySend(reader(sp))
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(cb)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(cb) }
    }.distinctUntilChanged()

    private fun readThemeMode(): Int = prefs.getInt(KEY_THEME_MODE, 0)
    private fun readDynamicColorEnabled(): Boolean = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
    private fun readProgressAllDisplayMode(): ProgressAllDisplayMode =
        ProgressAllDisplayMode.fromKey(prefs.getString(KEY_PROGRESS_ALL_DISPLAY_MODE, ProgressAllDisplayMode.SIDE_BY_SIDE.name))
    private fun readProgressPrimaryFirstType(): MaterialType = runCatching {
        MaterialType.valueOf(
            prefs.getString(KEY_PROGRESS_PRIMARY_FIRST_TYPE, MaterialType.COURSE.name)
                ?: MaterialType.COURSE.name
        )
    }.getOrDefault(MaterialType.COURSE)
    private fun readRememberGroupTimeoutMinutes(): Int = prefs.getInt(KEY_REMEMBER_GROUP_TIMEOUT, 5)
    private fun readEnableTempSaveSettings(): Boolean = prefs.getBoolean(KEY_ENABLE_TEMP_SAVE, true)
    private fun readLiveNotificationsEnabled(): Boolean = prefs.getBoolean(KEY_LIVE_NOTIFICATIONS_ENABLED, true)
    private fun readDevDisableLiveNotifications(): Boolean = prefs.getBoolean(KEY_DEV_DISABLE_LIVE_NOTIFICATIONS, false)
    private fun readBlockNotificationSettingsRedirect(): Boolean = prefs.getBoolean(KEY_BLOCK_NOTIFICATION_REDIRECT, false)
    private fun readDeveloperModeEnabled(): Boolean = prefs.getBoolean(KEY_DEVELOPER_MODE, false)
    private fun readDefaultVibrate(): Boolean = prefs.getBoolean(KEY_DEFAULT_VIBRATE, true)
    private fun readDefaultVolume(): Float = prefs.getFloat(KEY_DEFAULT_VOLUME, 0.8f)

    fun setThemeMode(mode: Int) {
        _themeMode.value = mode
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply()
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        _dynamicColorEnabled.value = enabled
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
    }

    fun setProgressAllDisplayMode(mode: ProgressAllDisplayMode) {
        _progressAllDisplayMode.value = mode
        prefs.edit().putString(KEY_PROGRESS_ALL_DISPLAY_MODE, mode.name).apply()
    }

    fun setProgressPrimaryFirstType(type: MaterialType) {
        _progressPrimaryFirstType.value = type
        prefs.edit().putString(KEY_PROGRESS_PRIMARY_FIRST_TYPE, type.name).apply()
    }

    fun setRememberGroupTimeoutMinutes(minutes: Int) {
        _rememberGroupTimeoutMinutes.value = minutes
        prefs.edit().putInt(KEY_REMEMBER_GROUP_TIMEOUT, minutes).apply()
    }

    fun setEnableTempSaveSettings(enabled: Boolean) {
        _enableTempSaveSettings.value = enabled
        prefs.edit().putBoolean(KEY_ENABLE_TEMP_SAVE, enabled).apply()
    }

    fun setLiveNotificationsEnabled(enabled: Boolean) {
        _liveNotificationsEnabled.value = enabled
        prefs.edit().putBoolean(KEY_LIVE_NOTIFICATIONS_ENABLED, enabled).apply()
    }

    fun setDevDisableLiveNotifications(enabled: Boolean) {
        _devDisableLiveNotifications.value = enabled
        prefs.edit().putBoolean(KEY_DEV_DISABLE_LIVE_NOTIFICATIONS, enabled).apply()
    }

    fun setBlockNotificationSettingsRedirect(enabled: Boolean) {
        _blockNotificationSettingsRedirect.value = enabled
        prefs.edit().putBoolean(KEY_BLOCK_NOTIFICATION_REDIRECT, enabled).apply()
    }

    fun setDeveloperModeEnabled(enabled: Boolean) {
        _developerModeEnabled.value = enabled
        prefs.edit().putBoolean(KEY_DEVELOPER_MODE, enabled).apply()
    }

    fun setDefaultVibrate(enabled: Boolean) {
        _defaultVibrate.value = enabled
        prefs.edit().putBoolean(KEY_DEFAULT_VIBRATE, enabled).apply()
    }

    fun setDefaultVolume(volume: Float) {
        _defaultVolume.value = volume
        prefs.edit().putFloat(KEY_DEFAULT_VOLUME, volume).apply()
    }

    fun getSortOption(groupId: Long?): String {
        val key = "schedule_sort_group_${groupId ?: -1L}"
        return prefs.getString(key, "TIME_ASC") ?: "TIME_ASC"
    }

    fun setSortOption(groupId: Long?, sortOptionName: String) {
        val key = "schedule_sort_group_${groupId ?: -1L}"
        prefs.edit().putString(key, sortOptionName).apply()
    }

    companion object {
        const val PREFS_NAME = "app_settings"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_DYNAMIC_COLOR = "dynamicColorEnabled"
        const val KEY_PROGRESS_ALL_DISPLAY_MODE = "progressAllDisplayMode"
        const val KEY_PROGRESS_PRIMARY_FIRST_TYPE = "progressPrimaryFirstType"
        const val KEY_REMEMBER_GROUP_TIMEOUT = "rememberGroupTimeoutMinutes"
        const val KEY_ENABLE_TEMP_SAVE = "enableTempSaveSettings"
        const val KEY_LIVE_NOTIFICATIONS_ENABLED = "live_notifications_enabled"
        const val KEY_DEV_DISABLE_LIVE_NOTIFICATIONS = "dev_disable_live_notifications"
        const val KEY_BLOCK_NOTIFICATION_REDIRECT = "block_notification_settings_redirect"
        const val KEY_DEVELOPER_MODE = "developer_mode_enabled"
        const val KEY_DEFAULT_VIBRATE = "defaultVibrate"
        const val KEY_DEFAULT_VOLUME = "defaultVolume"
    }
}
