package dev.freedive

import android.content.Intent
import android.view.View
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

class DemoOutcomeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: MainActivity

    @Before fun launch() {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After fun close() {
        instrumentation.runOnMainSync { activity.finish() }
    }

    private fun verifyAfterChange(expected: Int, change: (TextView) -> Unit) {
        instrumentation.runOnMainSync {
            activity.findViewById<EditText>(R.id.command).setText("Open Tide")
            activity.findViewById<View>(R.id.preview).performClick()
            val confirm = activity.findViewById<View>(R.id.confirm)
            assertTrue(confirm.isEnabled)
            confirm.performClick()
            assertFalse(confirm.isEnabled)
            // Change what will actually be shown before the next frame.
            change(activity.findViewById(R.id.detail))
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val status = activity.findViewById<TextView>(R.id.status)
            assertEquals(activity.getString(expected), status.text.toString())
            assertFalse(activity.findViewById<View>(R.id.confirm).isEnabled)
        }
    }

    @Test fun sameLabelWithWrongDetailFails() = verifyAfterChange(R.string.detail_failed) {
        it.text = "Tide · Sheltered lagoon"
    }

    @Test fun invisibleTextFails() = verifyAfterChange(R.string.detail_failed) { it.alpha = 0f }

    @Test fun removedDetailFails() = verifyAfterChange(R.string.detail_failed) {
        it.visibility = View.GONE
    }

    @Test fun stoppingBeforeDrawDoesNotPublishASuccess() = verifyAfterChange(R.string.stopped) {
        activity.findViewById<View>(R.id.stop).performClick()
    }

    @Test fun changingTheDraftTargetDropsTheLastSubmittedHint() {
        val device = UiDevice.getInstance(instrumentation)
        val input = checkNotNull(device.wait(Until.findObject(By.res("dev.freedive", "command")), 5000))
        val confirm = By.res("dev.freedive", "confirm").enabled(true)
        checkNotNull(device.findObject(By.text("Where is Tide?"))).click()
        assertTrue(device.wait(Until.hasObject(By.text("Tide").selected(true)), 3000))
        input.text = "Where is Reef"
        checkNotNull(device.findObject(By.text("Open it"))).click()
        assertFalse("A Reef draft must retire the Tide hint", device.hasObject(confirm))
        assertTrue(device.wait(Until.hasObject(By.text(activity.getString(R.string.find_first))), 3000))
    }

    @Test fun liveMatchCannotApproveOrSupplyAFollowUp() {
        val device = UiDevice.getInstance(instrumentation)
        val input = checkNotNull(device.wait(Until.findObject(By.res("dev.freedive", "command")), 5000))
        val reef = By.text("Reef").selected(true)
        val confirm = By.res("dev.freedive", "confirm").enabled(true)
        input.text = "Where is Reef?"
        assertTrue(device.wait(Until.hasObject(reef), 3000))
        assertFalse(device.hasObject(confirm))
        input.text = "Where is Ree"
        assertTrue(device.wait(Until.gone(reef), 3000))
        input.text = "打开珊瑚礁"
        assertTrue(device.wait(Until.hasObject(reef), 3000))
        input.text = "Open it"
        checkNotNull(device.findObject(By.res("dev.freedive", "preview"))).click()
        assertTrue(device.wait(Until.hasObject(By.text(activity.getString(R.string.find_first))), 3000))
        assertFalse(device.hasObject(confirm))
        assertFalse(device.hasObject(By.res("dev.freedive", "detail")))
    }
}
