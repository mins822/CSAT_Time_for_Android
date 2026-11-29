package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "custom_sounds",
    indices = [
        Index(value = ["isBuiltIn"]),
        Index(value = ["name"]),
        Index(value = ["uriPath"])
    ]
)
data class CustomSound(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val uriPath: String,
    val isBuiltIn: Boolean = false,
    val durationSeconds: Int = 0,
    val category: String = "SOUND" // "SOUND" vs "NOTIFICATION"
)
