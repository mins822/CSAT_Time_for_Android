package com.example.data.backup.settings

import android.content.SharedPreferences
import android.util.Log
import com.example.data.repository.AppSettingsRepository
import com.example.data.repository.ScheduleDraftRepository
import com.example.ui.screens.timer.CsatTimerViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import java.util.Locale

enum class SettingScope {
    PORTABLE,
    DEVICE,
    TRANSIENT
}

enum class SettingValueType(val wireName: String) {
    INT("int"),
    LONG("long"),
    FLOAT("float"),
    BOOLEAN("boolean"),
    STRING("string"),
    STRING_SET("stringSet");

    companion object {
        fun fromWireName(raw: String?): SettingValueType? =
            entries.firstOrNull { it.wireName == raw }
    }
}

data class TypedSettingEntry(
    val key: String,
    val type: String,
    val value: JsonElement
)

data class SettingKeyRule(
    val key: String,
    val scope: SettingScope,
    val expectedType: SettingValueType? = null
)

/**
 * SharedPreferences 키의 이식성(scope)과 값 검증 규칙의 단일 선언 지점.
 *
 * - 등록되지 않은 키는 **내보내지 않으며** 디버그 로그만 남깁니다.
 * - `google_play_premium_*` 결제 관련 키와 개발자/임시 키는 어떤 경우에도 내보내지 않습니다.
 */
object SettingsKeyRegistry {
    private const val TAG = "SettingsKeyRegistry"

    private val APP_RULES: Map<String, SettingKeyRule> = buildMap {
        fun add(key: String, scope: SettingScope, type: SettingValueType? = null) {
            put(key, SettingKeyRule(key, scope, type))
        }

        // --- PORTABLE (다른 기기로 옮겨도 의미 있는 영구 설정) ---
        add(AppSettingsRepository.KEY_THEME_MODE, SettingScope.PORTABLE, SettingValueType.INT)
        add(AppSettingsRepository.KEY_DYNAMIC_COLOR, SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_PROGRESS_ALL_DISPLAY_MODE, SettingScope.PORTABLE, SettingValueType.STRING)
        add(AppSettingsRepository.KEY_PROGRESS_PRIMARY_FIRST_TYPE, SettingScope.PORTABLE, SettingValueType.STRING)
        add(AppSettingsRepository.KEY_REMEMBER_GROUP_TIMEOUT, SettingScope.PORTABLE, SettingValueType.INT)
        add(AppSettingsRepository.KEY_ENABLE_TEMP_SAVE, SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_LIVE_NOTIFICATIONS_ENABLED, SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_DEFAULT_VIBRATE, SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_DEFAULT_VOLUME, SettingScope.PORTABLE, SettingValueType.FLOAT)
        add(AppSettingsRepository.KEY_STUDY_GOAL_REACHED_ALERT, SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_MOCK_EXAM_LOG_RANGE, SettingScope.PORTABLE, SettingValueType.STRING)
        add("ambientEnabled", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("ambientIntensity", SettingScope.PORTABLE, SettingValueType.FLOAT)
        add("ambientColorPalette", SettingScope.PORTABLE, SettingValueType.INT)
        add("enableHapticOnToggle", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("timetableMode", SettingScope.PORTABLE, SettingValueType.STRING)
        add("globalSearchEnabled", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("gestureSearchEnabled", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("delay_absolute_keep_interval", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("auto_select_am_pm_in_editor", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("audio_stream_usage_mode", SettingScope.PORTABLE, SettingValueType.STRING)
        add("show_bt_mac_in_editor", SettingScope.PORTABLE, SettingValueType.BOOLEAN)

        // --- DEVICE (기기 종속 / 민감 / 개발자 / 로깅) ---
        add("backupExportPath", SettingScope.DEVICE, SettingValueType.STRING)
        add("is_first_launch_done", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("current_log_file_name", SettingScope.DEVICE, SettingValueType.STRING)
        add("progress_json_v2_migrated_to_room", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("android.requestPromotedOngoing", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("playback_logging_enabled", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("playback_logging_append", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("playback_logging_active", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_DEVELOPER_MODE, SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_DEV_DISABLE_LIVE_NOTIFICATIONS, SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add(AppSettingsRepository.KEY_BLOCK_NOTIFICATION_REDIRECT, SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("test_group_position_mode", SettingScope.DEVICE, SettingValueType.STRING)
        add("google_play_premium_entitled", SettingScope.DEVICE, SettingValueType.BOOLEAN)
        add("google_play_premium_purchase_token", SettingScope.DEVICE, SettingValueType.STRING)

        // --- TRANSIENT (화면 위치 / 펼침 상태 / 초안) ---
        add("active_tab_index", SettingScope.TRANSIENT, SettingValueType.INT)
        add("last_tab_index", SettingScope.TRANSIENT, SettingValueType.INT)
        add("selected_tab", SettingScope.TRANSIENT, SettingValueType.INT)
        add("start_tab", SettingScope.TRANSIENT, SettingValueType.INT)
        add("settings_selected_category", SettingScope.TRANSIENT, SettingValueType.STRING)
        add("mobile_settings_detail_category", SettingScope.TRANSIENT, SettingValueType.STRING)
        add("pending_settings_scroll_index", SettingScope.TRANSIENT, SettingValueType.INT)
        add("isSidebarExpanded", SettingScope.TRANSIENT, SettingValueType.BOOLEAN)
        add("last_selected_group_id", SettingScope.TRANSIENT, SettingValueType.LONG)
        add("last_selected_group_timestamp", SettingScope.TRANSIENT, SettingValueType.LONG)
        add("last_active_default_vibrate", SettingScope.TRANSIENT, SettingValueType.BOOLEAN)
        add("last_active_enable_haptic", SettingScope.TRANSIENT, SettingValueType.BOOLEAN)
        add("timetableOptCollapsed", SettingScope.TRANSIENT, SettingValueType.BOOLEAN)
        add("speed_dial_expanded", SettingScope.TRANSIENT, SettingValueType.BOOLEAN)
        add("all_services_expanded_categories", SettingScope.TRANSIENT, SettingValueType.STRING)
        add(ScheduleDraftRepository.KEY_SCHEDULE_DRAFT_V1, SettingScope.TRANSIENT, SettingValueType.STRING)
    }

    private val TIMER_RULES: Map<String, SettingKeyRule> = buildMap {
        fun add(key: String, scope: SettingScope, type: SettingValueType? = null) {
            put(key, SettingKeyRule(key, scope, type))
        }

        // --- PORTABLE ---
        add("customConfig", SettingScope.PORTABLE, SettingValueType.STRING)
        add("bookmarks", SettingScope.PORTABLE, SettingValueType.STRING)
        add("bookmarkFolders", SettingScope.PORTABLE, SettingValueType.STRING)
        add("activeBookmarkFolderId", SettingScope.PORTABLE, SettingValueType.STRING)
        add("themePref", SettingScope.PORTABLE, SettingValueType.STRING)
        add("bellVolume", SettingScope.PORTABLE, SettingValueType.FLOAT)
        add("englishVolume", SettingScope.PORTABLE, SettingValueType.FLOAT)
        add("keepScreenOn", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("mainBellBlurAnim", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("prepBellBlurAnim", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("scheduledStartHm", SettingScope.PORTABLE, SettingValueType.STRING)
        add("scheduledStartActive", SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("examHallSettings", SettingScope.PORTABLE, SettingValueType.STRING)
        add(CsatTimerViewModel.KEY_EXAM_HALL_ENABLED, SettingScope.PORTABLE, SettingValueType.BOOLEAN)
        add("timetableMode", SettingScope.PORTABLE, SettingValueType.STRING)

        // --- DEVICE / TRANSIENT ---
        add("bellSchemaVersion", SettingScope.DEVICE, SettingValueType.INT)
        add("activePresetId", SettingScope.TRANSIENT, SettingValueType.STRING)
        add("timetableOptCollapsed", SettingScope.TRANSIENT, SettingValueType.BOOLEAN)
    }

    private val VALID_TIMER_THEMES = setOf("auto", "light", "dark", "sepia")
    private val HM_REGEX = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")

    fun scopeFor(prefsName: String, key: String): SettingScope? {
        if (key.startsWith("google_play_premium_")) return SettingScope.DEVICE
        if (key.startsWith("nav_screen_") || key.startsWith("dev_quick_nav_") || key.startsWith("last_active_")) {
            return SettingScope.TRANSIENT
        }
        if (key.startsWith("schedule_sort_group_") || key.startsWith("log_category_")) {
            return SettingScope.DEVICE
        }
        val rules = when (prefsName) {
            AppSettingsRepository.PREFS_NAME -> APP_RULES
            CsatTimerViewModel.PREFS_NAME -> TIMER_RULES
            else -> emptyMap()
        }
        return rules[key]?.scope
    }

    fun expectedTypeFor(prefsName: String, key: String): SettingValueType? {
        val rules = when (prefsName) {
            AppSettingsRepository.PREFS_NAME -> APP_RULES
            CsatTimerViewModel.PREFS_NAME -> TIMER_RULES
            else -> emptyMap()
        }
        return rules[key]?.expectedType
    }

    fun isPortable(prefsName: String, key: String): Boolean {
        if (key.startsWith("google_play_premium_")) return false
        val scope = scopeFor(prefsName, key)
        if (scope == null) {
            runCatching { Log.d(TAG, "Unregistered setting key skipped in [$prefsName]: $key") }
            return false
        }
        return scope == SettingScope.PORTABLE
    }

    /**
     * SharedPreferences의 PORTABLE 키만 타입이 명시된 [TypedSettingEntry] 리스트로 직렬화합니다.
     */
    fun exportPortableEntries(prefsName: String, prefs: SharedPreferences): List<TypedSettingEntry> =
        exportPortableEntriesFromMap(prefsName, prefs.all)

    fun exportPortableEntriesFromMap(
        prefsName: String,
        allEntries: Map<String, *>
    ): List<TypedSettingEntry> {
        val out = mutableListOf<TypedSettingEntry>()
        allEntries.keys.sorted().forEach { key ->
            if (!isPortable(prefsName, key)) return@forEach
            val raw = allEntries[key] ?: return@forEach
            val typed = toTypedEntry(key, raw) ?: return@forEach
            out.add(typed)
        }
        return out
    }

    /**
     * 구버전(v1~v3) 타입 미표기 설정 맵을 키 규칙으로 [TypedSettingEntry] 리스트로 변환합니다.
     */
    fun convertLegacySettingsMap(
        prefsName: String,
        raw: Map<String, Any?>?
    ): List<TypedSettingEntry> {
        if (raw == null) return emptyList()
        val out = mutableListOf<TypedSettingEntry>()
        raw.keys.sorted().forEach { key ->
            if (!isPortable(prefsName, key)) return@forEach
            val value = raw[key] ?: return@forEach
            val expected = expectedTypeFor(prefsName, key)
            val entry = if (expected != null) {
                coerceToTypedEntry(key, expected, value)
            } else {
                toTypedEntry(key, value)
            }
            if (entry != null) {
                out.add(entry)
            }
        }
        return out
    }

    fun toTypedEntry(key: String, raw: Any): TypedSettingEntry? = when (raw) {
        is Int -> TypedSettingEntry(key, SettingValueType.INT.wireName, JsonPrimitive(raw))
        is Long -> TypedSettingEntry(key, SettingValueType.LONG.wireName, JsonPrimitive(raw))
        is Float -> if (raw.isNaN() || raw.isInfinite()) null else TypedSettingEntry(key, SettingValueType.FLOAT.wireName, JsonPrimitive(raw))
        is Double -> {
            if (raw.isNaN() || raw.isInfinite()) null
            else TypedSettingEntry(key, SettingValueType.FLOAT.wireName, JsonPrimitive(raw.toFloat()))
        }
        is Boolean -> TypedSettingEntry(key, SettingValueType.BOOLEAN.wireName, JsonPrimitive(raw))
        is String -> TypedSettingEntry(key, SettingValueType.STRING.wireName, JsonPrimitive(raw))
        is Set<*> -> {
            val arr = JsonArray()
            raw.forEach { if (it is String) arr.add(it) }
            TypedSettingEntry(key, SettingValueType.STRING_SET.wireName, arr)
        }
        is List<*> -> {
            val arr = JsonArray()
            raw.forEach { if (it is String) arr.add(it) }
            TypedSettingEntry(key, SettingValueType.STRING_SET.wireName, arr)
        }
        else -> null
    }

    private fun coerceToTypedEntry(
        key: String,
        expected: SettingValueType,
        raw: Any
    ): TypedSettingEntry? = when (expected) {
        SettingValueType.INT -> when (raw) {
            is Number -> TypedSettingEntry(key, expected.wireName, JsonPrimitive(raw.toInt()))
            is String -> raw.toIntOrNull()?.let { TypedSettingEntry(key, expected.wireName, JsonPrimitive(it)) }
            else -> null
        }
        SettingValueType.LONG -> when (raw) {
            is Number -> TypedSettingEntry(key, expected.wireName, JsonPrimitive(raw.toLong()))
            is String -> raw.toLongOrNull()?.let { TypedSettingEntry(key, expected.wireName, JsonPrimitive(it)) }
            else -> null
        }
        SettingValueType.FLOAT -> when (raw) {
            is Number -> {
                val f = raw.toFloat()
                if (f.isNaN() || f.isInfinite()) null else TypedSettingEntry(key, expected.wireName, JsonPrimitive(f))
            }
            is String -> raw.toFloatOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
                ?.let { TypedSettingEntry(key, expected.wireName, JsonPrimitive(it)) }
            else -> null
        }
        SettingValueType.BOOLEAN -> when (raw) {
            is Boolean -> TypedSettingEntry(key, expected.wireName, JsonPrimitive(raw))
            is String -> raw.toBooleanStrictOrNull()?.let { TypedSettingEntry(key, expected.wireName, JsonPrimitive(it)) }
            else -> null
        }
        SettingValueType.STRING -> (raw as? String)?.let {
            TypedSettingEntry(key, expected.wireName, JsonPrimitive(it))
        }
        SettingValueType.STRING_SET -> {
            val strings: List<String>? = when (raw) {
                is Set<*> -> raw.filterIsInstance<String>()
                is List<*> -> raw.filterIsInstance<String>()
                else -> null
            }
            strings?.let { list ->
                val arr = JsonArray().apply { list.forEach { add(it) } }
                TypedSettingEntry(key, expected.wireName, arr)
            }
        }
    }

    /**
     * 복원 시 단일 [TypedSettingEntry]를 검증·범위 보정하여 [SharedPreferences.Editor]에 기록합니다.
     * 반환값은 실제 기록 여부입니다.
     */
    fun applyEntry(
        prefsName: String,
        entry: TypedSettingEntry,
        editor: SharedPreferences.Editor
    ): Boolean {
        if (!isPortable(prefsName, entry.key)) return false
        val valueType = SettingValueType.fromWireName(entry.type) ?: return false
        val el = entry.value
        if (el.isJsonNull) return false

        return when (valueType) {
            SettingValueType.INT -> {
                val raw = runCatching { el.asInt }.getOrNull() ?: return false
                val validated = validateInt(prefsName, entry.key, raw) ?: return false
                editor.putInt(entry.key, validated)
                true
            }
            SettingValueType.LONG -> {
                val raw = runCatching { el.asLong }.getOrNull() ?: return false
                editor.putLong(entry.key, raw)
                true
            }
            SettingValueType.FLOAT -> {
                val raw = runCatching { el.asFloat }.getOrNull() ?: return false
                if (raw.isNaN() || raw.isInfinite()) return false
                val validated = validateFloat(prefsName, entry.key, raw) ?: return false
                editor.putFloat(entry.key, validated)
                true
            }
            SettingValueType.BOOLEAN -> {
                val raw = runCatching {
                    val p = el.asJsonPrimitive
                    when {
                        p.isBoolean -> p.asBoolean
                        p.isString -> p.asString.toBooleanStrictOrNull()
                        else -> null
                    }
                }.getOrNull() ?: return false
                editor.putBoolean(entry.key, raw)
                true
            }
            SettingValueType.STRING -> {
                val raw = runCatching { el.asString }.getOrNull() ?: return false
                val validated = validateString(prefsName, entry.key, raw) ?: return false
                editor.putString(entry.key, validated)
                true
            }
            SettingValueType.STRING_SET -> {
                if (!el.isJsonArray) return false
                val set = linkedSetOf<String>()
                el.asJsonArray.forEach { item ->
                    if (!item.isJsonNull) {
                        runCatching { item.asString }.getOrNull()?.let { set.add(it) }
                    }
                }
                editor.putStringSet(entry.key, set)
                true
            }
        }
    }

    fun validateInt(prefsName: String, key: String, value: Int): Int? = when {
        prefsName == AppSettingsRepository.PREFS_NAME && key == AppSettingsRepository.KEY_THEME_MODE ->
            value.coerceIn(0, 2)
        prefsName == AppSettingsRepository.PREFS_NAME && key == "ambientColorPalette" ->
            value.coerceIn(0, 12)
        prefsName == AppSettingsRepository.PREFS_NAME && key == AppSettingsRepository.KEY_REMEMBER_GROUP_TIMEOUT ->
            value.coerceIn(0, 1440)
        else -> value
    }

    fun validateFloat(prefsName: String, key: String, value: Float): Float? = when {
        prefsName == AppSettingsRepository.PREFS_NAME && key == AppSettingsRepository.KEY_DEFAULT_VOLUME ->
            value.coerceIn(0f, 1f)
        prefsName == AppSettingsRepository.PREFS_NAME && key == "ambientIntensity" ->
            value.coerceIn(0.1f, 2.0f)
        prefsName == CsatTimerViewModel.PREFS_NAME && (key == "bellVolume" || key == "englishVolume") ->
            value.coerceIn(0f, 1f)
        else -> value
    }

    fun validateString(prefsName: String, key: String, value: String): String? = when {
        prefsName == AppSettingsRepository.PREFS_NAME && key == "audio_stream_usage_mode" ->
            value.takeIf { it.isNotBlank() }
        prefsName == CsatTimerViewModel.PREFS_NAME && key == "themePref" -> {
            val lower = value.lowercase(Locale.ROOT)
            if (lower in VALID_TIMER_THEMES) lower else "auto"
        }
        prefsName == CsatTimerViewModel.PREFS_NAME && key == "scheduledStartHm" ->
            value.takeIf { HM_REGEX.matches(it) }
        else -> value
    }

    fun decodeEntries(data: JsonElement?): List<TypedSettingEntry> {
        if (data == null || !data.isJsonArray) return emptyList()
        val result = mutableListOf<TypedSettingEntry>()
        data.asJsonArray.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val key = obj.get("key")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
                ?: return@forEach
            val type = obj.get("type")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
                ?: return@forEach
            val value = obj.get("value") ?: return@forEach
            result.add(TypedSettingEntry(key = key, type = type, value = value))
        }
        return result
    }

    fun encodeEntries(entries: List<TypedSettingEntry>): JsonArray {
        val arr = JsonArray()
        entries.forEach { entry ->
            arr.add(
                JsonObject().apply {
                    addProperty("key", entry.key)
                    addProperty("type", entry.type)
                    add("value", entry.value)
                }
            )
        }
        return arr
    }

    /**
     * 테스트/검증 편의용: 레거시/맵 설정을 PORTABLE + 값 검증 규칙으로 정규화하여 반환합니다.
     */
    fun normalizeForTest(prefsName: String, raw: Map<String, Any?>?): Map<String, Any> {
        val entries = convertLegacySettingsMap(prefsName, raw)
        val out = linkedMapOf<String, Any>()
        entries.forEach { entry ->
            val type = SettingValueType.fromWireName(entry.type) ?: return@forEach
            val v: Any? = when (type) {
                SettingValueType.INT -> validateInt(prefsName, entry.key, entry.value.asInt)
                SettingValueType.LONG -> entry.value.asLong
                SettingValueType.FLOAT -> validateFloat(prefsName, entry.key, entry.value.asFloat)
                SettingValueType.BOOLEAN -> entry.value.asBoolean
                SettingValueType.STRING -> validateString(prefsName, entry.key, entry.value.asString)
                SettingValueType.STRING_SET -> {
                    val s = linkedSetOf<String>()
                    entry.value.asJsonArray.forEach { if (!it.isJsonNull) s.add(it.asString) }
                    s
                }
            }
            if (v != null) out[entry.key] = v
        }
        return out
    }
}
