package dev.freedive

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutManager
import android.net.Uri
import android.service.quicksettings.TileService
import android.view.View
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAccessTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun launcherShortcutsOpenOnlyThisVariantsScreens() {
        val manager = context.getSystemService(ShortcutManager::class.java)
        val tile = quickTileIntent(context)
        if (BuildConfig.FLAVOR == "control") {
            assertEquals(ASK_PIP, tile.action)
            assertEquals(ComponentName(context, "dev.freedive.PipEntry"), tile.component)
            val shortcuts = manager.manifestShortcuts.associate { shortcut ->
                val intent = requireNotNull(shortcut.intent)
                assertTrue(shortcut.isEnabled)
                assertEquals(tile.component, intent.component)
                assertNull(intent.data)
                assertNull(quickEntry(intent))
                shortcut.id to intent.action
            }
            assertEquals(mapOf(
                "ask_pip" to ASK_PIP,
                "pip_settings" to "dev.freedive.quick.PIP_SETTINGS"
            ), shortcuts)
            return
        }
        assertEquals(QuickEntry.COMPOSE, quickEntry(tile))
        val entries = manager.manifestShortcuts.associate { shortcut ->
            val intent = requireNotNull(shortcut.intent)
            assertTrue(shortcut.isEnabled)
            assertEquals(ComponentName(context, MainActivity::class.java), intent.component)
            assertNull(intent.data)
            shortcut.id to quickEntry(intent)
        }
        assertEquals(mapOf(
            "timer" to QuickEntry.TIMER,
            "catalog" to QuickEntry.CATALOG,
            "place" to QuickEntry.PLACE
        ), entries)
    }

    @Test fun unknownOrRedirectedRequestsCannotBecomeQuickEntries() {
        val intent = quickComposeIntent(context)
        assertEquals(QuickEntry.COMPOSE, quickEntry(intent))
        assertNull(quickEntry(Intent(intent).setAction(Intent.ACTION_MAIN)))
        assertNull(quickEntry(Intent(intent).setAction("dev.freedive.quick.CONFIRM")))
        assertNull(quickEntry(Intent(intent).setComponent(null)))
        assertNull(quickEntry(Intent(intent).setClassName("other.app", MainActivity::class.java.name)))
        assertNull(quickEntry(Intent(intent).setClass(context, CommandTile::class.java)))
        assertNull(quickEntry(Intent(intent).setData(Uri.parse("geo:0,0?q=Tide"))))
        assertNull(quickEntry(Intent(intent).apply { clipData = ClipData.newPlainText("command", "Open camera") }))
        assertNull(quickEntry(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
    }

    @Test fun extrasCannotChooseTheScreenOrCreateACommand() {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("entry", "TIMER")
            .putExtra(Intent.EXTRA_TEXT, "Open camera")
            .putExtra("confirm", true)
        assertNull(quickEntry(intent))
        intent.action = QuickEntry.COMPOSE.action
        assertEquals(QuickEntry.COMPOSE, quickEntry(intent))
    }

    @Test fun warmTimerShortcutClearsPendingApproval() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val launch = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(launch)
        try {
            activity.usePreviewMode()
            val payload = "Set a timer for 5 minutes"
            instrumentation.runOnMainSync {
                activity.findViewById<EditText>(R.id.command).setText("Open Tide")
                activity.findViewById<View>(R.id.preview).performClick()
                assertTrue(activity.findViewById<View>(R.id.confirm).isEnabled)
                activity.startActivity(Intent(context, MainActivity::class.java)
                    .setAction(QuickEntry.TIMER.action)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(Intent.EXTRA_TEXT, payload)
                    .putExtra("confirm", true))
            }
            val device = UiDevice.getInstance(instrumentation)
            val field = By.res(context.packageName, "argument").hint(context.getString(R.string.duration))
            assertTrue(device.wait(Until.hasObject(field), 5000))
            instrumentation.runOnMainSync {
                assertFalse(activity.isDestroyed)
                assertFalse(activity.findViewById<View>(R.id.confirm).isEnabled)
                assertFalse(activity.findViewById<View>(R.id.detail).isShown)
                assertFalse(activity.findViewById<View>(R.id.timer_status).isShown)
                assertFalse(activity.findViewById<EditText>(R.id.command).text.toString() == payload)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Suppress("DEPRECATION")
    @Test fun onlyTheSystemCanBindTheComposerTile() {
        val tile = Intent(TileService.ACTION_QS_TILE).setPackage(context.packageName)
        val service = requireNotNull(context.packageManager.resolveService(tile, 0)).serviceInfo
        assertEquals(CommandTile::class.java.name, service.name)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", service.permission)
        assertTrue(service.exported)
    }
}
