package dev.freedive

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import dev.freedive.GuidePanel.Mode
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideLayoutTest {
    @Test fun narrowPanelFitsCommandsAndKeepsStopReachable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        instrumentation.runOnMainSync {
            for (scale in listOf(1f, 1.8f, 2f)) {
                val config = Configuration(app.resources.configuration).apply {
                    setLocale(Locale.US)
                    screenWidthDp = 320
                    screenHeightDp = 600
                    fontScale = scale
                }
                val context = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Freedive)
                val panel = GuidePanel(context)
                val density = context.resources.displayMetrics.density
                fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(
                    (dp * density).roundToInt(), View.MeasureSpec.EXACTLY)
                for (mode in Mode.entries) {
                    panel.show(mode, true)
                    with(panel.layer) {
                        measure(exact(320), exact(600))
                        layout(0, 0, measuredWidth, measuredHeight)
                    }
                    if (mode == Mode.MARK) {
                        for (action in listOf(R.string.edit, R.string.stop)) {
                            val marks = arrayListOf<View>()
                            panel.layer.findViewsWithText(marks, context.getString(action), View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                            val control = marks.single()
                            assertEquals((48 * density).roundToInt(), control.width)
                            assertEquals((48 * density).roundToInt(), control.height)
                        }
                        assertEquals(View.GONE, panel.stop.visibility)
                        continue
                    }
                    assertEquals(View.VISIBLE, panel.stop.visibility)
                    for (button in listOf(panel.speak, panel.primary, panel.stop)) {
                        if (button.visibility != View.VISIBLE) continue
                        val message = "$mode · ${button.text} at $scale · ${button.width}×${button.height}"
                        assertTrue(message, button.width >= 48 * density && button.height >= 48 * density)
                        val layout = button.layout
                        assertEquals(message, button.text.length, layout.getLineEnd(layout.lineCount - 1))
                        for (line in 0 until layout.lineCount) {
                            assertTrue(message, layout.getLineWidth(line) <= layout.width + 1)
                            if (line > 0) assertEquals(message, ' ', button.text[layout.getLineStart(line) - 1])
                        }
                    }
                }
            }
        }
    }
}
