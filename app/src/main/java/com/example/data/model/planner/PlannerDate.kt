package com.example.data.model.planner

import java.util.Calendar
import java.util.Locale

/**
 * minSdk 24 환경(coreLibraryDesugaring 미사용)에서도 안전하게 동작하는
 * 시간대 없는 달력 날짜 모델.
 *
 * - `month`: 1..12
 * - `day`: 1..31
 * - `isoDayOfWeek`: 1(월) .. 7(일)
 */
data class PlannerDate(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<PlannerDate> {

    val dayOfWeekIso: Int
        get() {
            val cal = toCalendar()
            return when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                Calendar.SUNDAY -> 7
                else -> 1
            }
        }

    val isWeekend: Boolean
        get() = dayOfWeekIso == 6 || dayOfWeekIso == 7

    /**
     * Day Planner Intent 계약(`epochDay: Long`)에 맞춘 자정 기준 일수 오프셋.
     * 시간대 보정 없이 순수 그레고리력 연/월/일만으로 계산합니다.
     */
    val epochDay: Long
        get() {
            val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(year, month - 1, day, 0, 0, 0)
            }
            return cal.timeInMillis / 86_400_000L
        }

    fun shortDayLabel(locale: Locale = Locale.getDefault()): String {
        val isKo = locale.language.equals("ko", ignoreCase = true)
        return isoDayLabel(dayOfWeekIso, isKo)
    }

    fun toCalendar(): Calendar = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, day, 0, 0, 0)
    }

    fun toIsoString(): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    override fun compareTo(other: PlannerDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    companion object {
        fun today(): PlannerDate {
            val cal = Calendar.getInstance()
            return PlannerDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun todayKst(): PlannerDate {
            val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Seoul"))
            return PlannerDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun daysInMonth(year: Int, month: Int): Int {
            val safeMonth = month.coerceIn(1, 12)
            val cal = Calendar.getInstance().apply {
                clear()
                set(year, safeMonth - 1, 1, 0, 0, 0)
            }
            return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        }

        fun fromEpochDay(epochDay: Long): PlannerDate {
            val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = epochDay * 86_400_000L
            }
            return PlannerDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        /**
         * 오늘이 속한 ISO 주(월~일)에서 지정한 요일(1=월..7=일)의 날짜를 반환합니다.
         */
        fun currentWeekDateForIsoDay(isoDayOfWeek: Int, base: PlannerDate = today()): PlannerDate {
            val targetIso = isoDayOfWeek.coerceIn(1, 7)
            val diff = targetIso - base.dayOfWeekIso
            val cal = base.toCalendar().apply {
                add(Calendar.DAY_OF_MONTH, diff)
            }
            return PlannerDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun isoDayLabel(isoDayOfWeek: Int, isKo: Boolean): String = when (isoDayOfWeek) {
            1 -> if (isKo) "월" else "Mon"
            2 -> if (isKo) "화" else "Tue"
            3 -> if (isKo) "수" else "Wed"
            4 -> if (isKo) "목" else "Thu"
            5 -> if (isKo) "금" else "Fri"
            6 -> if (isKo) "토" else "Sat"
            7 -> if (isKo) "일" else "Sun"
            else -> ""
        }
    }
}
