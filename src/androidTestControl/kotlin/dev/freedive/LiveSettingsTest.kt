package dev.freedive

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

private fun planner() = ModelSession(PlannerConfig(ModelProvider.OPENAI.url, "example",
    "example-key", provider = ModelProvider.OPENAI), null)

class LiveSettingsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val previous = ModelSession.current
    private lateinit var host: Activity

    private fun open(screen: Class<out Activity> = LiveSettings::class.java) {
        host = inst.startActivitySync(Intent(context, screen)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        host.awaitCommandFocus()
        inst.runOnMainSync {
            assertTrue(host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertFalse(LiveCallService.active)
        }
    }

    @After fun close() {
        inst.runOnMainSync {
            if (::host.isInitialized) host.finish()
            ModelSession.current = previous
        }
    }

    @Test fun liveSessionsAreVisibleBeforeModelSelection() {
        ModelSession.current = null
        open(PipSettings::class.java)
        inst.runOnMainSync {
            val entry = host.findViewById<View>(R.id.live_sessions)
            assertTrue(entry.isShown && entry.isEnabled && entry.filterTouchesWhenObscured)
        }
    }

    @Test fun chatGptUsersSeeTheSeparateSkydiveChoiceFirst() {
        val provider = ModelProvider.CHATGPT
        val account = ProviderAccount.chatGpt("example", JSONObject()
            .put("scope", "chatgpt.tokens.use.direct").put("token_type", "Bearer")
            .put("access_token", "synthetic").put("expires_in", 3600))
        val model = ModelSession(PlannerConfig(provider.url, "example", provider = provider, account = account), null)
        ModelSession.current = model
        open()
        inst.runOnMainSync {
            val joyride = host.findViewById<View>(R.id.live_joyride)
            val native = host.findViewById<TextView>(R.id.live_action)
            assertTrue((joyride.parent as View).top < (native.parent as View).top)
            assertEquals(context.getString(R.string.live_choose_planner), native.text)
            assertSame(model, ModelSession.current)
        }
    }

    @Test fun settingUpActionsDoesNotCarryOverAnUnrelatedKeyOrAcceptRealtime() {
        val original = ModelSession(PlannerConfig("https://one.example/v1", "test", "other-only"), null)
        ModelSession.current = original
        open()
        val monitor = inst.addMonitor(ModelSettings::class.java.name, null, false)
        try {
            inst.runOnMainSync {
                val action = host.findViewById<TextView>(R.id.live_action)
                assertEquals(context.getString(R.string.live_choose_planner), action.text)
                action.performClick()
            }
            val editor = checkNotNull(inst.waitForMonitorWithTimeout(monitor, 5000))
            try {
                editor.awaitCommandFocus()
                inst.runOnMainSync {
                    val key = editor.findViewById<EditText>(R.id.model_token)
                    val name = editor.findViewById<EditText>(R.id.model_id)
                    assertTrue(key.text.isEmpty() && name.text.isEmpty())
                    key.setText("example-key")
                    name.setText("gpt-realtime")
                    editor.findViewById<View>(R.id.model_apply).performClick()
                    assertEquals(context.getString(R.string.live_planner_hint), name.error)
                    assertSame(original, ModelSession.current)
                }
            } finally {
                inst.runOnMainSync { editor.finish() }
            }
        } finally {
            inst.removeMonitor(monitor)
        }
    }

    @Test fun choosingAnOpenAiModelDoesNotEnableAgentMode() {
        ModelSession.current = planner()
        open()
        inst.runOnMainSync {
            val action = host.findViewById<TextView>(R.id.live_action)
            assertTrue(action.filterTouchesWhenObscured)
            assertEquals(context.getString(R.string.pip_settings), action.text)
            assertEquals(context.getString(R.string.live_needs_agent), host.findViewById<TextView>(R.id.live_notice).text)
            assertFalse(context.agentScreenAccess)
        }
    }

    @Test fun joyrideHandoffHasNoSessionData() {
        ModelSession.current = planner()
        open()
        var launch: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
                launch = intent
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        inst.addMonitor(monitor)
        try {
            inst.runOnMainSync {
                val external = host.findViewById<TextView>(R.id.live_joyride)
                assertTrue(external.isEnabled && external.filterTouchesWhenObscured)
                external.performClick()
                val request = checkNotNull(launch)
                assertNull(request.extras)
                assertNull(request.clipData)
                if (request.component == null) {
                    assertEquals(Intent.ACTION_VIEW, request.action)
                    assertEquals("https://github.com/fundotinc/joyride", request.dataString)
                } else {
                    assertEquals("inc.fun.joyride", request.component?.packageName)
                    assertNull(request.data)
                }
                assertFalse(LiveCallService.active)
            }
        } finally {
            inst.removeMonitor(monitor)
        }
    }
}

class LiveConsentTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext

    @Test fun cancellationLeavesSharingOff() = request(replaceModel = false)

    @Test fun staleApprovalCannotStartAnotherModelsSession() = request(replaceModel = true)

    private fun request(replaceModel: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val previous = ModelSession.current
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        var host: Activity? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
                if (!replaceModel) return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                ModelSession.current = planner()
                context.agentScreenAccess = true
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent())
            }
        }
        try {
            check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            val device = UiDevice.getInstance(inst)
            val service = device.awaitControl()
            inst.runOnMainSync {
                service.hide()
                ModelSession.current = planner()
                context.agentScreenAccess = true
            }
            val page = inst.startActivitySync(Intent(context, LiveSettings::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            page.awaitCommandFocus()
            inst.addMonitor(monitor)
            host = page
            inst.runOnMainSync {
                val start = page.findViewById<TextView>(R.id.live_action)
                assertEquals(context.getString(R.string.live_start), start.text)
                assertFalse(LiveCallService.active)
                start.performClick()
            }
            val expected = if (replaceModel) R.string.live_cannot_start else R.string.live_cancelled
            assertTrue(device.wait(Until.hasObject(
                By.res(context.packageName, "live_problem").text(context.getString(expected))
            ), 5000))
            inst.runOnMainSync {
                assertTrue(page.findViewById<View>(R.id.live_action).isEnabled)
                assertFalse(LiveCallService.active || context.agentVision)
            }
        } finally {
            if (host != null) inst.removeMonitor(monitor)
            inst.runOnMainSync {
                host?.finish()
                ModelSession.current = previous
            }
            config.uiAutomationFlags = flags
        }
    }
}
