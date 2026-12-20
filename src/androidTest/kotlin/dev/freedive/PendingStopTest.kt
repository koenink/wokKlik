package dev.freedive

import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Condition
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PendingStopTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pinned = By.res(context.packageName, "pinned_stop")
    private lateinit var activity: MainActivity
    private val query get() = activity.findViewById<EditText>(R.id.command)
    private fun view(id: Int) = activity.findViewById<View>(id)

    @Before fun launch() {
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        activity.usePreviewMode()
    }

    @After fun close() {
        if (::activity.isInitialized) onMain { activity.finish() }
    }

    private fun onMain(block: () -> Unit) {
        instrumentation.runOnMainSync { block() }
        instrumentation.waitForIdleSync()
    }

    private fun shortScreen(): ScrollView {
        lateinit var scroll: ScrollView
        onMain {
            val surface = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            surface.layoutParams = surface.layoutParams.apply {
                height = (320 * context.resources.displayMetrics.density).toInt()
            }
            scroll = (surface as ViewGroup).getChildAt(0) as ScrollView
        }
        return scroll
    }

    @Test fun editingAHintDoesNotExtendItsDeadline() {
        val scroll = shortScreen()
        onMain {
            query.setText("Where is Tide?")
            view(R.id.preview).performClick()
            query.setText("Open i")
        }
        onMain {
            scroll.isSmoothScrollingEnabled = false
            scroll.fullScroll(View.FOCUS_DOWN)
        }
        assertTrue(device.wait(Until.hasObject(pinned), 3000))
        assertTrue(device.wait(Until.gone(pinned), Session.LIFETIME_MS + 5000))
        onMain {
            assertEquals("Open i", query.text.toString())
            query.append("t")
            view(R.id.preview).performClick()
            assertFalse(view(R.id.confirm).isEnabled)
        }
    }

    @Test fun aFinishedTimerKeepsTheOpenToolAndItsDraft() {
        onMain {
            query.setText("Timer 3 seconds")
            view(R.id.preview).performClick()
            view(R.id.confirm).performClick()
            view(R.id.catalog).performClick()
        }
        val search = By.res(context.packageName, "catalog_query")
        checkNotNull(device.wait(Until.findObject(search), 5000)).text = "time"
        val done = By.res("android", "button3").text(activity.getString(R.string.timer_done))
        val result = checkNotNull(device.wait(Until.findObject(done), 8000))
        assertFalse(result.isClickable)
        assertEquals(TextView::class.java.name, result.className)
        assertTrue(device.hasObject(search.text("time")))
        onMain {
            assertFalse(view(R.id.timer_status).keepScreenOn)
            assertFalse(view(R.id.confirm).isEnabled)
        }
    }

    @Test fun stopRemainsReachableWhenTheKeyboardAndAnErrorAreVisible() {
        onMain {
            query.setText("Timer 5 minutes")
            view(R.id.preview).performClick()
            view(R.id.confirm).performClick()
            view(R.id.map).performClick()
        }
        val input = By.res(context.packageName, "argument")
        checkNotNull(device.wait(Until.findObject(input), 5000)).click()
        // The dialog moves as the keyboard opens, even after the app is idle.
        val preview = By.res("android", "button1")
        var last: Rect? = null
        val settled = Condition<UiDevice, Boolean> { ui ->
            val bounds = ui.findObject(preview)?.visibleBounds
            val keyboard = instrumentation.uiAutomation.windows.any {
                it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
            }
            val ready = keyboard && bounds != null && bounds == last
            last = if (keyboard) bounds else null
            ready
        }
        assertTrue("Waiting for Preview above the keyboard", device.wait(settled, 10_000))
        checkNotNull(device.findObject(preview)).click()
        assertTrue(device.wait(Until.hasObject(By.res(context.packageName, "argument_error")), 5000))
        checkNotNull(device.wait(Until.findObject(By.res("android", "button3")), 5000)).click()
        assertTrue(device.wait(Until.gone(input), 5000))
        onMain {
            assertFalse(view(R.id.timer_status).isShown)
            assertFalse(view(R.id.timer_status).keepScreenOn)
        }
    }

    @Test fun stopInsideAToolCancelsAnActiveTimer() {
        val stop = By.res("android", "button3")
        val tools = listOf(R.id.catalog, R.id.timer, R.id.map, R.id.day, R.id.apps, R.id.language)
        for (id in tools) {
            if (id == R.id.language && BuildConfig.FLAVOR == "typed") continue
            onMain {
                query.setText("Set a timer for 5 minutes")
                view(R.id.preview).performClick()
                assertFalse(view(R.id.timer_status).keepScreenOn)
                view(R.id.confirm).performClick()
                assertTrue(view(R.id.timer_status).isShown)
                assertTrue(view(R.id.timer_status).keepScreenOn)
                view(id).performClick()
            }
            val button = checkNotNull(device.wait(Until.findObject(stop), 5000)) {
                "No Stop button in ${context.resources.getResourceEntryName(id)}"
            }
            assertTrue(button.text.equals(activity.getString(R.string.stop), ignoreCase = true))
            button.click()
            assertTrue(device.wait(Until.gone(stop), 5000))
            onMain {
                assertFalse(view(R.id.timer_status).isShown)
                assertFalse(view(R.id.timer_status).keepScreenOn)
                assertFalse(view(R.id.confirm).isEnabled)
                assertEquals(activity.getString(R.string.stopped),
                    activity.findViewById<TextView>(R.id.status).text.toString())
            }
        }
    }
}
