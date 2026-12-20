package dev.freedive

import android.Manifest.permission.RECORD_AUDIO
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_DENIED
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Rect
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.MonitoringInstrumentation
import androidx.test.runner.intercepting.SingleActivityFactory
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MicrophonePermissionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation() as MonitoringInstrumentation
    private val context = instrumentation.targetContext
    private lateinit var activity: MainActivity
    private var permission = PERMISSION_DENIED
    private var rationale = false
    private var requests = 0
    private val tip get() = activity.findViewById<TextView>(R.id.setup_voice_tip)
    private val status get() = activity.findViewById<TextView>(R.id.status).text.toString()
    private val confirm get() = activity.findViewById<View>(R.id.confirm)

    @Before fun launch() {
        val factory = object : SingleActivityFactory<MainActivity>(MainActivity::class.java) {
            override fun create(intent: Intent) = object : MainActivity() {
                override val voice by lazy { LocalVoice(this::getString) { error("Unexpected voice input") } }

                override fun checkSelfPermission(permission: String) =
                    if (permission == RECORD_AUDIO) this@MicrophonePermissionTest.permission
                    else super.checkSelfPermission(permission)

                override fun shouldShowRequestPermissionRationale(permission: String) = rationale

                override fun requestMicrophone() {
                    requests++
                }
            }
        }
        instrumentation.interceptActivityUsing(factory)
        try {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            activity = instrumentation.startActivitySync(intent) as MainActivity
        } finally {
            instrumentation.useDefaultInterceptingActivityFactory()
        }
        instrumentation.waitForIdleSync()
    }

    @After fun close() = instrumentation.runOnMainSync {
        if (::activity.isInitialized) activity.finish()
    }

    private fun speak() {
        assertTrue(activity.findViewById<View>(R.id.speak).performClick())
    }

    private fun respond(result: Int) {
        permission = result
        activity.onRequestPermissionsResult(1, arrayOf(RECORD_AUDIO), intArrayOf(result))
    }

    @Test fun deniedWithoutAnotherPromptShowsAppPermissionPath() {
        instrumentation.runOnMainSync {
            assertEquals(activity.getString(R.string.setup_voice_permission), tip.text.toString())
            assertEquals(0, requests)
            speak()
            assertEquals(1, requests)
            respond(PERMISSION_DENIED)
            assertEquals(activity.getString(R.string.setup_voice_review), status)
            activity.findViewById<EditText>(R.id.command).setText("Open Reef")
            activity.findViewById<View>(R.id.preview).performClick()
            assertTrue(confirm.isEnabled)
            speak()
            assertEquals(1, requests)
            assertFalse(confirm.isEnabled)
            assertEquals(activity.getString(R.string.setup_voice_review), status)
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            tip.requestRectangleOnScreen(Rect(0, 0, tip.width, tip.height), true)
        }
        val device = UiDevice.getInstance(instrumentation)
        val visible = checkNotNull(device.wait(Until.findObject(By.res(context.packageName, "setup_voice_tip")), 5000))
        assertEquals(activity.getString(R.string.setup_voice_review), visible.text)
    }

    @Test fun ordinaryDenialAllowsAnotherExplicitRequestAndGrantDoesNotListen() = instrumentation.runOnMainSync {
        speak()
        rationale = true
        respond(PERMISSION_DENIED)
        assertEquals(activity.getString(R.string.microphone_denied), status)
        assertEquals(activity.getString(R.string.setup_voice_permission), tip.text.toString())
        assertEquals(1, requests)
        speak()
        assertEquals(2, requests)
        respond(PERMISSION_GRANTED)
        assertEquals(activity.getString(R.string.microphone_allowed), status)
        assertEquals(activity.getString(R.string.setup_voice_try), tip.text.toString())
        assertFalse(confirm.isEnabled)
    }

    @Test fun interruptedPromptDoesNotSendUsersToSettings() = instrumentation.runOnMainSync {
        speak()
        activity.onRequestPermissionsResult(1, emptyArray(), intArrayOf())
        assertEquals(activity.getString(R.string.setup_voice_permission), tip.text.toString())
        speak()
        assertEquals(2, requests)
    }

    @Test fun returningWithPermissionClearsReviewHelpWithoutListening() = instrumentation.runOnMainSync {
        speak()
        respond(PERMISSION_DENIED)
        assertEquals(activity.getString(R.string.setup_voice_review), status)
        instrumentation.callActivityOnPause(activity)
        permission = PERMISSION_GRANTED
        instrumentation.callActivityOnResume(activity)
        assertEquals(activity.getString(R.string.setup_voice_try), tip.text.toString())
        assertEquals(activity.getString(R.string.microphone_allowed), status)
        assertEquals(1, requests)
        assertFalse(confirm.isEnabled)
    }
}
