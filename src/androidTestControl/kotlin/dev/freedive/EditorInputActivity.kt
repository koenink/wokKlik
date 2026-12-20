package dev.freedive

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

// Lives in the test APK, separate from the accessibility service.
class EditorInputActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            isFocusableInTouchMode = true
            requestFocus()
        }
        val result = TextView(this).apply { text = "Idle" }
        val query = object : EditText(this) {
            override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
                // A custom field that rejects direct insertion still accepts keyboard input.
                if (action == AccessibilityNodeInfo.ACTION_SET_TEXT) return false
                return super.performAccessibilityAction(action, arguments)
            }
        }.apply {
            id = android.R.id.input
            hint = "Discover a title"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, _ ->
                result.text = if (action == EditorInfo.IME_ACTION_SEARCH) "Searching" else "Unexpected action"
                true
            }
        }
        val message = object : EditText(this) {
            override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo?) {
                super.onInitializeAccessibilityNodeInfo(info)
                info?.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS)
            }
        }.apply {
            id = android.R.id.message
            hint = "Another title"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ ->
                result.text = "Unexpected action"
                true
            }
        }
        root.addView(query, MATCH_PARENT, WRAP_CONTENT)
        root.addView(message, MATCH_PARENT, WRAP_CONTENT)
        root.addView(result, MATCH_PARENT, WRAP_CONTENT)
        root.addView(TextView(this).apply {
            text = "Change keyboard action"
            setOnClickListener {
                query.imeOptions = EditorInfo.IME_ACTION_SEND
                getSystemService(InputMethodManager::class.java)?.restartInput(query)
            }
        }, MATCH_PARENT, WRAP_CONTENT)
        setContentView(root)
    }
}
