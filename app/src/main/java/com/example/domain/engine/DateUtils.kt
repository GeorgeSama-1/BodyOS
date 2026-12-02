package com.example.domain.engine

import java.util.Calendar
import java.util.Locale

/**
 * Pure Kotlin ISO-8601 date utility (YYYY-MM-DD) compatible with minSdk 24+ without desugaring.
 */
object DateUtils {
    private val DATE_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

    fun todayIso(): String {
        val cal = Calendar.getInstance()
        return formatYmd(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    fun formatYmd(year: Int, month: Int, day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    fun isValidIso(dateIso: String): Boolean = DATE_REGEX.matches(dateIso)

    fun toEpochDay(dateIso: String): Long {
        val m = DATE_REGEX.matchEntire(dateIso) ?: return 0L
        val y = m.groupValues[1].toLong()
        val mo = m.groupValues[2].toLong()
        val d = m.groupValues[3].toLong()
        // Howard Hinnant civil_from_days / days_from_civil algorithm
        val yr = if (mo <= 2) y - 1 else y
        val era = if (yr >= 0) yr / 400 else (yr - 399) / 400
        val yoe = yr - era * 400
        val doy = (153 * (mo + if (mo > 2) -3 else 9) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    fun fromEpochDay(epochDay: Long): String {
        val z = epochDay + 719468
        val era = if (z >= 0) z / 146097 else (z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val mo = mp + if (mp < 10) 3 else -9
        val yr = y + if (mo <= 2) 1 else 0
        return formatYmd(yr.toInt(), mo.toInt(), d.toInt())
    }

    fun plusDays(dateIso: String, days: Int): String = fromEpochDay(toEpochDay(dateIso) + days)

    fun daysBetween(startIso: String, endIso: String): Int =
        (toEpochDay(endIso) - toEpochDay(startIso)).toInt()

    /**
     * Returns ISO day of week: 1 = Monday .. 7 = Sunday.
     */
    fun dayOfWeekIso(dateIso: String): Int {
        // 1970-01-01 (epochDay 0) was Thursday (4)
        val mod = ((toEpochDay(dateIso) + 3) % 7 + 7) % 7
        return (mod + 1).toInt()
    }

    fun dayOfWeekLabelZh(dayOfWeek: Int): String = when (dayOfWeek) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        7 -> "周日"
        else -> "周?"
    }

    fun shortLabel(dateIso: String): String {
        if (dateIso.length < 10) return dateIso
        return "${dateIso.substring(5, 7)}/${dateIso.substring(8, 10)}"
    }

    fun formatPace(secondsPerKm: Int): String {
        if (secondsPerKm <= 0) return "--:--"
        val m = secondsPerKm / 60
        val s = secondsPerKm % 60
        return String.format(Locale.US, "%d'%02d\"/km", m, s)
    }

    fun formatDuration(totalSeconds: Int): String {
        if (totalSeconds <= 0) return "00:00"
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }
}
