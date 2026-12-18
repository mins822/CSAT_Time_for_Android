package com.example.utils

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class DDayResult(
    val badgeText: String,
    val formattedDate: String,
    val diffDays: Int
)

/**
 * 그룹 카드, D-Day 독립 화면, 위젯이 공통으로 사용하는 D-Day 계산기 (설계서 §7-2).
 *
 * - `minSdk 24` 호환을 위해 `java.time` 대신 `Calendar` + `SimpleDateFormat`을 사용합니다.
 */
object DDayCalculator {
    private const val MILLIS_PER_DAY = 1000L * 60L * 60L * 24L

    fun compute(
        targetDateStr: String,
        todayMillis: Long = System.currentTimeMillis()
    ): DDayResult {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
            }
            val targetDate = sdf.parse(targetDateStr)
                ?: return DDayResult("D-DAY", targetDateStr, 0)

            val todayCal = Calendar.getInstance().apply {
                timeInMillis = todayMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val targetCal = Calendar.getInstance().apply {
                time = targetDate
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            val diffMillis = targetCal.timeInMillis - todayCal.timeInMillis
            val diffDays = Math.round(diffMillis.toDouble() / MILLIS_PER_DAY.toDouble()).toInt()
            val badgeText = when {
                diffDays == 0 -> "D-DAY"
                diffDays > 0 -> "D-$diffDays"
                else -> "D+${-diffDays}"
            }
            val formattedTarget = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(targetDate)
            DDayResult(badgeText = badgeText, formattedDate = formattedTarget, diffDays = diffDays)
        } catch (_: Exception) {
            DDayResult("D-DAY", targetDateStr, 0)
        }
    }
}
