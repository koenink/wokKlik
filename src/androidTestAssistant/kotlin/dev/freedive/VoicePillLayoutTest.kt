package dev.freedive

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePillLayoutTest {
    private fun View.displayed(): Boolean =
        visibility == View.VISIBLE && (parent as? View)?.displayed() != false

    @Test fun speechReplacesTheGuideAndKeepsStopReachable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        instrumentation.runOnMainSync {
            for (locale in listOf(Locale.US, Locale.SIMPLIFIED_CHINESE)) {
                for (scale in listOf(1f, 1.8f, 2f)) {
                    val config = Configuration(app.resources.configuration).apply {
                        setLocale(locale)
                        screenWidthDp = 320
                        screenHeightDp = 600
                        fontScale = scale
                    }
                    val ui = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Freedive)
                    val panel = GuidePanel(ui)
                    val pill = panel.voicePill
                    val label = pill.findViewById<TextView>(R.id.pill_message)
                    val stop = pill.findViewById<ImageButton>(R.id.pill_stop)
                    val logo = pill.findViewById<View>(R.id.pill_logo)
                    val meter = pill.findViewById<View>(R.id.pill_meter)
                    val density = ui.resources.displayMetrics.density
                    fun dp(value: Int) = (value * density).roundToInt()
                    fun assertWholeLabel() {
                        assertEquals("$locale at $scale · ${label.text}", 0, label.layout.getEllipsisCount(0))
                    }
                    fun measure() {
                        with(panel.layer) {
                            measure(View.MeasureSpec.makeMeasureSpec(dp(320), View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(dp(600), View.MeasureSpec.EXACTLY))
                            layout(0, 0, measuredWidth, measuredHeight)
                        }
                    }
                    panel.entryOnly = true
                    panel.show(GuidePanel.Mode.ASK, true)
                    measure()
                    assertEquals(dp(240), panel.entry.width)
                    assertTrue(panel.entry.speak.displayed())
                    assertTrue(!panel.stop.displayed())
                    pill.begin()
                    measure()
                    assertTrue(!logo.displayed())
                    assertTrue(meter.displayed())
                    assertTrue(stop.displayed() && stop.drawable != null)
                    assertTrue(stop.width >= dp(48) && stop.height >= dp(48))
                    assertTrue(meter.right <= stop.left || stop.right <= meter.left)
                    assertEquals(ui.getString(R.string.pill_starting), label.text.toString())
                    assertWholeLabel()
                    val expanded = pill.width
                    if (scale == 1f) assertEquals(dp(240), expanded)
                    assertTrue(!panel.stop.displayed())
                    pill.ready()
                    measure()
                    assertEquals(ui.getString(R.string.pill_talk), label.text.toString())
                    assertWholeLabel()
                    assertTrue(logo.displayed())
                    assertTrue(meter.displayed())
                    assertEquals(expanded, pill.width)
                    assertTrue(pill.width < dp(320))
                    assertTrue(stop.width >= dp(48) && stop.height >= dp(48))
                    assertTrue(label.height >= dp(48))
                    pill.partial("Look for a very long synthetic place name in the search field")
                    measure()
                    assertTrue(meter.displayed())
                    assertEquals(expanded, pill.width)
                    assertTrue(stop.width >= dp(48))
                    pill.processing()
                    measure()
                    assertTrue(!logo.displayed())
                    assertTrue(!meter.displayed())
                    assertWholeLabel()
                    assertEquals(expanded, pill.width)
                    assertEquals(View.VISIBLE, stop.visibility)
                    pill.reset()
                    panel.entryOnly = false
                    panel.show(GuidePanel.Mode.ASK, true)
                    measure()
                    assertEquals(View.GONE, pill.visibility)
                    assertTrue(panel.input.text.isEmpty())
                    assertTrue(panel.stop.displayed())
                }
            }
        }
    }
}
