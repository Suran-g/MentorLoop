package io.github.surang.mentorloop.ui.today

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.Locale

object TodayCopy {
    fun greeting(hour: Int): String = when (hour) {
        in 5..10 -> "早上好"
        in 11..13 -> "中午好"
        in 14..17 -> "下午好"
        in 18..22 -> "晚上好"
        else -> "夜深了"
    }

    fun chineseMonthYear(date: LocalDate): String = "${date.monthValue}月 · ${date.year}"

    fun chineseWeekday(date: LocalDate): String = when (val day = date.dayOfWeek) {
        DayOfWeek.MONDAY -> "星期一"
        DayOfWeek.TUESDAY -> "星期二"
        DayOfWeek.WEDNESDAY -> "星期三"
        DayOfWeek.THURSDAY -> "星期四"
        DayOfWeek.FRIDAY -> "星期五"
        DayOfWeek.SATURDAY -> "星期六"
        DayOfWeek.SUNDAY -> "星期日"
        else -> ""
    }

    fun formatTime(time: LocalTime): String =
        String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)

    fun formatWindow(start: LocalTime, end: LocalTime): String =
        "${formatTime(start)} – ${formatTime(end)}"

    private val TIME_INPUT_REGEX = Regex("""^([01]?\d|2[0-3]):([0-5]\d)$""")

    fun parseTime(raw: String): LocalTime? {
        val match = TIME_INPUT_REGEX.matchEntire(raw.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        return runCatching { LocalTime.of(hour, minute) }.getOrNull()
    }

    fun dueDayLabel(dueAt: LocalDateTime, now: LocalDateTime): String {
        val days = ChronoUnit.DAYS.between(dueAt.toLocalDate(), now.toLocalDate())
        return when {
            days <= 0L -> "今天"
            days == 1L -> "昨天"
            else -> "$days 天前"
        }
    }
}
