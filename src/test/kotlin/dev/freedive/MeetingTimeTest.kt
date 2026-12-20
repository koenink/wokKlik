package dev.freedive

import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeetingTimeTest {
    private val now = Instant.parse("2025-01-01T00:00:00Z")

    private fun answer(question: String, locale: Locale = Locale.ENGLISH) =
        worldClockAnswer(question, now, locale)

    @Test fun todayBelongsToTheSourceCity() {
        val meeting = "Vancouver · 09:00 UTC-08:00\nTuesday, December 31, 2024\n" +
            "→ Tokyo · 02:00 UTC+09:00\nWednesday, January 1, 2025"
        for (text in listOf(
            "9 am in Vancouver to Tokyo", "09:00 Vancouver to Tokyo", "9:00am America/Vancouver to Asia/Tokyo",
            "  9\u202fAM   in Vancouver to TOKYO?  ", "温哥华时间09:00是东京几点？"
        )) assertEquals(text, meeting, answer(text))
        assertEquals("北京 · 09:00 UTC+08:00\n2025年1月1日 星期三\n→ 温哥华 · 17:00 UTC-08:00\n2024年12月31日 星期二",
            answer("北京时间 09:00 是温哥华几点", Locale.CHINA))
        assertEquals("东京 · 09:30 UTC+09:00\n2025年1月1日 星期三\n→ 伦敦 · 00:30 UTC+00:00\n2025年1月1日 星期三",
            answer("东京 09:30 转伦敦时间", Locale.CHINA))
    }

    @Test fun explicitDateAndInternationalDateLineKeepBothLocalDates() {
        assertEquals("London · 09:30 UTC+00:00\nFriday, January 2, 2026\n" +
            "→ New York · 04:30 UTC-05:00\nFriday, January 2, 2026",
            answer("2026-01-02 09:30 London to New York"))
        val meeting = "Auckland · 00:15 UTC+13:00\nWednesday, January 1, 2025\n" +
            "→ Honolulu · 01:15 UTC-10:00\nTuesday, December 31, 2024"
        assertEquals(meeting, answer("2025-01-01 12:15 am in Auckland to Honolulu"))
        assertEquals(meeting, answer("2025-01-01 奥克兰时间 00:15 是火奴鲁鲁几点？"))
        assertEquals(meeting, answer("2025-01-01 奥克兰 00：15 转檀香山时间"))
    }

    @Test fun noonMidnightAndFractionalZonesAreExact() {
        assertEquals("London · 00:00 UTC+00:00\nWednesday, January 1, 2025\n" +
            "→ New York · 19:00 UTC-05:00\nTuesday, December 31, 2024",
            answer("12 AM in London to New York"))
        assertEquals("London · 12:00 UTC+00:00\nWednesday, January 1, 2025\n" +
            "→ New York · 07:00 UTC-05:00\nWednesday, January 1, 2025",
            answer("12pm London to New York"))
        assertEquals("UTC · 21:30 UTC+00:00\nWednesday, January 1, 2025\n" +
            "→ Kathmandu · 03:15 UTC+05:45\nThursday, January 2, 2025",
            answer("9:30 pm UTC to Kathmandu"))
        assertEquals("伦敦 · 09:30 UTC+00:00\n2025年1月1日 星期三\n→ 纽约 · 04:30 UTC-05:00\n2025年1月1日 星期三",
            answer("09:30 London to New York", Locale.SIMPLIFIED_CHINESE))
    }

    @Test fun daylightSavingRequiresOneValidSourceOffset() {
        for (time in listOf("02:30", "02:30 UTC-05:00", "02:30 UTC-04:00")) {
            assertEquals("New York skips this local time.\nChoose a different time.",
                answer("2024-03-10 $time New York to London"))
        }
        assertEquals("This time occurs twice in New York.\nAdd UTC-04:00 or UTC-05:00 after the time.",
            answer("2024-11-03 01:30 New York to London"))
        assertEquals("纽约的这个时间出现两次。\n请在时间后加上 UTC-04:00 或 UTC-05:00。",
            answer("2024-11-03 纽约时间01:30是伦敦几点", Locale.CHINA))
        assertNull(answer("2024-11-03 01:30 UTC-03:00 New York to London"))
        assertNull(answer("2024-01-02 09:00 UTC-04:00 New York to London"))
        for ((offset, hour) in listOf("-04:00" to "05", "-05:00" to "06")) {
            val expected = "New York · 01:30 UTC$offset\nSunday, November 3, 2024\n" +
                "→ London · $hour:30 UTC+00:00\nSunday, November 3, 2024"
            assertEquals(expected, answer("2024-11-03 01:30 UTC$offset New York to London"))
            assertEquals(expected, answer("2024-11-03 纽约 01:30 UTC$offset 转伦敦时间"))
            assertEquals("London · $hour:30 UTC+00:00\nSunday, November 3, 2024\n" +
                "→ New York · 01:30 UTC$offset\nSunday, November 3, 2024",
                answer("2024-11-03 $hour:30 London to New York"))
        }
    }

    @Test fun refusesInvalidTimesDatesUnknownPlacesAndMultipleInstructions() {
        for (text in listOf(
            "9 London to Tokyo", "09 London to Tokyo", "0 am London to Tokyo", "13 pm London to Tokyo",
            "09:3 London to Tokyo", "24:00 London to Tokyo", "09:60 London to Tokyo", "9:00:00 London to Tokyo",
            "2025-02-29 09:00 London to Tokyo", "0000-01-01 9am London to Tokyo", "01/02/26 09:00 London to Tokyo",
            "09:00 UTC+19:00 London to Tokyo", "09:00 CST to Tokyo", "09:00 Tokyo to PST",
            "09:00 Etc/GMT+8 to Tokyo", "09:00 London to", "09:00 in London to New", "09:00 in to Tokyo",
            "09:00 London to Paris to Tokyo", "9am London to Tokyo then open Maps", "9am London to Tokyo\n",
            "9am London to To\u200bkyo", "北京 09:00 转", "北京时间9是东京几点", "东京时间09:00是几点",
            "东京 09:30 转伦敦时间再打开地图", "北京时间09:00是伦敦和纽约几点", "9am " + "a".repeat(90) + " to UTC"
        )) assertNull(text, answer(text))
    }
}
