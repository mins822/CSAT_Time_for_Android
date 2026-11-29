package com.example.alarm

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

object TemporaryTimeManager {
    private const val PREFS_NAME = "temporary_alarm_times"

    data class OverrideTime(
        val hour: Int,
        val minute: Int,
        val targetMs: Long
    )

    private val temporaryTimes = ConcurrentHashMap<Long, OverrideTime>()
    @Volatile
    private var isInitialized = false

    private fun initIfNeeded(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val allEntries = prefs.all
                val now = System.currentTimeMillis()
                val editor = prefs.edit()
                var changed = false
                for ((key, value) in allEntries) {
                    val scheduleId = key.toLongOrNull() ?: continue
                    val strValue = value as? String ?: continue
                    val parts = strValue.split(",")
                    if (parts.size == 3) {
                        val h = parts[0].toIntOrNull() ?: 0
                        val m = parts[1].toIntOrNull() ?: 0
                        val t = parts[2].toLongOrNull() ?: 0L
                        if (t > now) {
                            temporaryTimes[scheduleId] = OverrideTime(h, m, t)
                        } else {
                            editor.remove(key)
                            changed = true
                        }
                    }
                }
                if (changed) editor.apply()
            } catch (e: Exception) {
                e.printStackTrace()
            }
            isInitialized = true
        }
    }

    fun setTemporaryTime(context: Context, scheduleId: Long, hour: Int, minute: Int, targetMs: Long) {
        initIfNeeded(context)
        temporaryTimes[scheduleId] = OverrideTime(hour, minute, targetMs)
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(scheduleId.toString(), "$hour,$minute,$targetMs").apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun getTemporaryTime(context: Context?, scheduleId: Long): OverrideTime? {
        if (context != null) initIfNeeded(context)
        val time = temporaryTimes[scheduleId] ?: return null
        if (time.targetMs <= System.currentTimeMillis()) {
            if (context != null) clearTemporaryTime(context, scheduleId) else temporaryTimes.remove(scheduleId)
            return null
        }
        return time
    }

    fun clearTemporaryTime(context: Context, scheduleId: Long) {
        initIfNeeded(context)
        temporaryTimes.remove(scheduleId)
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(scheduleId.toString()).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun hasTemporaryTime(context: Context, scheduleId: Long): Boolean {
        return getTemporaryTime(context, scheduleId) != null
    }
}
