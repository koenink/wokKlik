package dev.freedive

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutManager
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PipEntryTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext

    @Suppress("DEPRECATION")
    @Test fun onlyAndroidAndFreediveCanInvokeThePrompt() {
        val manager = app.packageManager
        val entry = manager.getActivityInfo(ComponentName(app, PipEntry::class.java), 0)
        assertFalse(entry.exported)
        val gesture = manager.getServiceInfo(ComponentName(app, DiveSessions::class.java), 0)
        assertEquals("android.permission.BIND_VOICE_INTERACTION", gesture.permission)
    }

    private fun opened(type: Class<out Activity>, start: () -> Unit, check: (Activity) -> Unit) {
        val monitor = inst.addMonitor(type.name, null, false)
        try {
            inst.runOnMainSync(start)
            val screen = checkNotNull(inst.waitForMonitorWithTimeout(monitor, 5000))
            try {
                screen.awaitCommandFocus()
                check(screen)
            } finally {
                inst.runOnMainSync { screen.finish() }
            }
        } finally {
            inst.removeMonitor(monitor)
        }
    }

    @Test fun settingsShortcutLeadsToSupportedEntryOptions() {
        val settings = app.getSystemService(ShortcutManager::class.java).manifestShortcuts
            .single { it.id == "pip_settings" }
        opened(PipSettings::class.java, { app.startActivity(requireNotNull(settings.intent)) }) { screen ->
            opened(PipEntrySettings::class.java, {
                screen.findViewById<View>(R.id.pip_entries).performClick()
            }) { choices ->
                inst.runOnMainSync {
                    assertTrue(choices.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                    val roles = app.getSystemService(RoleManager::class.java)
                    assertEquals(roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT),
                        choices.findViewById<View>(R.id.pip_choose_assistant) != null)
                    assertEquals(Build.VERSION.SDK_INT >= 33, choices.findViewById<View>(R.id.pip_tile_add) != null)
                }
            }
        }
    }

    @Test fun missingServiceOpensSetupWithoutStartingAnything() {
        assumeTrue(ControlService.connected == null)
        opened(ControlActivity::class.java, {
            app.startActivity(quickTileIntent(app).putExtra(Intent.EXTRA_TEXT, "Open a test app"))
        }) { screen ->
            inst.runOnMainSync {
                assertTrue(screen.findViewById<View>(R.id.control_toggle).isShown)
                assertFalse(LiveCallService.active)
                assertFalse(screen.findViewById<View>(R.id.model_stop).isShown)
            }
        }
    }
}
