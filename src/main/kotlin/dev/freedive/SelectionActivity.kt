package dev.freedive

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.Spanned
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

private const val rejectedFlags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY or
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

internal fun selectionAnswer(request: Intent, locale: Locale = Locale.getDefault()): String? {
    if (request.action != Intent.ACTION_PROCESS_TEXT || request.type != "text/plain" ||
        request.data != null || request.clipData != null || request.selector != null ||
        request.flags and rejectedFlags != 0) return null

    val text = try {
        val value = request.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: return null
        if (value.length !in 1..120) return null
        if (value is Spanned && value.hasAmbiguousFormatting()) return null
        value.toString().trim(' ')
    } catch (_: RuntimeException) {
        return null
    }
    return convertSelectedUnits(text) ?: calculate(text)
        ?: worldClockAnswer(text, Instant.now(), locale, meetingsOnly = true)
}

class SelectionActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        val answer = if (state == null) selectionAnswer(intent, resources.configuration.locales[0]) else null
        setIntent(Intent())
        if (state != null) return finish()
        showAnswer(answer)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finish()
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()

    private fun showAnswer(answer: String?) {
        val mint = getColor(R.color.pip_night_accent)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(16), dp(22), dp(20))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 30) {
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            setText(R.string.selection_action)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.pip_badge, 0, 0, 0)
            compoundDrawablePadding = dp(6)
            gravity = Gravity.CENTER_VERTICAL
            textSize = 17f
            setTextColor(mint)
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        content.addView(TextView(this).apply {
            id = R.id.selection_answer
            isSaveEnabled = false
            setTextColor(Color.WHITE)
            if (answer != null && '\n' in answer) {
                text = answerText(answer, mint)
                textSize = 16f
                setLineSpacing(0f, 1.1f)
            } else {
                text = answer ?: getString(R.string.selection_unsupported)
                textSize = if (answer == null) 21f else 26f
                setTypeface(null, Typeface.BOLD)
            }
            setPadding(0, dp(12), 0, dp(10))
        })
        content.addView(TextView(this).apply {
            setText(if (answer == null) R.string.selection_examples else R.string.selection_note)
            textSize = 16f
            setTextColor(getColor(R.color.pip_night_muted))
            setPadding(0, 0, 0, dp(22))
        })
        body.addView(ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        body.addView(Button(this).apply {
            id = R.id.selection_close
            setText(R.string.close)
            isAllCaps = false
            minHeight = dp(50)
            background = RippleDrawable(ColorStateList.valueOf(0x33061620), GradientDrawable().apply {
                setColor(mint)
                cornerRadius = dp(15).toFloat()
            }, null)
            setTextColor(getColor(R.color.pip_night))
            setOnClickListener { finish() }
        }, MATCH_PARENT, WRAP_CONTENT)
        setContentView(body)
        window.setBackgroundDrawable(GradientDrawable().apply {
            setColor(getColor(R.color.pip_night))
            setStroke(dp(1), getColor(R.color.pip_night_stroke))
            cornerRadius = dp(22).toFloat()
        })
        window.decorView.clipToOutline = true
        window.setLayout(dp((resources.configuration.screenWidthDp - 32).coerceIn(1, 460)), WRAP_CONTENT)
    }
}
