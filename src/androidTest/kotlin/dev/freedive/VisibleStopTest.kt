package dev.freedive

import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleStopTest {
    @Test fun stopRemainsAvailableAfterScrollingAwayFromAnApprovalOrTimer() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val pinned = By.res(context.packageName, "pinned_stop")
        fun view(id: Int) = activity.findViewById<View>(id)
        fun onMain(block: () -> Unit) {
            instrumentation.runOnMainSync { block() }
            instrumentation.waitForIdleSync()
        }
        try {
            activity.usePreviewMode()
            lateinit var scroll: ScrollView
            onMain {
                val surface = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                surface.layoutParams = surface.layoutParams.apply {
                    height = (320 * context.resources.displayMetrics.density).toInt()
                }
                scroll = (surface as ViewGroup).getChildAt(0) as ScrollView
            }
            for (timer in listOf(false, true)) {
                onMain {
                    val query = activity.findViewById<EditText>(R.id.command)
                    if (timer) query.requestFocusFromTouch() else query.requestFocus()
                    assertTrue(query.hasFocus())
                    query.setText(if (timer) "Set a timer for 5 minutes" else "Open Tide")
                    view(R.id.preview).performClick()
                    assertFalse(query.hasFocus())
                    assertTrue(view(R.id.confirm).isEnabled)
                    if (timer) view(R.id.confirm).performClick()
                }
                // Move focus with the page so Preview cannot pull the list back up.
                onMain {
                    assertFalse(view(R.id.command).hasFocus())
                    scroll.isSmoothScrollingEnabled = false
                    scroll.fullScroll(View.FOCUS_DOWN)
                }
                val button = requireNotNull(device.wait(Until.findObject(pinned), 5000))
                onMain {
                    assertFalse(view(R.id.command).hasFocus())
                    val row = view(R.id.stop).parent as View
                    assertTrue(scroll.scrollY > 0)
                    assertFalse(row.getGlobalVisibleRect(Rect()))
                    val bounds = Rect()
                    assertTrue(view(R.id.pinned_stop).getGlobalVisibleRect(bounds))
                    assertEquals(view(R.id.pinned_stop).height, bounds.height())
                    assertFalse(view(R.id.stop).isShown)
                }
                button.click()
                assertTrue(device.wait(Until.gone(pinned), 5000))
                onMain {
                    assertFalse(view(R.id.confirm).isEnabled)
                    assertFalse(view(R.id.timer_status).isShown)
                    assertEquals(activity.getString(R.string.stopped),
                        activity.findViewById<TextView>(R.id.status).text.toString())
                    scroll.scrollTo(0, 0)
                }
            }
        } finally {
            onMain { activity.finish() }
        }
    }
}
