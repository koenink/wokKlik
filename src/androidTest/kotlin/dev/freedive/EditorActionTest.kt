package dev.freedive

import android.content.Intent
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EditorActionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var activity: MainActivity

    @Before fun launch() {
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        activity.usePreviewMode()
    }

    @After fun close() {
        if (::activity.isInitialized) instrumentation.runOnMainSync { activity.finish() }
    }

    @Test fun enterInCommandPreviewsWithoutConfirming() {
        instrumentation.runOnMainSync {
            val field = activity.findViewById<EditText>(R.id.command)
            assertTrue(field.requestFocusFromTouch())
            field.setText("Open Tide")
        }
        device.pressEnter()
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            assertEquals(activity.getString(R.string.open_question, "Tide"),
                activity.findViewById<TextView>(R.id.status).text.toString())
            assertTrue(activity.findViewById<View>(R.id.confirm).isEnabled)
        }
    }

    @Test fun cancelledEnterDoesNotPreviewAndGoStillWorks() {
        instrumentation.runOnMainSync {
            val field = activity.findViewById<EditText>(R.id.command)
            val confirm = activity.findViewById<View>(R.id.confirm)
            assertTrue(field.requestFocusFromTouch())
            field.setText("Open Tide")
            field.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            assertFalse(confirm.isEnabled)
            val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
            field.dispatchKeyEvent(KeyEvent.changeFlags(up, KeyEvent.FLAG_CANCELED))
            assertFalse(confirm.isEnabled)
            field.onEditorAction(EditorInfo.IME_ACTION_GO)
            assertTrue(confirm.isEnabled)
        }
    }

    @Test fun enterInTimerPreviewsWithoutStarting() {
        instrumentation.runOnMainSync { activity.findViewById<View>(R.id.timer).performClick() }
        val field = By.res(context.packageName, "argument")
        val editor = checkNotNull(device.wait(Until.findObject(field), 5000))
        editor.click()
        editor.text = "2"
        device.pressEnter()
        assertTrue(device.wait(Until.gone(field), 3000))
        instrumentation.runOnMainSync {
            assertEquals(activity.getString(R.string.timer_question, "02:00"),
                activity.findViewById<TextView>(R.id.status).text.toString())
            assertTrue(activity.findViewById<View>(R.id.confirm).isEnabled)
            assertFalse(activity.findViewById<View>(R.id.timer_status).isShown)
        }
    }
}
