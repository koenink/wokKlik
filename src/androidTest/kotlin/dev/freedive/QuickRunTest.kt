package dev.freedive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal fun Activity.awaitCommandFocus() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val deadline = SystemClock.uptimeMillis() + 5_000
    var focused = false
    while (SystemClock.uptimeMillis() < deadline) {
        instrumentation.runOnMainSync { focused = hasWindowFocus() }
        if (focused) return
        SystemClock.sleep(20)
    }
    throw AssertionError("Command screen did not get window focus")
}

internal fun Activity.usePreviewMode() {
    awaitCommandFocus()
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        findViewById<CheckBox>(R.id.quick_run).isChecked = false
    }
}

class QuickRunTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val control = context.packageName == "dev.freedive.control"
    private val settings = context.getSharedPreferences("control_options", Context.MODE_PRIVATE)
    private val previous = settings.all["direct_requests"] as? Boolean

    @Before fun startWithDefaults() {
        if (control) settings.edit().remove("direct_requests").apply()
    }

    @After fun restoreChoice() {
        if (!control) return
        val change = settings.edit()
        if (previous == null) change.remove("direct_requests") else change.putBoolean("direct_requests", previous)
        change.apply()
    }

    private fun launch() = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

    @Test fun reopeningRespectsTheControlOptOutAndOtherAppsStartWithPreview() {
        val first = launch()
        try {
            first.awaitCommandFocus()
            instrumentation.runOnMainSync {
                val quick = first.findViewById<CheckBox>(R.id.quick_run)
                assertEquals(control, quick.isChecked)
                quick.performClick()
                assertEquals(!control, quick.isChecked)
            }
        } finally {
            instrumentation.runOnMainSync { first.finish() }
        }

        val second = launch()
        try {
            second.awaitCommandFocus()
            instrumentation.runOnMainSync {
                val quick = second.findViewById<CheckBox>(R.id.quick_run)
                assertFalse(quick.isChecked)
                second.findViewById<EditText>(R.id.command).setText("Timer 3 minutes")
                second.findViewById<View>(R.id.preview).performClick()
                val confirm = second.findViewById<View>(R.id.confirm)
                assertTrue(confirm.isEnabled)
                assertFalse(second.findViewById<View>(R.id.timer_status).isShown)
                if (control) {
                    // Another command window turns direct requests back on.
                    settings.edit().putBoolean("direct_requests", true).apply()
                    assertTrue(quick.isChecked)
                    assertFalse(confirm.isEnabled)
                    assertFalse(second.findViewById<View>(R.id.timer_status).isShown)
                }
            }
        } finally {
            instrumentation.runOnMainSync { second.finish() }
        }
    }

    @Test fun directTimerStillReviewsReplacementAndSharedData() {
        val host = launch()
        try {
            host.awaitCommandFocus()
            instrumentation.runOnMainSync {
                val quick = host.findViewById<CheckBox>(R.id.quick_run)
                assertEquals(control, quick.isChecked)
                val input = host.findViewById<EditText>(R.id.command)
                val run = host.findViewById<TextView>(R.id.preview)
                val timer = host.findViewById<View>(R.id.timer_status)
                val confirm = host.findViewById<View>(R.id.confirm)
                val status = host.findViewById<TextView>(R.id.status)
                quick.isChecked = false
                input.setText("Timer 3 minutes")
                run.performClick()
                assertTrue(confirm.isEnabled)
                assertFalse(timer.isShown)
                quick.isChecked = true
                assertEquals(context.getString(R.string.run_request), run.text.toString())
                assertFalse(confirm.isEnabled)
                assertFalse(timer.isShown)
                run.performClick()
                assertEquals(context.getString(R.string.timer_started), status.text.toString())
                assertTrue(timer.isShown)
                assertFalse(confirm.isEnabled)
                input.setText("Timer 6 minutes")
                run.performClick()
                assertTrue(confirm.isEnabled)
                host.findViewById<View>(R.id.stop).performClick()
                assertFalse(timer.isShown)
                assertFalse(confirm.isEnabled)
                input.setText("Where is Reef?")
                assertEquals(context.getString(R.string.draft_match, "Reef", run.text), status.text.toString())
                assertFalse(confirm.isEnabled)
                input.setText("Open it")
                run.performClick()
                assertEquals(context.getString(R.string.find_first), status.text.toString())
                assertFalse(confirm.isEnabled)
                input.setText("Search maps for Tide Park")
                run.performClick()
                assertTrue(confirm.isEnabled)
                input.setText("Search maps for Tide Park forget it thank you")
                run.performClick()
                assertFalse(confirm.isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { host.finish() }
        }
    }
}
