package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeetingTimeUiTest {
    @Test fun aDateLineConversionReplacesAnApprovalAndAnAmbiguousHourClearsIt() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val input = activity.findViewById<EditText>(R.id.command)
                val preview = activity.findViewById<View>(R.id.preview)
                val confirm = activity.findViewById<View>(R.id.confirm)
                val status = activity.findViewById<TextView>(R.id.status)
                fun ask(text: String) {
                    input.setText(text)
                    assertTrue(preview.performClick())
                }
                ask("Open Tide")
                assertTrue(confirm.isEnabled)
                val chinese = activity.resources.configuration.locales[0].language == "zh"
                for (request in listOf(
                    "2025-01-01 12:15 am in Auckland to Honolulu", "2025-01-01 奥克兰时间00:15是檀香山几点？"
                )) {
                    ask(request)
                    val result = status.text.toString()
                    assertTrue(result, result.startsWith(if (chinese) "奥克兰 · 00:15 UTC+13:00" else "Auckland · 00:15 UTC+13:00"))
                    assertTrue(result, result.contains(if (chinese) "2025年1月1日" else "January 1, 2025"))
                    assertTrue(result, result.contains(if (chinese) "檀香山 · 01:15 UTC-10:00" else "Honolulu · 01:15 UTC-10:00"))
                    assertTrue(result, result.contains(if (chinese) "2024年12月31日" else "December 31, 2024"))
                    assertFalse(confirm.isEnabled)
                    assertFalse(activity.findViewById<View>(R.id.suggestion).isShown)
                }
                ask("2024-11-03 01:30 New York to London")
                assertTrue(status.text.contains(if (chinese) "UTC-04:00 或 UTC-05:00" else "UTC-04:00 or UTC-05:00"))
                assertFalse(status.text.contains("London") || status.text.contains("伦敦"))
                assertFalse(confirm.isEnabled)
                ask("2024-03-10 02:30 New York to London")
                assertTrue(status.text.contains(if (chinese) "跳过" else "skips this local time"))
                assertFalse(confirm.isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
