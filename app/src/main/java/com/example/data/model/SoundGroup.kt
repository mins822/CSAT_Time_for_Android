package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sound_groups",
    indices = [
        Index(value = ["isEnabled"]),
        Index(value = ["name"]),
        Index(value = ["sortOrder"])
    ]
)
data class SoundGroup(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val isEnabled: Boolean = true,
    val colorHex: String = "#7B61FF",
    val showGroupCountdown: Boolean = false,
    val imageUri: String? = null,
    val sortOrder: Int = 0,
    val cardDisplayMode: String = "PROGRESS_RING", // "D_DAY", "TIME_RANGE", "PROGRESS_RING", "CATEGORY_ICON", "NEXT_ALARM"
    val targetDate: String? = null,
    val dDayTitle: String? = null,
    val categoryIcon: String = "BELL"
)
