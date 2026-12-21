package io.github.surang.mentorloop.ui.today

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class TodayCopyTest {
    @Test
    fun greetingFollowsTimeOfDay() {
        assertEquals("夜深了", TodayCopy.greeting(2))
        assertEquals("早上好", TodayCopy.greeting(5))
        assertEquals("早上好", TodayCopy.greeting(10))
        assertEquals("中午好", TodayCopy.greeting(11))
        assertEquals("下午好", TodayCopy.greeting(14))
        assertEquals("晚上好", TodayCopy.greeting(18))
        assertEquals("晚上好", TodayCopy.greeting(22))
        assertEquals("夜深了", TodayCopy.greeting(23))
    }

    @Test
    fun chineseDatePartsAreDeterministic() {
        val date = LocalDate.of(2026, 12, 20)
        assertEquals("12月 · 2026", TodayCopy.chineseMonthYear(date))
        assertEquals("星期日", TodayCopy.chineseWeekday(date))
    }

    @Test
    fun timeWindowIsFormattedWithEditorialDash() {
        assertEquals("07:30 – 09:30", TodayCopy.formatWindow(LocalTime.of(7, 30), LocalTime.of(9, 30)))
        assertEquals("08:02", TodayCopy.formatTime(LocalTime.of(8, 2)))
        assertEquals("21:06", TodayCopy.formatTime(LocalTime.of(21, 6)))
    }

    @Test
    fun parseTimeAcceptsTwentyFourHourClockInput() {
        assertEquals(LocalTime.of(7, 30), TodayCopy.parseTime("07:30"))
        assertEquals(LocalTime.of(7, 30), TodayCopy.parseTime("7:30"))
        assertEquals(LocalTime.of(23, 59), TodayCopy.parseTime("23:59"))
        assertEquals(null, TodayCopy.parseTime("24:00"))
        assertEquals(null, TodayCopy.parseTime("07:61"))
        assertEquals(null, TodayCopy.parseTime("7:3"))
        assertEquals(null, TodayCopy.parseTime("abc"))
    }

    @Test
    fun dueDayLabelDescribesTodayYesterdayAndOlder() {
        val now = LocalDateTime.of(2026, 12, 20, 8, 10)
        assertEquals("今天", TodayCopy.dueDayLabel(LocalDateTime.of(2026, 12, 20, 18, 0), now))
        assertEquals("昨天", TodayCopy.dueDayLabel(LocalDateTime.of(2026, 12, 19, 22, 0), now))
        assertEquals("3 天前", TodayCopy.dueDayLabel(LocalDateTime.of(2026, 12, 17, 22, 0), now))
    }
}
