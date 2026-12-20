package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechChoiceTest {
    @Test fun changingLanguageClearsApprovalWithoutStartingTheMicrophone() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val launch = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val previous = VoicePreference.language
        val activity = instrumentation.startActivitySync(launch)
        try {
            instrumentation.waitForIdleSync()
            val language = activity.findViewById<TextView>(R.id.language)
            val confirm = activity.findViewById<View>(R.id.confirm)
            instrumentation.runOnMainSync {
                activity.findViewById<EditText>(R.id.command).setText("Open Reef")
                activity.findViewById<View>(R.id.preview).performClick()
                assertTrue(confirm.isEnabled)
                language.performClick()
                assertFalse(confirm.isEnabled)
            }
            val choice = By.pkg(activity.packageName).text("普通话")
            checkNotNull(device.wait(Until.findObject(choice), 5000)).click()
            assertTrue(device.wait(Until.gone(choice), 5000))
            instrumentation.runOnMainSync {
                assertEquals(SpeechLanguage.MANDARIN, VoicePreference.language)
                assertEquals(activity.getString(R.string.voice_choice, "普通话"), language.text.toString())
                assertFalse(confirm.isEnabled)
                val state = activity.findViewById<TextView>(R.id.status).text.toString()
                assertTrue(state == activity.getString(R.string.voice_absent) ||
                    state == activity.getString(R.string.language_changed))
                if (state == activity.getString(R.string.voice_absent)) {
                    val command = activity.findViewById<EditText>(R.id.command)
                    val preview = activity.findViewById<View>(R.id.preview)
                    val status = activity.findViewById<TextView>(R.id.status)
                    command.setText("Where is Tide?")
                    preview.performClick()
                    assertEquals(activity.getString(R.string.found, "Tide"), status.text.toString())
                    activity.findViewById<View>(R.id.speak).performClick()
                    assertEquals(activity.getString(R.string.voice_absent), status.text.toString())
                    command.setText("Open it")
                    preview.performClick()
                    assertFalse(confirm.isEnabled)
                    assertEquals(activity.getString(R.string.find_first), status.text.toString())
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                VoicePreference.language = previous
                activity.finish()
            }
        }
    }
}
