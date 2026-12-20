package dev.freedive

import org.junit.Assert.*
import org.junit.Test

class CountdownTest {
    @Test fun delayedFramesDoNotExtendATimer() {
        val timer = Countdown(10, 100)
        assertEquals(10_000L, timer.milliseconds(100))
        assertEquals(9L, timer.milliseconds(10_091))
        assertEquals(0L, timer.milliseconds(10_100))
        timer.toggle(12_100)
        assertEquals(0L, timer.milliseconds(15_000))
    }

    @Test fun pauseAndResumeKeepFractionalSeconds() {
        val timer = Countdown(5, 0)
        timer.toggle(830)
        assertTrue(timer.paused)
        assertEquals(4170L, timer.milliseconds(3000))
        timer.toggle(5200)
        assertFalse(timer.paused)
        assertEquals(1L, timer.milliseconds(9369))
        assertEquals(0L, timer.milliseconds(9370))
    }

    @Test fun boundsAndFormatting() {
        assertEquals("00:01", durationLabel(1))
        assertEquals("59:59", durationLabel(3599))
        assertEquals("1:02:03", durationLabel(3723))
        assertEquals("24:00:00", durationLabel(86400))
        assertThrows(IllegalArgumentException::class.java) { Countdown(0, 0) }
        assertThrows(IllegalArgumentException::class.java) { Countdown(86401, 0) }
    }
}
