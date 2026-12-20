package dev.freedive

import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionTimeTest {
    private val now = Instant.parse("2025-01-01T00:00:00Z")

    private fun meeting(text: String, locale: Locale = Locale.ENGLISH) =
        worldClockAnswer(text, now, locale, meetingsOnly = true)

    @Test fun undatedSelectionsUseTodayInTheSourceCity() {
        assertEquals("Vancouver · 09:00 UTC-08:00\nTuesday, December 31, 2024\n" +
            "→ Tokyo · 02:00 UTC+09:00\nWednesday, January 1, 2025",
            meeting("9 am in Vancouver to Tokyo"))
        assertEquals("北京 · 09:00 UTC+08:00\n2025年1月1日 星期三\n→ 温哥华 · 17:00 UTC-08:00\n2024年12月31日 星期二",
            meeting("北京时间 09:00 是温哥华几点？", Locale.CHINA))
    }

    @Test fun explicitOffsetsMustIdentifyARealOccurrence() {
        assertEquals("New York skips this local time.\nChoose a different time.",
            meeting("2024-03-10 02:30 New York to London"))
        assertEquals("This time occurs twice in New York.\nAdd UTC-04:00 or UTC-05:00 after the time.",
            meeting("2024-11-03 01:30 New York to London"))
        assertEquals("New York · 01:30 UTC-05:00\nSunday, November 3, 2024\n" +
            "→ London · 06:30 UTC+00:00\nSunday, November 3, 2024",
            meeting("2024-11-03 01:30 UTC-05:00 New York to London"))
        assertNull(meeting("2024-11-03 01:30 UTC-03:00 New York to London"))
    }

    @Test fun conversionRequiresOneCompleteMeetingTime() {
        for (text in listOf(
            "Time in Tokyo", "东京现在几点？", "UTC time", "Battery level", "Launch app Notebooks",
            "2025-02-29 09:00 London to Tokyo", "09:00 CST to Tokyo", "9am London to Tokyo then open maps",
            "北京时间09:00是伦敦和纽约几点", "9 am in Vancouver to Tokyo\n"
        )) assertNull(text, meeting(text))
    }
}
