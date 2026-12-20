package dev.freedive

import android.app.Activity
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PracticeInkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val ink = By.res(context.packageName, "practice_ink")
    private lateinit var activity: Activity
    private fun view(id: Int) = activity.findViewById<View>(id)
    private val input get() = activity.findViewById<EditText>(R.id.command)
    private val status get() = activity.findViewById<TextView>(R.id.status).text.toString()

    private fun onMain(block: () -> Unit) {
        instrumentation.runOnMainSync { block() }
        instrumentation.waitForIdleSync()
    }

    @Before fun launch() {
        activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        activity.usePreviewMode()
    }

    @After fun finish() = onMain { activity.finishAndRemoveTask() }

    private fun ask(text: String) = onMain {
        input.setText(text)
        view(R.id.preview).performClick()
    }

    private fun expectDrawing() {
        assertTrue(device.wait(Until.hasObject(ink), 5000))
        onMain {
            val layer = view(R.id.practice_ink)
            assertTrue(layer.isShown && layer.getGlobalVisibleRect(Rect()))
            assertFalse(layer.isClickable)
            assertFalse(view(R.id.confirm).isEnabled)
            assertFalse(view(R.id.detail).isShown)
            val stop = view(R.id.pinned_stop).takeIf { it.isShown } ?: view(R.id.stop)
            val bounds = Rect()
            assertTrue(stop.isShown && stop.getGlobalVisibleRect(bounds))
            assertEquals(stop.height, bounds.height())
        }
    }

    private fun expectClear() {
        assertTrue(device.wait(Until.gone(ink), 5000))
        onMain {
            assertFalse(view(R.id.practice_ink).isShown)
            assertFalse(view(R.id.confirm).isEnabled)
        }
    }

    @Test fun oneButtonStepsThroughTheExamplesAndStopResetsIt() {
        val button = activity.findViewById<TextView>(R.id.circle_tide)
        for (id in listOf(R.string.circle_tide, R.string.point_reef, R.string.underline_tide,
                R.string.draw_wave, R.string.draw_star, R.string.draw_heart)) {
            onMain {
                assertEquals(context.getString(id), button.text.toString())
                assertTrue(button.performClick())
                assertEquals(context.getString(id), input.text.toString())
            }
            expectDrawing()
        }
        onMain {
            assertEquals(context.getString(R.string.circle_tide), button.text.toString())
            button.performClick()
            view(R.id.stop).performClick()
            assertEquals(context.getString(R.string.circle_tide), button.text.toString())
        }
        expectClear()
    }

    @Test fun exampleAndTypedMarksNeverOfferApprovalOrAFollowUp() {
        ask("Where is Tide?")
        onMain { view(R.id.circle_tide).performClick() }
        expectDrawing()
        onMain { assertEquals(context.getString(R.string.circle_tide), input.text.toString()) }
        ask("Open it")
        expectClear()
        onMain { assertEquals(context.getString(R.string.find_first), status) }
        ask("Open Reef")
        onMain { assertTrue(view(R.id.confirm).isEnabled) }
        for (command in listOf("指向珊瑚礁", "Underline Tide", "画一道波浪", "Draw a star", "画爱心")) {
            ask(command)
            expectDrawing()
        }
        onMain { (view(R.id.pinned_stop).takeIf { it.isShown } ?: view(R.id.stop)).performClick() }
        expectClear()
        onMain { assertEquals(context.getString(R.string.stopped), status) }
    }

    @Test fun editsListChangesAndLossOfFocusCancelTheDrawing() {
        ask("圈出潮汐")
        expectDrawing()
        onMain { input.append("和珊瑚礁") }
        expectClear()
        onMain { view(R.id.preview).performClick() }
        expectClear()
        ask("Circle Tide")
        expectDrawing()
        onMain { view(R.id.change_list).performClick() }
        expectClear()
        onMain { view(R.id.circle_tide).performClick() }
        expectClear()
        onMain { assertEquals(context.getString(R.string.ambiguous), status) }
        for (request in listOf("Circle Timer", "Underline Stop", "Draw a star and open Reef")) {
            ask(request)
            expectClear()
        }
        ask("Point to Reef")
        expectDrawing()
        onMain { activity.onWindowFocusChanged(false) }
        expectClear()
        onMain { assertEquals(context.getString(R.string.paused), status) }
    }

    @Test fun shortScreenRevealsTheCardAndClearsOnScrollOrResize() {
        lateinit var surface: ViewGroup
        lateinit var scroll: ScrollView
        onMain {
            surface = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
            surface.layoutParams = surface.layoutParams.apply {
                height = (320 * context.resources.displayMetrics.density).toInt()
            }
            scroll = surface.getChildAt(0) as ScrollView
        }
        ask("Circle Tide")
        expectDrawing()
        onMain {
            val label = view(R.id.practice_label)
            val visible = Rect()
            assertTrue(label.getGlobalVisibleRect(visible))
            assertEquals(label.height, visible.height())
            scroll.scrollTo(0, if (scroll.scrollY > 0) 0 else 1)
        }
        expectClear()
        ask("Circle Tide")
        expectDrawing()
        onMain { surface.layoutParams = surface.layoutParams.apply { height -= 8 } }
        expectClear()
    }
}
