package dev.freedive

import android.content.Context
import android.content.Intent
import android.os.Bundle

// Only the assistant can open this screen. A command never carries approval.
class DestinationReview : MainActivity() {
    companion object {
        fun intent(context: Context, destination: PhoneTask) =
            Intent(context, DestinationReview::class.java).apply {
                when (destination) {
                    is WebSearch -> putExtra("search", destination.command)
                    is Destination -> putExtra("destination", destination.name)
                    is MapSearch -> putExtra("place", destination.place)
                    is CalendarDay -> putExtra("date", destination.date.toString())
                }
            }

        fun intent(context: Context, timer: Command.Timer) =
            Intent(context, DestinationReview::class.java).putExtra("seconds", timer.seconds)

        internal fun appIntent(context: Context, command: String): Intent? =
            requestedApp(command)?.let { name ->
                Intent(context, DestinationReview::class.java).putExtra("appName", name)
            }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val request = intent
        setIntent(Intent())
        if (state != null || request.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val key = request.extras?.keySet()?.singleOrNull() ?: return
        if (key == "seconds") {
            val timer = try {
                Command.Timer(request.getIntExtra(key, 0))
            } catch (_: IllegalArgumentException) {
                return finish()
            }
            return previewTimer(timer)
        }
        val value = request.getStringExtra(key) ?: return finish()
        when (key) {
            "search" -> previewSearch(value)
            "appName" -> previewInstalledApp(value)
            "place" -> previewPlace(value)
            "date" -> previewCalendarDay(value)
            "destination" -> previewDestination(Destination.entries.firstOrNull { it.name == value } ?: return finish())
            else -> finish()
        }
    }
}
