package dev.freedive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import kotlin.math.roundToInt

internal class CommandPill(context: Context) : LinearLayout(context) {
    private val target = (48 * resources.displayMetrics.density).roundToInt()
    private fun icon(title: Int, identifier: Int, image: Int) = ImageButton(context).apply {
        id = identifier
        contentDescription = context.getString(title)
        setImageResource(image)
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFFFFFFF.toInt())
        }
        background = RippleDrawable(ColorStateList.valueOf(0x44C6B9FF), null, InsetDrawable(mask, target / 12))
        setPadding(0, 0, 0, 0)
        filterTouchesWhenObscured = true
    }

    val input = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
        isSaveEnabled = false
        filterTouchesWhenObscured = true
        pillText()
    }
    val submit = icon(R.string.find, R.id.screen_submit, R.drawable.pill_submit)
    val speak = icon(R.string.speak, R.id.screen_voice, R.drawable.pill_microphone)
    val more = icon(R.string.pill_options, R.id.screen_options, R.drawable.pill_options)
    var options: () -> Unit = {}

    init {
        pillSurface()
        more.visibility = GONE
        addView(more, target, target)
        addView(input, LayoutParams(0, WRAP_CONTENT, 1f))
        addView(speak, target, target)
        addView(submit, target, target)
        more.setOnClickListener { options() }
        val optionsAction = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                    AccessibilityNodeInfo.ACTION_LONG_CLICK, context.getString(R.string.pill_options)))
            }
        }
        for (button in listOf(speak, submit)) {
            button.accessibilityDelegate = optionsAction
            button.setOnLongClickListener {
                options()
                true
            }
        }
        refresh()
    }

    fun refresh(showActions: Boolean = true) {
        val empty = input.text.isNullOrBlank()
        speak.visibility = if (showActions && empty) VISIBLE else GONE
        submit.visibility = if (showActions && !empty) VISIBLE else GONE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val inset = if (more.visibility == VISIBLE) 0 else target / 3
        if (input.paddingStart != inset) {
            input.setPaddingRelative(inset, input.paddingTop, input.paddingEnd, input.paddingBottom)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
