package dev.freedive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.TextView
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class TimerPasteTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context = instrumentation.targetContext
    private lateinit var activity: MainActivity

    @Before fun launchTimer() {
        // This test replaces the clipboard on a disposable emulator.
        assumeTrue(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            assertTrue(activity.findViewById<View>(R.id.timer).performClick())
        }
        val field = By.res(context.packageName, "argument").hint(context.getString(R.string.duration))
        checkNotNull(device.wait(Until.findObject(field), 5000)).click()
        instrumentation.waitForIdleSync()
    }

    @After fun close() {
        if (::activity.isInitialized) instrumentation.runOnMainSync { activity.finish() }
    }

    private fun pasteAndPreview(value: String, expectedTime: String? = null) {
        lateinit var field: EditText
        lateinit var error: TextView
        lateinit var pasted: String
        instrumentation.runOnMainSync {
            val dialog = WindowInspector.getGlobalWindowViews()
                .single { it.findViewById<View>(R.id.argument) != null }
            field = dialog.findViewById(R.id.argument)
            error = dialog.findViewById(R.id.argument_error)
            assertTrue(field.isShown && field.hasWindowFocus() && field.hasFocus())
            val clipboard = activity.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Timer test", value))
            try {
                assertTrue(field.onTextContextMenuItem(android.R.id.paste))
                pasted = field.text.toString()
            } finally {
                clipboard.clearPrimaryClip()
            }
            val preview = dialog.findViewById<View>(android.R.id.button1)
            assertTrue(preview.isShown && preview.isEnabled && preview.performClick())
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val confirm = activity.findViewById<View>(R.id.confirm)
            val status = activity.findViewById<TextView>(R.id.status).text.toString()
            val result = "Pasted '$value', field showed '$pasted', status '$status', Confirm enabled=${confirm.isEnabled}"
            assertFalse(result, activity.findViewById<View>(R.id.timer_status).isShown)
            assertEquals(result, value, pasted)
            if (expectedTime == null) {
                assertFalse(result, confirm.isEnabled)
                assertTrue(result, field.isAttachedToWindow && field.isShown && error.isShown)
                assertEquals(result, value, field.text.toString())
                assertEquals(result, activity.getString(R.string.duration_error), error.text.toString())
            } else {
                assertFalse(result, field.isAttachedToWindow)
                assertTrue(result, confirm.isShown && confirm.isEnabled)
                assertEquals(result, activity.getString(R.string.timer_question, expectedTime), status)
            }
        }
    }

    @Test fun decimalIsNotFifteenMinutes() = pasteAndPreview("1.5")
    @Test fun negativeIsNotFiveMinutes() = pasteAndPreview("-5")
    @Test fun clockTextIsNotOneHundredThirtyMinutes() = pasteAndPreview("1:30")
    @Test fun wholeMinutesOnlyPreview() = pasteAndPreview("15", "15:00")
}
