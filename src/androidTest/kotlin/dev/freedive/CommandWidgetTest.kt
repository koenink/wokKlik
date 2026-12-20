package dev.freedive

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandWidgetTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = context.packageName
    private val component = ComponentName(context, CommandWidget::class.java)
    private val info by lazy {
        AppWidgetManager.getInstance(context).installedProviders.single { it.provider == component }
    }

    @Suppress("DEPRECATION")
    @Test fun widgetIsPrivateAndNeedsNoPeriodicUpdates() {
        assertFalse(context.packageManager.getReceiverInfo(component, 0).exported)
        assertEquals(R.layout.command_widget, info.initialLayout)
        assertEquals(0, info.updatePeriodMillis)
        assertTrue(info.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0)
    }

    private fun checkLaunch(entry: QuickEntry, launch: (Activity) -> Unit) {
        val target = when (entry) {
            QuickEntry.CATALOG -> By.res(app, "catalog_query")
            QuickEntry.TIMER -> By.res(app, "argument").hint(context.getString(R.string.duration))
            QuickEntry.PLACE -> By.res(app, "argument").hint(context.getString(R.string.place))
            QuickEntry.COMPOSE -> By.res(app, "command").focused(true)
        }
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            activity.usePreviewMode()
            instrumentation.runOnMainSync {
                val command = activity.findViewById<EditText>(R.id.command)
                command.setText("Open Tide")
                val preview = activity.findViewById<View>(R.id.preview)
                preview.requestFocusFromTouch()
                assertTrue(preview.performClick())
                assertTrue(activity.findViewById<View>(R.id.confirm).isEnabled)
                assertFalse(command.hasFocus())
                launch(activity)
            }
            val device = UiDevice.getInstance(instrumentation)
            assertTrue("Missing $target", device.wait(Until.hasObject(target), 5000))
            instrumentation.runOnMainSync {
                assertFalse(activity.isDestroyed)
                assertFalse(activity.findViewById<View>(R.id.confirm).isEnabled)
                assertFalse(activity.findViewById<View>(R.id.detail).isShown)
                assertFalse(activity.findViewById<View>(R.id.timer_status).isShown)
                val text = activity.findViewById<EditText>(R.id.command).text.toString()
                assertTrue(text.isEmpty() || entry != QuickEntry.COMPOSE && text == "Open Tide")
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun widgetButtonsOpenOnlyTheirScreensAndClearApproval() {
        fun click(id: Int, entry: QuickEntry) = checkLaunch(entry) { activity ->
            val intent = widgetIntent(activity, entry)
            assertEquals(app, intent.creatorPackage)
            if (Build.VERSION.SDK_INT >= 31) assertTrue(intent.isImmutable)
            val host = activity.findViewById<ViewGroup>(android.R.id.content)
            val widget = commandWidgetViews(activity).apply(activity, host)
            host.addView(widget, info.minWidth, info.minHeight)
            fun exact(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
            widget.measure(exact(info.minWidth), exact(info.minHeight))
            widget.layout(0, 0, info.minWidth, info.minHeight)
            val button = widget.findViewById<View>(id)
            assertTrue(button.isShown && button.isEnabled)
            assertFalse(button.contentDescription.isNullOrBlank())
            val minimum = (48 * activity.resources.displayMetrics.density).roundToInt()
            assertTrue("Small target: $entry", minOf(button.width, button.height) >= minimum)
            assertTrue(button.performClick())
            host.removeView(widget)
        }
        click(R.id.widget_catalog, QuickEntry.CATALOG)
        click(R.id.widget_timer, QuickEntry.TIMER)
        click(R.id.widget_place, QuickEntry.PLACE)
        click(R.id.widget_compose, QuickEntry.COMPOSE)
    }

    @Test fun composerCannotBeRedirectedOrGivenAnApproval() {
        checkLaunch(QuickEntry.COMPOSE) { activity ->
            val payload = Intent(QuickEntry.TIMER.action, Uri.parse("geo:0,0?q=Reef"))
                .putExtra(Intent.EXTRA_TEXT, "Open Reef")
                .putExtra("confirm", true)
            widgetIntent(activity, QuickEntry.COMPOSE).send(activity, 0, payload)
        }
    }
}
