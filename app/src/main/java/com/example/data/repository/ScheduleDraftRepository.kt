package com.example.data.repository

import android.content.SharedPreferences
import com.example.data.model.SoundSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 마지막 타종/알람 입력 초안을 Activity 이동 및 프로세스 재시작 이후에도 공유하는 영속 초안 저장소.
 *
 * - 임시 입력값이므로 백업 대상에서 제외됩니다.
 * - 기존 `app_settings` SharedPreferences의 단일 JSON 키(`schedule_draft_v1`)에 저장합니다.
 */
data class ScheduleDraft(
    val groupId: Long? = null,
    val activeDays: List<Int> = emptyList(),
    val soundUri: String = "builtin_chime",
    val soundTitle: String = "Chime Alert",
    val volume: Float = 0.8f,
    val vibrate: Boolean = true,
    val audioOutputDevice: String = "DEFAULT",
    val repeatCount: Int = 1,
    val hour: Int = 8,
    val minute: Int = 0,
    val reservationType: String = "SOUND",
    val savedAtMs: Long = 0L
) {
    fun toTemplateSchedule(): SoundSchedule = SoundSchedule(
        groupId = groupId,
        title = "",
        hour = hour,
        minute = minute,
        absoluteHour = hour,
        absoluteMinute = minute,
        activeDays = activeDays,
        soundUri = soundUri,
        soundTitle = soundTitle,
        volume = volume,
        vibrate = vibrate,
        audioOutputDevice = audioOutputDevice,
        repeatCount = repeatCount,
        reservationType = reservationType
    )

    fun toJsonString(): String = JSONObject().apply {
        if (groupId != null) put("groupId", groupId) else put("groupId", JSONObject.NULL)
        put("activeDays", JSONArray(activeDays))
        put("soundUri", soundUri)
        put("soundTitle", soundTitle)
        put("volume", volume.toDouble())
        put("vibrate", vibrate)
        put("audioOutputDevice", audioOutputDevice)
        put("repeatCount", repeatCount)
        put("hour", hour)
        put("minute", minute)
        put("reservationType", reservationType)
        put("savedAtMs", savedAtMs)
    }.toString()

    companion object {
        fun fromJsonString(raw: String?): ScheduleDraft? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return runCatching {
                val obj = JSONObject(trimmed)
                val gid = if (obj.isNull("groupId")) null else obj.optLong("groupId")
                val daysArr = obj.optJSONArray("activeDays") ?: JSONArray()
                val days = buildList {
                    for (i in 0 until daysArr.length()) {
                        add(daysArr.optInt(i))
                    }
                }
                ScheduleDraft(
                    groupId = gid,
                    activeDays = days,
                    soundUri = obj.optString("soundUri", "builtin_chime"),
                    soundTitle = obj.optString("soundTitle", "Chime Alert"),
                    volume = obj.optDouble("volume", 0.8).toFloat().coerceIn(0f, 1f),
                    vibrate = obj.optBoolean("vibrate", true),
                    audioOutputDevice = obj.optString("audioOutputDevice", "DEFAULT"),
                    repeatCount = obj.optInt("repeatCount", 1).coerceAtLeast(1),
                    hour = obj.optInt("hour", 8).coerceIn(0, 23),
                    minute = obj.optInt("minute", 0).coerceIn(0, 59),
                    reservationType = obj.optString("reservationType", "SOUND"),
                    savedAtMs = obj.optLong("savedAtMs", 0L)
                )
            }.getOrNull()
        }
    }
}

class ScheduleDraftRepository(
    private val settingsRepository: AppSettingsRepository
) {
    private val prefs: SharedPreferences = settingsRepository.prefs

    private val _draft = MutableStateFlow(readDraft())
    val draft: StateFlow<ScheduleDraft?> = _draft.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY_SCHEDULE_DRAFT_V1) {
            _draft.value = readDraft()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun readDraft(): ScheduleDraft? =
        ScheduleDraft.fromJsonString(prefs.getString(KEY_SCHEDULE_DRAFT_V1, null))

    fun saveDraft(draft: ScheduleDraft) {
        _draft.value = draft
        prefs.edit().putString(KEY_SCHEDULE_DRAFT_V1, draft.toJsonString()).apply()
    }

    fun saveFromSchedule(
        schedule: SoundSchedule,
        nowMs: Long = System.currentTimeMillis()
    ) {
        saveDraft(
            ScheduleDraft(
                groupId = schedule.groupId,
                activeDays = schedule.activeDays,
                soundUri = schedule.soundUri,
                soundTitle = schedule.soundTitle,
                volume = schedule.volume,
                vibrate = schedule.vibrate,
                audioOutputDevice = schedule.audioOutputDevice,
                repeatCount = schedule.repeatCount,
                hour = schedule.hour,
                minute = schedule.minute,
                reservationType = schedule.normalizedReservationType(),
                savedAtMs = nowMs
            )
        )
    }

    fun getActiveDraft(
        timeoutMinutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): ScheduleDraft? {
        if (timeoutMinutes <= 0) return null
        val current = _draft.value ?: readDraft() ?: return null
        if (current.savedAtMs <= 0L) return null
        val elapsedMinutes = (nowMs - current.savedAtMs) / (1000L * 60L)
        return if (elapsedMinutes in 0 until timeoutMinutes) current else null
    }

    fun clearDraft() {
        _draft.value = null
        prefs.edit().remove(KEY_SCHEDULE_DRAFT_V1).apply()
    }

    companion object {
        const val KEY_SCHEDULE_DRAFT_V1 = "schedule_draft_v1"
    }
}
