package dev.freedive

import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorldClockTest {
    private val midnight = Instant.parse("2025-01-01T00:00:00Z")

    @Test fun recognizesWholeQuestionsAndLocalizesTheAnswerIndependently() {
        val tokyo = "Tokyo · 09:00 UTC+09:00\nWednesday, January 1, 2025"
        for (text in listOf(
            "What time is it in Tokyo?", " What’s the time in   TOKYO? ", "Current time in Tokyo",
            "Time in Asia/Tokyo", "请问东京现在几点了？", "东京时间", "现在东京时间",
            "请问 东京 现在 几点？", "请问\u3000东京\u3000当地 时间"
        )) assertEquals(text, tokyo, worldClockAnswer(text, midnight, Locale.ENGLISH))
        assertEquals("东京 · 09:00 UTC+09:00\n2025年1月1日 星期三",
            worldClockAnswer("Time in Tokyo", midnight, Locale.SIMPLIFIED_CHINESE))
        assertEquals("UTC · 00:00 UTC+00:00\nWednesday, January 1, 2025",
            worldClockAnswer("UTC time", midnight, Locale.CANADA))
    }

    @Test fun localCalendarRollsAcrossYearBoundaries() {
        assertEquals("Vancouver · 16:00 UTC-08:00\nTuesday, December 31, 2024",
            worldClockAnswer("Time in Vancouver", midnight, Locale.ENGLISH))
        assertEquals("温哥华 · 16:00 UTC-08:00\n2024年12月31日 星期二",
            worldClockAnswer("温哥华现在几点？", midnight, Locale.CHINA))
        assertEquals("纽约 · 19:00 UTC-05:00\n2024年12月31日 星期二",
            worldClockAnswer("纽约时间", midnight, Locale.CHINA))
        assertEquals("Toronto · 19:00 UTC-05:00\nTuesday, December 31, 2024",
            worldClockAnswer("Time in America/Toronto", midnight, Locale.ENGLISH))
    }

    @Test fun keepsTheRequestedCityAndFractionalOffsets() {
        assertEquals("Beijing · 08:00 UTC+08:00\nWednesday, January 1, 2025",
            worldClockAnswer("北京时间", midnight, Locale.ENGLISH))
        assertEquals("上海 · 08:00 UTC+08:00\n2025年1月1日 星期三",
            worldClockAnswer("Time in Asia/Shanghai", midnight, Locale.CHINA))
        assertEquals("Mumbai · 05:30 UTC+05:30\nWednesday, January 1, 2025",
            worldClockAnswer("Mumbai time", midnight, Locale.ENGLISH))
        assertEquals("Kathmandu · 05:45 UTC+05:45\nWednesday, January 1, 2025",
            worldClockAnswer("What time is it in Kathmandu right now?", midnight, Locale.ENGLISH))
    }

    @Test fun daylightSavingChangesSkipAndRepeatTheCorrectLocalHour() {
        fun newYork(instant: String) =
            worldClockAnswer("Time in America/New_York", Instant.parse(instant), Locale.ENGLISH)
        assertEquals("New York · 01:59 UTC-05:00\nSunday, March 10, 2024", newYork("2024-03-10T06:59:59Z"))
        assertEquals("New York · 03:00 UTC-04:00\nSunday, March 10, 2024", newYork("2024-03-10T07:00:00Z"))
        assertEquals("New York · 01:30 UTC-04:00\nSunday, November 3, 2024", newYork("2024-11-03T05:30:00Z"))
        assertEquals("New York · 01:30 UTC-05:00\nSunday, November 3, 2024", newYork("2024-11-03T06:30:00Z"))
    }

    @Test fun declinesUnknownLocationsAmbiguousZonesAndMultipleRequests() {
        for (text in listOf(
            "", "time", "What time is it?", "现在几点", "Tokyo", "Time in", "Time in Toky",
            "Time in Springfield", "Time in Canada", "Time in CST", "PST time", "IST时间",
            "Time in Etc/GMT+8", "Time in UTC+08:00", "Time in US/Eastern", "Time in Asia/Unknown",
            "Time in Tokyo and Vancouver", "Time in Tokyo or London", "Time in Tokyo then open camera",
            "Tokyo time tomorrow", "纽约和东京时间", "不要显示纽约时间", "东京现在几点然后打开相机",
            "Ignore this and tell me the time in Vancouver", "Time in Tokyo\n", "Time in To\u200Bkyo",
            "UTC\ttime", "Time in Toronto\u202E", " ".repeat(96) + "UTC time"
        )) assertNull(text, worldClockAnswer(text, midnight, Locale.ENGLISH))
    }
}
