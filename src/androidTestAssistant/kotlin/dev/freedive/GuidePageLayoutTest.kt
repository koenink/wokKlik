package dev.freedive

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Insets
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import androidx.test.platform.app.InstrumentationRegistry
import dev.freedive.GuidePanel.Mode
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidePageLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val labels = (1..17).map { "Tile $it" } + "TILE 9"
    private fun dp(n: Int) = (n * app.resources.displayMetrics.density).roundToInt()

    private fun GuidePanel.named(name: String): View {
        val views = ArrayList<View>()
        layer.findViewsWithText(views, name, View.FIND_VIEWS_WITH_TEXT or View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        return views.single { it.contentDescription?.toString() == name || (it as? Button)?.text?.toString() == name }
    }

    @Test fun narrowScreensKeepBothArrowsFindAndStopAboveTheKeyboard() {
        instrumentation.runOnMainSync {
            for (locale in listOf(Locale.US, Locale.SIMPLIFIED_CHINESE)) for (scale in listOf(1f, 2f)) {
                val config = Configuration(app.resources.configuration).apply {
                    setLocale(locale)
                    screenWidthDp = 320
                    screenHeightDp = 600
                    fontScale = scale
                }
                val context = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Freedive)
                val panel = GuidePanel(context)
                panel.show(Mode.LABELS, true)
                panel.displayChoices(guideChoices(labels, ""), {}, {})
                val insets = WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, dp(24), 0, dp(24)))
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, dp(250)))
                    .build()
                panel.layer.dispatchApplyWindowInsets(insets)
                fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(dp(n), View.MeasureSpec.EXACTLY)
                panel.layer.measure(exact(320), exact(600))
                panel.layer.layout(0, 0, dp(320), dp(600))
                val chinese = locale == Locale.SIMPLIFIED_CHINESE
                val previous = panel.named(if (chinese) "上一页文字" else "Previous page of labels")
                val next = panel.named(if (chinese) "下一页文字" else "Next page of labels")
                assertFalse(previous.isEnabled)
                assertTrue(next.isEnabled)
                assertTrue(panel.status.text.startsWith(if (chinese) "第 1 至 8 项，共 17 项" else "Labels 1 to 8 of 17"))
                var edge = 0
                for (view in listOf(previous, next, panel.primary, panel.stop)) {
                    val bounds = Rect(0, 0, view.width, view.height)
                    panel.layer.offsetDescendantRectToMyCoords(view, bounds)
                    assertTrue(bounds.left >= edge && bounds.right <= dp(320))
                    assertTrue(bounds.top >= dp(24) && bounds.bottom <= dp(350))
                    assertTrue(bounds.width() >= dp(48) && bounds.height() >= dp(48))
                    edge = bounds.right
                }
            }
        }
    }

    @Test fun staleButtonsAndRemovedChipsCannotAffectTheNextPageOrSession() {
        val host = instrumentation.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val panel = GuidePanel(host)
                host.setContentView(panel.layer)
                panel.show(Mode.LABELS, true)
                val selected = mutableListOf<String>()
                var changes = 0
                fun show(offset: Int) {
                    changes++
                    panel.displayChoices(guideChoices(labels, panel.input.text.toString(), offset), ::show) {
                        selected += it
                    }
                }
                show(0)
                val first = panel.named("Tile 1")
                val next = panel.named(app.getString(R.string.guide_next))
                assertTrue(next.isAttachedToWindow)
                next.performClick()
                val duplicate = panel.named("Tile 9 × 2")
                assertFalse(duplicate.isEnabled)
                duplicate.performClick()
                first.performClick()
                next.performClick()
                assertEquals(2, changes)
                val previous = panel.named(app.getString(R.string.guide_previous))
                val removed = panel.named("Tile 10")
                panel.input.setText("Tile 11")
                show(0)
                previous.performClick()
                removed.performClick()
                assertEquals(3, changes)
                assertTrue(selected.isEmpty())
                val current = panel.named("Tile 11")
                current.performClick()
                assertEquals(listOf("Tile 11"), selected)
                panel.show(Mode.ASK, true)
                panel.show(Mode.LABELS, true)
                show(0)
                current.performClick()
                assertEquals(listOf("Tile 11"), selected)
                assertEquals(Mode.LABELS, panel.mode)
                assertEquals(View.VISIBLE, panel.stop.visibility)
            }
        } finally {
            instrumentation.runOnMainSync { host.finishAndRemoveTask() }
        }
    }
}
