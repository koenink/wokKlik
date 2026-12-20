package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultilingualUiTest {
    @Test fun mixedCaseAcronymsOnlyOpenExplicitSettingsRequests() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val host = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            host.usePreviewMode()
            instrumentation.runOnMainSync {
                val field = host.findViewById<EditText>(R.id.command)
                val preview = host.findViewById<View>(R.id.preview)
                val confirm = host.findViewById<View>(R.id.confirm)
                val status = host.findViewById<TextView>(R.id.status)
                val wifi = host.getString(R.string.handoff_question, Destination.WIFI.displayName(host))
                for (request in listOf("Wi-Fi ayarlarını aç", "WI-FI AYARLARINI AÇ", "WIFI AYARLARINI AÇ",
                    "Wİ-Fİ AYARLARINI AÇ", "Wi-Fi設定を開いてください", "افتح إعدادات الواي فاي")) {
                    field.setText(request)
                    preview.performClick()
                    assertEquals(request, wifi, status.text.toString())
                    assertTrue(confirm.isEnabled)
                    field.setText("WI-FI AYARLARINI AÇMA")
                    preview.performClick()
                    assertFalse(confirm.isEnabled)
                }
            }
        } finally {
            instrumentation.runOnMainSync { host.finish() }
        }
    }
}
