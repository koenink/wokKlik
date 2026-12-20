package dev.freedive

import java.util.Locale

/** Remaining time follows the monotonic clock even if the UI misses a tick. */
internal class Countdown(seconds: Int, now: Long) {
    init {
        require(seconds in 1..86_400)
    }

    private var remaining = seconds * 1000L
    private var started: Long? = now
    val paused get() = started == null

    fun milliseconds(now: Long): Long {
        val elapsed = started?.let { (now - it).coerceAtLeast(0) } ?: 0L
        return (remaining - elapsed).coerceAtLeast(0)
    }

    fun toggle(now: Long) {
        remaining = milliseconds(now)
        started = if (paused && remaining > 0) now else null
    }
}

internal fun durationLabel(seconds: Int): String {
    val minutes = seconds / 60 % 60
    val tail = String.format(Locale.ROOT, "%02d:%02d", minutes, seconds % 60)
    return if (seconds < 3600) tail else "${seconds / 3600}:$tail"
}

internal fun Command.Timer.example(chinese: Boolean): String {
    val duration = when {
        seconds % 3600 == 0 -> if (chinese) "${seconds / 3600}小时" else "${seconds / 3600} h"
        seconds % 60 == 0 -> if (chinese) "${seconds / 60}分钟" else "${seconds / 60} min"
        else -> if (chinese) "${seconds}秒" else "$seconds s"
    }
    return if (chinese) "倒计时$duration" else "Timer $duration"
}
