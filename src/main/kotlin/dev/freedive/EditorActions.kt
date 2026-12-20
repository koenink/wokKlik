package dev.freedive

import android.text.Editable
import android.text.Spanned
import android.text.style.CharacterStyle
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.widget.EditText

internal fun Editable.trailingCompositionStart(): Int =
    if (BaseInputConnection.getComposingSpanEnd(this) == length)
        BaseInputConnection.getComposingSpanStart(this) else -1

// Flattening a styled exponent can turn 10⁻² into subtraction.
internal fun Spanned.hasAmbiguousFormatting(): Boolean =
    getSpans(0, length, CharacterStyle::class.java).any {
        val style = it.underlying
        style is SuperscriptSpan || style is SubscriptSpan ||
            style is StrikethroughSpan || style is ReplacementSpan
    }

internal fun EditText.onEditorSubmit(expectedAction: Int, submit: () -> Unit) {
    setOnEditorActionListener { _, action, key ->
        if (key == null) {
            if (action != expectedAction) return@setOnEditorActionListener false
            submit()
        } else {
            // Older phones send IME_NULL for Enter. Commit once on release.
            if (key.keyCode != KeyEvent.KEYCODE_ENTER && key.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return@setOnEditorActionListener false
            }
            if (key.action == KeyEvent.ACTION_UP && !key.isCanceled) submit()
        }
        true
    }
}
