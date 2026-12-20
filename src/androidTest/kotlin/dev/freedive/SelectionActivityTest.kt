@file:Suppress("DEPRECATION")

package dev.freedive

import android.app.Activity
import android.app.Fragment
import android.content.ClipData
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.CharacterStyle
import android.text.style.ImageSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.URLSpan
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.intent.IntentCallback
import androidx.test.runner.intent.IntentMonitorRegistry
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionActivityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun selection(value: CharSequence) = Intent(Intent.ACTION_PROCESS_TEXT)
        .setPackage(context.packageName)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_PROCESS_TEXT, value)

    @Test fun registersOnlyForPlainTextAndLeavesNoHistory() {
        val request = selection("12 + 8")
        val manager = context.packageManager
        val info = requireNotNull(request.resolveActivityInfo(manager, PackageManager.MATCH_DEFAULT_ONLY))
        assertEquals(SelectionActivity::class.java.name, info.name)
        assertTrue(info.exported)
        assertTrue(info.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertNull(request.setType("text/html").resolveActivityInfo(manager, PackageManager.MATCH_DEFAULT_ONLY))
    }

    @Test fun rejectsOtherPayloadsAndOnlyFormatsRecognizedSelections() {
        assertEquals("72 °F ≈ 22.2222 °C", selectionAnswer(selection("72 F")))
        assertEquals("0 °C = 32 °F", selectionAnswer(selection("0摄氏度")))
        assertNull(selectionAnswer(selection("5 miles to km").setAction(Intent.ACTION_SEND)))
        assertNull(selectionAnswer(selection("").apply {
            removeExtra(Intent.EXTRA_PROCESS_TEXT)
            putExtra(Intent.EXTRA_TEXT, "12 + 8")
        }))
        assertNull(selectionAnswer(selection("12 + 8").setType("text/html")))
        assertNull(selectionAnswer(selection("12 + 8").setDataAndType(Uri.parse("geo:0,0"), "text/plain")))
        assertNull(selectionAnswer(selection("12 + 8").apply { clipData = ClipData.newPlainText("", "Open Tide") }))
        assertNull(selectionAnswer(selection("12 + 8").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        for (text in listOf("", "Open camera", "5 miles to km then open settings", "1".repeat(121))) {
            assertNull(selectionAnswer(selection(text)))
        }
    }

    // Receive the real result without adding a test activity to the app manifest.
    class Caller : Fragment() {
        val result = CompletableFuture<Pair<Int, Intent?>>()
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
            result.complete(resultCode to data)
        }
    }

    private fun checkDialog(request: Intent, expected: String?, inspect: (TextView, TextView) -> Unit = { _, _ -> }) {
        val host = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val monitor = instrumentation.addMonitor(SelectionActivity::class.java.name, null, false)
        val intents = IntentMonitorRegistry.getInstance()
        var redirected = false
        val observer = IntentCallback { if (it.action != Intent.ACTION_PROCESS_TEXT) redirected = true }
        intents.addIntentCallback(observer)
        try {
            val caller = Caller()
            instrumentation.runOnMainSync {
                host.fragmentManager.beginTransaction().add(caller, "selection").commitNow()
                caller.startActivityForResult(request, 1)
            }
            val dialog = requireNotNull(monitor.waitForActivityWithTimeout(5000))
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertTrue(dialog.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                assertNull(dialog.intent.extras)
                val answer = dialog.findViewById<TextView>(R.id.selection_answer)
                assertTrue(answer.isShown)
                assertEquals(expected ?: dialog.getString(R.string.selection_unsupported), answer.text.toString())
                assertFalse(answer.isTextSelectable)
                assertFalse(answer.isSaveEnabled)
                assertTrue(answer.urls.isEmpty())
                assertNull(dialog.findViewById<View>(R.id.confirm))
                val close = dialog.findViewById<TextView>(R.id.selection_close)
                inspect(answer, close)
                assertTrue(close.performClick())
            }
            val (code, data) = caller.result.get(5, TimeUnit.SECONDS)
            assertEquals(Activity.RESULT_CANCELED, code)
            assertNull(data)
            assertFalse(redirected)
        } finally {
            intents.removeIntentCallback(observer)
            instrumentation.removeMonitor(monitor)
            instrumentation.runOnMainSync { host.finishAndRemoveTask() }
        }
    }

    @Test fun editableSelectionIsNeverReplacedOrLinked() {
        val styled = SpannableString("5 miles to km").apply {
            setSpan(URLSpan("https://example.invalid"), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        checkDialog(selection(styled).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false), "5 mi = 8.04672 km")
    }

    @Test fun readOnlySelectionShowsAnEquation() {
        checkDialog(selection("18 × 4").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true), "18 × 4 = 72")
    }

    @Test fun selectedMeetingShowsBothDatesAndKeepsCloseVisibleAtLargeText() {
        val request = selection("2025-01-01 北京时间 09:00 是温哥华几点？")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        val expected = if (context.resources.configuration.locales[0].language == "zh")
            "北京 · 09:00 UTC+08:00\n2025年1月1日 星期三\n→ 温哥华 · 17:00 UTC-08:00\n2024年12月31日 星期二"
        else "Beijing · 09:00 UTC+08:00\nWednesday, January 1, 2025\n" +
            "→ Vancouver · 17:00 UTC-08:00\nTuesday, December 31, 2024"
        checkDialog(request, expected) { answer, close ->
            val body = close.parent as View
            val density = body.resources.displayMetrics.density
            fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
            answer.setTextSize(TypedValue.COMPLEX_UNIT_PX, answer.textSize * 2)
            close.setTextSize(TypedValue.COMPLEX_UNIT_PX, close.textSize * 2)
            body.measure(exact(288), exact(440))
            body.layout(0, 0, body.measuredWidth, body.measuredHeight)
            assertTrue(close.bottom <= body.height && close.top > 0)
            assertTrue(answer.lineCount >= 4)
            assertEquals(expected.length, answer.layout.getLineEnd(answer.lineCount - 1))
            for (line in 0 until answer.lineCount) assertEquals(0, answer.layout.getEllipsisCount(line))
        }
    }

    @Test fun repeatedMeetingHourAsksForAnOffsetWithoutChoosingOne() {
        val expected = if (context.resources.configuration.locales[0].language == "zh")
            "纽约的这个时间出现两次。\n请在时间后加上 UTC-04:00 或 UTC-05:00。"
        else "This time occurs twice in New York.\nAdd UTC-04:00 or UTC-05:00 after the time."
        checkDialog(selection("2024-11-03 01:30 New York to London")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true), expected)
    }

    @Test fun meetingsAcceptOnlyPlainConversionsWithoutGrantsOrCommands() {
        val meeting = "9 am in Vancouver to Tokyo"
        assertTrue(selectionAnswer(selection(meeting), Locale.ENGLISH).orEmpty().contains("→ Tokyo · "))
        val chinese = selectionAnswer(selection("北京时间 09:00 是温哥华几点？"), Locale.CHINA)
        assertTrue(chinese.orEmpty().contains("→ 温哥华 · "))
        for (flag in listOf(Intent.FLAG_GRANT_READ_URI_PERMISSION, Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION, Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)) {
            assertNull(selectionAnswer(selection(meeting).addFlags(flag)))
        }
        for (text in listOf("Time in Tokyo", "Battery level", "Launch app Notebooks",
            "09:00 CST to Tokyo", "$meeting then open camera", "北京时间09:00是伦敦和纽约几点")) {
            assertNull(text, selectionAnswer(selection(text)))
        }
        val crossedOut = SpannableString(meeting).apply {
            setSpan(StrikethroughSpan(), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        checkDialog(selection(crossedOut), null)
    }

    @Test fun superscriptExponentDoesNotBecomeSubtraction() {
        val exponent = SpannableString("10−2").apply {
            setSpan(SuperscriptSpan(), 2, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        checkDialog(selection(exponent).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true), null)
    }

    @Test fun pastingAnExponentIntoTheCommandFieldCannotChangeItsMeaning() {
        val host = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            host.awaitCommandFocus()
            instrumentation.runOnMainSync {
                val field = host.findViewById<EditText>(R.id.command)
                field.setText(SpannableString("10−2").apply {
                    setSpan(SuperscriptSpan(), 2, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                })
                assertTrue(field.text.getSpans(0, 4, SuperscriptSpan::class.java).isNotEmpty())
                host.findViewById<View>(R.id.preview).performClick()
                assertEquals(host.getString(R.string.no_match),
                    host.findViewById<TextView>(R.id.status).text.toString())
                assertFalse(host.findViewById<View>(R.id.confirm).isEnabled)
                field.setText(SpannableString("12 + 8").apply {
                    setSpan(StyleSpan(Typeface.BOLD), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                })
                host.findViewById<View>(R.id.preview).performClick()
                assertEquals("12 + 8 = 20", host.findViewById<TextView>(R.id.status).text.toString())
            }
        } finally {
            instrumentation.runOnMainSync { host.finishAndRemoveTask() }
        }
    }

    @Test fun superscriptDigitDoesNotChangeTheSelectedQuantity() {
        val quantity = SpannableString("102米转厘米").apply {
            setSpan(SuperscriptSpan(), 2, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        checkDialog(selection(quantity).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false), null)
    }

    @Test fun acceptsEmphasisAndDeclinesStylesThatChangeTheMeaning() {
        fun styled(span: CharacterStyle) = selection(SpannableString("12 + 8").apply {
            setSpan(span, 1, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        })
        assertEquals("12 + 8 = 20", selectionAnswer(styled(StyleSpan(Typeface.BOLD))))
        assertNull(selectionAnswer(styled(CharacterStyle.wrap(SuperscriptSpan()))))
        assertNull(selectionAnswer(styled(SubscriptSpan())))
        assertNull(selectionAnswer(styled(StrikethroughSpan())))
        assertNull(selectionAnswer(styled(ImageSpan(context, R.drawable.pip_idle))))
    }

    @Test fun selectedSlashDivisionShowsTheEquation() {
        checkDialog(selection("请计算1000 / 50 / 2"), "1000 ÷ 50 ÷ 2 = 10")
    }

    @Test fun selectingOnlyTheDistanceShowsBothUnits() {
        checkDialog(selection("5 miles"), "5 mi = 8.04672 km")
    }

    @Test fun selectedFullWidthQuantityShowsBothUnits() {
        checkDialog(selection("３公里"), "3 km ≈ 1.86411 mi")
    }

    @Test fun selectedCompactDateIsNotAQuotient() {
        checkDialog(selection("20/12/1"), null)
    }

    @Test fun copiedUnitCanUseANarrowSpace() {
        checkDialog(selection("72\u202f°F"), "72 °F ≈ 22.2222 °C")
    }

    @Test fun copiedExpressionCanUseNonbreakingSpaces() {
        checkDialog(selection("18\u00a0×\u00a04"), "18 × 4 = 72")
    }

    @Test fun commandAndForgedApprovalOnlyShowHelp() {
        val request = selection("Open camera")
            .putExtra(Intent.EXTRA_INTENT, Intent(context, MainActivity::class.java))
            .putExtra("confirm", true)
        checkDialog(request, null)
    }
}
