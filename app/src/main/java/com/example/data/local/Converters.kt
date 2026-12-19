package com.example.data.local

import androidx.room.TypeConverter
import com.example.data.model.SoundTrack
import com.example.data.model.routine.RoutineType
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromIntList(list: List<Int>?): String {
        return list?.joinToString(",") ?: ""
    }

    @TypeConverter
    fun toIntList(data: String?): List<Int> {
        if (data.isNullOrEmpty()) return emptyList()
        return data.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    @TypeConverter
    fun fromSoundTrackList(list: List<SoundTrack>?): String {
        return gson.toJson(list ?: emptyList<SoundTrack>())
    }

    @TypeConverter
    fun toSoundTrackList(data: String?): List<SoundTrack> {
        if (data.isNullOrEmpty()) return emptyList()
        val type = object : TypeToken<List<SoundTrack>>() {}.type
        return try {
            gson.fromJson(data, type)
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun fromRoutineType(type: RoutineType?): String {
        return (type ?: RoutineType.BLOCK).name
    }

    @TypeConverter
    fun toRoutineType(raw: String?): RoutineType {
        return RoutineType.fromNameOrDefault(raw)
    }
}
