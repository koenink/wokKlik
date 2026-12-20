package dev.freedive

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAnswersUiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun aStatusQuestionRevokesThePreviousApproval() {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val field = activity.findViewById<EditText>(R.id.command)
                val preview = activity.findViewById<View>(R.id.preview)
                val confirm = activity.findViewById<View>(R.id.confirm)
                val status = activity.findViewById<TextView>(R.id.status)
                field.setText("Open Tide")
                assertTrue(preview.performClick())
                assertTrue(confirm.isEnabled)
                field.setText("安卓版本是多少？")
                assertFalse(confirm.isEnabled)
                assertTrue(preview.performClick())
                assertEquals(activity.getString(R.string.device_android, Build.VERSION.RELEASE), status.text.toString())
                assertFalse(confirm.isEnabled)
                assertFalse(activity.findViewById<View>(R.id.suggestion).isShown)
                field.setText("Open Camera")
                assertTrue(preview.performClick())
                assertTrue(confirm.isEnabled)
                field.setText("东京现在几点？")
                assertTrue(preview.performClick())
                assertTrue(status.text.contains("UTC+09:00"))
                assertFalse(confirm.isEnabled)
                assertFalse(activity.findViewById<View>(R.id.suggestion).isShown)
                field.setText("请问 东京 现在 几点？")
                assertTrue(preview.performClick())
                assertTrue(status.text.toString(), status.text.contains("UTC+09:00"))
                assertFalse(confirm.isEnabled)
                field.setText("Time in Tokyo then open Camera")
                assertTrue(preview.performClick())
                assertEquals(activity.getString(R.string.no_match), status.text.toString())
                assertFalse(confirm.isEnabled)
                field.setText("Battery and storage")
                assertTrue(preview.performClick())
                assertEquals(activity.getString(R.string.no_match), status.text.toString())
                assertFalse(confirm.isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun outputUsesTheAppLocaleRegardlessOfQuestionLanguage() {
        val context = instrumentation.targetContext
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.SIMPLIFIED_CHINESE)
        }
        val chinese = context.createConfigurationContext(configuration)
        assertEquals("安卓版本 ${Build.VERSION.RELEASE}", deviceAnswer(chinese, "Android version"))
        assertEquals("剩余电量 63%。", chinese.getString(R.string.device_battery, 63))
        assertTrue(deviceAnswer(chinese, "Uptime")?.startsWith("已开机") == true)
        assertTrue(deviceAnswer(chinese, "What day is it today?")?.contains("星期") == true)
        val tokyo = requireNotNull(deviceAnswer(chinese, "Time in Tokyo"))
        assertTrue(tokyo.startsWith("东京 · "))
        assertTrue(tokyo.contains("UTC+09:00"))
        assertTrue(tokyo.contains("星期"))
    }
}
