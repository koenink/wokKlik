package dev.freedive

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    @Test fun narrowScreenKeepsPrimaryActionsReadableAtLargeTextSizes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        instrumentation.runOnMainSync {
            for (scale in listOf(1f, 1.6f, 2f)) {
                val config = Configuration(app.resources.configuration).apply {
                    setLocale(Locale.US)
                    screenWidthDp = 320
                    screenHeightDp = 600
                    fontScale = scale
                }
                val context = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Freedive)
                val home = HomeScreen(context, listOf(Item(1, "Tide"), Item(2, "Reef")), true) {}
                val density = context.resources.displayMetrics.density
                fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(
                    (dp * density).roundToInt(), View.MeasureSpec.EXACTLY)
                with(home.surface) {
                    measure(exact(320), exact(600))
                    layout(0, 0, measuredWidth, measuredHeight)
                }
                for (button in listOf(home.preview, home.confirm, home.stop, home.timer)) {
                    assertEquals("${button.text} at $scale", 1, button.lineCount)
                    assertTrue(button.width >= 48 * density && button.height >= 48 * density)
                }
            }
        }
    }
}
