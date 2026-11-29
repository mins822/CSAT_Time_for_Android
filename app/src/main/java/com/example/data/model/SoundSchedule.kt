package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

data class SoundTrack(
    val soundUri: String,
    val soundTitle: String,
    val volume: Float = 0.8f,
    val repeatMode: String = "COUNT",
    val repeatValue: Int = 1
)



@Entity(
    tableName = "sound_schedules",
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["isEnabled"]),
        Index(value = ["groupId", "isEnabled"]),
        Index(value = ["hour", "minute"]),
        Index(value = ["absoluteHour", "absoluteMinute"]),
        Index(value = ["sortOrder"])
    ]
)
data class SoundSchedule(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val groupId: Long? = null, // Nullable: can belong to a group or be ungrouped
    val title: String,
    val hour: Int, // Effective Hour (Active scheduled time)
    val minute: Int, // Effective Minute (Active scheduled time)
    val absoluteHour: Int = 0, // Permanent Hour (Original setting)
    val absoluteMinute: Int = 0, // Permanent Minute (Original setting)
    val relativeHour: Int? = null, // Temporary Postponed Hour
    val relativeMinute: Int? = null, // Temporary Postponed Minute
    val activeDays: List<Int> = emptyList(), // 1=Sun, 2=Mon, 3=Tue, 4=Wed, 5=Thu, 6=Fri, 7=Sat
    val isEnabled: Boolean = true,
    val soundUri: String = "builtin_chime",
    val soundTitle: String = "Chime Alert",
    val volume: Float = 0.8f,
    val vibrate: Boolean = true,
    val memo: String = "",
    val audioOutputDevice: String = "DEFAULT", // "DEFAULT", "SPEAKER", "HEADSET"
    val repeatCount: Int = 1, // 1=1회, 2=2회, 3=3회, 5=5회, -1=무한 반복
    val sortOrder: Int = Int.MAX_VALUE,
    val imageUri: String? = null,
    val category: String = "SOUND",
    val soundTracks: List<SoundTrack> = emptyList(),
    val cardDisplayMode: String = "COUNTDOWN", // "COUNTDOWN", "SOUND_VISUAL", "STATUS_BADGE", "DAY_CHIPS"
    val badgeText: String = "", // e.g. "01", "예비령", "본령", "입실"
    val oneTimeDate: String? = null, // e.g. "2026-11-19" for specific-date 1-time alarm
    val reservationType: String? = "SOUND", // "BELL" (타종 예약), "SOUND" (사운드 예약), "NONE" (없음 - 구버전 백업 등)
    val bellSequenceConfigJson: String? = null, // 타종 예약 전용: CsatSequenceConfig 직렬화 JSON
    val bellStartNodeId: String? = null // 타종 예약 전용: 어떤 시점(nodeId)부터 울리기 시작할지 지정
) {
    fun normalizedReservationType(): String {
        val raw = (reservationType as? String)?.trim()?.uppercase()
        return when (raw) {
            "BELL", "SOUND", "NONE" -> raw
            else -> "NONE"
        }
    }

    fun getEffectiveSoundTracks(): List<SoundTrack> {
        return if (soundTracks.isNotEmpty()) {
            soundTracks
        } else if (soundUri.isNotBlank()) {
            val mode = if (repeatCount == -1) "INFINITE" else "COUNT"
            listOf(SoundTrack(soundUri, soundTitle, volume, mode, if (repeatCount == -1) 1 else repeatCount))
        } else {
            emptyList()
        }
    }
}
