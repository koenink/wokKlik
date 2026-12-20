package dev.freedive

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.roundToInt

internal fun appPicker(
    activity: Activity,
    entries: List<LaunchableApp>,
    selected: (LaunchableApp) -> Unit
): AlertDialog {
    fun dp(n: Int) = (n * activity.resources.displayMetrics.density).roundToInt()
    val muted = activity.getColor(R.color.pip_night_muted)
    val query = EditText(activity).apply {
        id = R.id.app_query
        setHint(R.string.app_search)
        setTextColor(Color.WHITE)
        setHintTextColor(muted)
        textSize = 16f
        minHeight = dp(52)
        isSaveEnabled = false
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setSingleLine()
        filters = arrayOf(InputFilter.LengthFilter(128))
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
    }
    fun note(message: Int) = TextView(activity).apply {
        setText(message)
        setTextColor(muted)
        setPadding(dp(4), dp(8), dp(4), dp(12))
    }
    val empty = note(R.string.app_empty).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val help = note(R.string.app_help)
    val list = ListView(activity).apply {
        isSaveEnabled = false
        // ListView measures its header even when the header itself is gone.
        addHeaderView(FrameLayout(activity).apply { addView(help) }, null, false)
        emptyView = empty
    }
    val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), 0)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 30) {
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        addView(query, MATCH_PARENT, WRAP_CONTENT)
        addView(FrameLayout(activity).apply {
            addView(list, MATCH_PARENT, MATCH_PARENT)
            addView(empty, MATCH_PARENT, WRAP_CONTENT)
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(360), 1f))
    }
    val dialog = AlertDialog.Builder(activity).setTitle(R.string.apps).setView(content)
        .setNegativeButton(R.string.close, null).create()

    // Filtering by package must never make a duplicate label selectable.
    val all = entries.distinct().filter { eligibleApp(it.label, it.packageName) }
    val counts = all.groupingBy { it.label.lowercase() }.eachCount()
    var matches = all
    val rows = object : BaseAdapter() {
        override fun getCount() = matches.size
        override fun getItem(position: Int) = matches[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = counts[getItem(position).label.lowercase()] == 1

        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
            val app = getItem(position)
            val unique = isEnabled(position)
            val row = recycled as? TextView ?: TextView(activity).apply {
                id = R.id.app_row
                minHeight = dp(64)
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(4), dp(9), dp(4), dp(9))
                textSize = 17f
            }
            row.tag = app
            row.isEnabled = unique
            row.setTextColor(if (unique) Color.WHITE else muted)
            val detail = if (unique) app.packageName else activity.getString(R.string.app_duplicate, app.packageName)
            row.text = SpannableString("${app.label}\n$detail").apply {
                val start = app.label.length + 1
                setSpan(RelativeSizeSpan(0.82f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(muted), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return row
        }
    }
    list.adapter = rows
    list.setOnItemClickListener { parent, row, position, _ ->
        if (!dialog.isShowing || !row.isEnabled || position !in 0 until parent.count) return@setOnItemClickListener
        val app = parent.getItemAtPosition(position) as? LaunchableApp ?: return@setOnItemClickListener
        if (row.tag !== app || resolveApp(app.label, all) !== app) return@setOnItemClickListener
        dialog.dismiss()
        selected(app)
    }
    query.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            val key = s.toString().trim()
            help.visibility = if (key.isEmpty()) View.VISIBLE else View.GONE
            matches = all.filter { it.label.contains(key, true) || it.packageName.contains(key, true) }
            rows.notifyDataSetChanged()
            list.setSelection(0)
        }
    })
    return dialog
}
