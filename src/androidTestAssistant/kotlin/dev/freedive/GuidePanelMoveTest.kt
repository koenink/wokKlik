package dev.freedive

import android.content.res.Configuration
import android.graphics.Insets
import android.graphics.Rect
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import androidx.test.platform.app.InstrumentationRegistry
import dev.freedive.GuidePanel.Mode
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidePanelMoveTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private fun dp(n: Int) = (n * app.resources.displayMetrics.density).roundToInt()

    private fun panel(locale: Locale): GuidePanel {
        val config = Configuration(app.resources.configuration).apply {
            setLocale(locale)
            screenWidthDp = 320
            screenHeightDp = 600
            fontScale = 1.3f
        }
        val context = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Freedive)
        return GuidePanel(context).apply {
            show(Mode.ASK, true)
            status.setText(R.string.guide_intro)
            input.setText("Where is Sea")
            input.setSelection(3, 5)
        }
    }

    private fun GuidePanel.bounds(view: View) = Rect(0, 0, view.width, view.height).also {
        layer.offsetDescendantRectToMyCoords(view, it)
    }

    private fun GuidePanel.layout() {
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, dp(24), 0, dp(24)))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, dp(250)))
            .build()
        layer.dispatchApplyWindowInsets(insets)
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(dp(n), View.MeasureSpec.EXACTLY)
        layer.measure(exact(320), exact(600))
        layer.layout(0, 0, dp(320), dp(600))
    }

    @Test fun partialTargetsCannotGetAnOutlineOrAnInvisibleDraftMatch() {
        instrumentation.runOnMainSync {
            with(panel(Locale.US)) {
                layout()
                assertFalse(highlight(Rect(dp(4), dp(560), dp(116), dp(586))))
                assertFalse(highlight(Rect(dp(4), dp(12), dp(116), dp(34))))
                assertFalse(highlight(Rect(-1, dp(50), dp(116), dp(76))))
                assertFalse(highlight(Rect(dp(4), dp(332), dp(116), dp(368)), draft = true))
                assertFalse(highlight(Rect(dp(4), dp(462), dp(116), dp(488)), draft = true))
                assertTrue(highlight(Rect(dp(4), dp(462), dp(116), dp(488))))
            }
        }
    }

    @Test fun accessibleGripPreservesInputAboveKeyboardInBothLanguages() {
        instrumentation.runOnMainSync {
            for (locale in listOf(Locale.US, Locale.SIMPLIFIED_CHINESE)) with(panel(locale)) {
                val grip = layer.findViewById<View>(R.id.guide_move)
                val chinese = locale == Locale.SIMPLIFIED_CHINESE
                layout()
                assertEquals(if (chinese) "将引导面板移到顶部" else "Move guide to top", grip.contentDescription)
                assertEquals(dp(48), grip.width)
                assertEquals(dp(48), grip.height)
                assertTrue(bounds(stop).bottom <= dp(350))
                val lower = bounds(input)
                assertTrue(grip.performClick())
                layout()
                assertEquals(if (chinese) "将引导面板移到底部" else "Move guide to bottom", grip.contentDescription)
                assertTrue(bounds(grip).top >= dp(24))
                assertTrue(bounds(input).top < lower.top)
                assertEquals("Where is Sea", input.text.toString())
                assertEquals(3, input.selectionStart)
                assertEquals(5, input.selectionEnd)
                show(Mode.ASK, true)
                layout()
                assertTrue(bounds(input).top < lower.top)
                assertEquals(View.VISIBLE, stop.visibility)
                assertTrue(bounds(stop).bottom <= dp(350))
            }
        }
    }

    @Test fun cancelledHorizontalAndStaleGesturesCannotMoveTheGuide() {
        instrumentation.runOnMainSync {
            with(panel(Locale.US)) {
                layout()
                val grip = layer.findViewById<View>(R.id.guide_move)
                val down = SystemClock.uptimeMillis()
                fun touch(action: Int, x: Int = 24, y: Int = 24) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                        dp(x).toFloat(), dp(y).toFloat(), 0)
                    try {
                        grip.onTouchEvent(event)
                    } finally {
                        event.recycle()
                    }
                }
                touch(MotionEvent.ACTION_DOWN)
                touch(MotionEvent.ACTION_UP, x = -80)
                touch(MotionEvent.ACTION_DOWN)
                touch(MotionEvent.ACTION_MOVE, y = -80)
                touch(MotionEvent.ACTION_CANCEL)
                assertEquals("Move guide to top", grip.contentDescription)
                touch(MotionEvent.ACTION_DOWN)
                show(Mode.MARK, true)
                assertFalse(grip.visibility == View.VISIBLE)
                assertFalse(grip.performClick())
                assertEquals("Move guide to top", grip.contentDescription)
                val controls = arrayListOf<View>()
                layer.findViewsWithText(controls, "Stop", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                assertEquals(View.VISIBLE, controls.single().visibility)
                show(Mode.ASK, true)
                touch(MotionEvent.ACTION_UP, y = -80)
                assertEquals("Move guide to top", grip.contentDescription)
                assertEquals(View.VISIBLE, stop.visibility)
            }
        }
    }

    @Test fun obscuredDraftTemporarilyOverridesTheChosenEdge() {
        instrumentation.runOnMainSync {
            with(panel(Locale.US)) {
                layout()
                val grip = layer.findViewById<View>(R.id.guide_move)
                assertTrue(grip.performClick())
                layout()
                val initial = bounds(input)
                assertTrue(highlight(Rect(dp(16), dp(64), dp(144), dp(88)), draft = true))
                layout()
                assertTrue("Overlapping draft needs a new layout", layer.viewTreeObserver.dispatchOnPreDraw())
                layout()
                assertFalse("Moved draft should draw immediately", layer.viewTreeObserver.dispatchOnPreDraw())
                assertFalse(grip.performClick())
                assertTrue(bounds(status).top > dp(94))
                clearHighlight()
                layout()
                assertEquals(initial, bounds(input))
                assertEquals("Move guide to bottom", grip.contentDescription)
            }
        }
    }
}
