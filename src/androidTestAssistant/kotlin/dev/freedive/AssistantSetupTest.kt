package dev.freedive

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.service.voice.VoiceInteractionService
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantSetupTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext

    @Test fun openingSetupReflectsAndroidWithoutRequestingAudio() {
        val permission = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        val launch = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(launch)
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val active = VoiceInteractionService.isActiveService(app, ComponentName(app, DiveService::class.java))
                val engine = LocalVoice(app).isAvailable()
                val granted = permission == PackageManager.PERMISSION_GRANTED
                fun state(id: Int, expected: Int) {
                    assertEquals(activity.getString(expected), activity.findViewById<TextView>(id).text.toString())
                }
                state(R.id.setup_gesture, if (active) R.string.setup_assigned else R.string.setup_unassigned)
                state(R.id.setup_speech, if (engine) R.string.setup_detected else R.string.setup_missing)
                state(R.id.setup_mic, if (granted) R.string.setup_granted else R.string.setup_denied)
                assertEquals(permission, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
                assertFalse(activity.findViewById<View>(R.id.confirm).isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun setupFitsBothLanguagesAndOnlyOffersVoiceWithAnEngine() {
        instrumentation.runOnMainSync {
            for (locale in listOf(Locale.US, Locale.SIMPLIFIED_CHINESE)) {
                val config = Configuration(app.resources.configuration).apply {
                    setLocale(locale)
                    screenWidthDp = 320
                    screenHeightDp = 600
                    fontScale = 2f
                }
                val context = ContextThemeWrapper(app.createConfigurationContext(config), R.style.Freedive)
                val items = listOf(Item(1, "Tide"), Item(2, "Reef"))
                val typed = HomeScreen(context, items, false) {}
                assertNull(typed.surface.findViewById<View>(R.id.setup_gesture))
                val home = HomeScreen(context, items, true) {}
                fun value(id: Int) = home.surface.findViewById<TextView>(id)
                home.showSetup(false, false, false)
                assertEquals(View.GONE, value(R.id.setup_voice_tip).visibility)
                assertEquals(context.getString(R.string.setup_denied), value(R.id.setup_mic).text)
                home.showSetup(true, true, false)
                assertEquals(context.getString(R.string.setup_voice_permission), value(R.id.setup_voice_tip).text)
                home.showSetup(true, true, false, microphoneNeedsReview = true)
                assertEquals(context.getString(R.string.setup_voice_review), value(R.id.setup_voice_tip).text)
                val density = context.resources.displayMetrics.density
                fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(
                    (dp * density).roundToInt(), View.MeasureSpec.EXACTLY)
                with(home.surface) {
                    measure(exact(320), exact(600))
                    layout(0, 0, measuredWidth, measuredHeight)
                }
                for (view in listOf(value(R.id.setup_gesture), value(R.id.setup_speech),
                    value(R.id.setup_mic), value(R.id.setup_voice_tip), checkNotNull(home.choose))) {
                    assertTrue(view.width > 0 && view.height > 0)
                    for (i in 0 until view.lineCount) assertEquals(0, view.layout.getEllipsisCount(i))
                }
                home.showSetup(true, true, true)
                assertEquals(context.getString(R.string.setup_granted), value(R.id.setup_mic).text)
                assertEquals(context.getString(R.string.setup_voice_try), value(R.id.setup_voice_tip).text)
            }
        }
    }
}
