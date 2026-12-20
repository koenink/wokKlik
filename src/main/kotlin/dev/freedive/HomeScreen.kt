package dev.freedive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

internal class HomeScreen(
    private val context: Context,
    items: List<Item>,
    assistant: Boolean,
    submit: (String) -> Unit
) {
    private val config = context.resources.configuration
    private val wide = config.screenWidthDp >= 720
    private val compact = wide || config.screenHeightDp < 870
    private val columnWidth = if (wide) (config.screenWidthDp - 68) / 2 else config.screenWidthDp - 40
    private val stackControls = minOf(500, columnWidth) < 220 * config.fontScale
    private val artworkHeight = dp(if (compact && !wide) 68 else 82)
    private val ink = context.getColor(R.color.pip_night)
    private val panel = context.getColor(R.color.pip_night_surface)
    private val mint = context.getColor(R.color.pip_night_accent)
    private val muted = context.getColor(R.color.pip_night_muted)
    private val strong = Typeface.create(context.resources.getFont(R.font.pip_sans), Typeface.BOLD)
    private val selected = intArrayOf(android.R.attr.state_selected)
    private val normal = intArrayOf()
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()

    private fun tile(tint: Int) = GradientDrawable().apply {
        setColor(tint)
        cornerRadius = dp(15).toFloat()
    }

    private fun label(id: Int, size: Int, tint: Int = Color.WHITE) = TextView(context).apply {
        setText(id)
        textSize = size.toFloat()
        setTextColor(tint)
    }

    private fun heading(id: Int, size: Int = 21) = label(id, size).apply {
        typeface = strong
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun button(id: Int, color: Int = panel, textColor: Int = Color.WHITE) = Button(context).apply {
        setText(id)
        textSize = 15f
        typeface = strong
        isAllCaps = false
        minHeight = dp(50)
        stateListAnimator = null
        elevation = 0f
        setPadding(dp(6), dp(10), dp(6), dp(10))
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled),
            intArrayOf(android.R.attr.state_activated), normal)
        background = tile(color).apply {
            setColor(ColorStateList(states, intArrayOf(Color.rgb(49, 48, 68), mint, color)))
        }
        setTextColor(ColorStateList(states, intArrayOf(Color.rgb(161, 159, 178), ink, textColor)))
        foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), tile(0x33FFFFFF))
            addState(intArrayOf(android.R.attr.state_focused), tile(Color.TRANSPARENT).apply {
                setStroke(dp(2), Color.WHITE)
            })
        }
    }

    private fun LinearLayout.line(view: View, gap: Int = 0) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(gap) })
    }

    private fun tool(title: Int, icon: Int, viewId: Int) = button(title).apply {
        id = viewId
        if (config.screenHeightDp >= 640 && config.fontScale <= 1.2f) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, icon, 0, 0)
            compoundDrawablePadding = dp(5)
        }
    }

    private fun LinearLayout.row(gap: Int, stacked: Boolean = stackControls) = LinearLayout(context).also {
        if (stacked) it.orientation = LinearLayout.VERTICAL
        it.isBaselineAligned = false
        it.gravity = Gravity.CENTER_VERTICAL
        line(it, gap)
    }

    private fun LinearLayout.cell(view: View, weight: Float = 1f) {
        if (orientation == LinearLayout.VERTICAL) {
            line(view, if (childCount > 0) 8 else 0)
            return
        }
        val height = if (view is Button && weight > 0f) MATCH_PARENT else WRAP_CONTENT
        addView(view, LinearLayout.LayoutParams(if (weight == 0f) WRAP_CONTENT else 0, height, weight).apply {
            if (childCount > 0) marginStart = dp(8)
        })
    }

    private fun card(item: Item) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = StateListDrawable().apply {
            addState(selected, tile(mint))
            addState(normal, tile(panel))
        }
        clipToOutline = true
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(if (item.label == "Tide") R.drawable.tide else R.drawable.reef)
        }, MATCH_PARENT, artworkHeight)
        addView(TextView(context).apply {
            id = R.id.practice_label
            text = item.label
            gravity = Gravity.CENTER
            textSize = 18f
            typeface = strong
            setPadding(0, dp(10), 0, dp(10))
            setTextColor(ColorStateList(arrayOf(selected, normal), intArrayOf(ink, Color.WHITE)))
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
    }

    val surface = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isFocusableInTouchMode = true
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(48, 45, 75), ink, ink))
    }
    val root = ScrollView(context)
    val input = EditText(context).apply {
        id = R.id.command
        setHint(R.string.input_hint)
        setTextColor(Color.WHITE)
        setHintTextColor(muted)
        textSize = 18f
        background = tile(panel).apply { setStroke(dp(1), context.getColor(R.color.pip_night_stroke)) }
        setPadding(dp(16), dp(17), dp(16), dp(17))
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    val status = label(R.string.initial_hint, 16).apply {
        id = R.id.status
        minHeight = dp(if (compact) 50 else 58)
        setPadding(0, dp(9), 0, dp(9))
        gravity = Gravity.CENTER_VERTICAL
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val detail = label(R.string.checking_detail, 17, mint).apply {
        id = R.id.detail
        setPadding(0, dp(12), 0, dp(4))
        visibility = View.GONE
    }
    val preview = button(R.string.preview)
        .apply { id = R.id.preview }
    val quick = CheckBox(context).apply {
        id = R.id.quick_run
        setText(R.string.quick_actions)
        textSize = 15f
        minHeight = dp(48)
        setTextColor(muted)
        isSaveEnabled = false
    }
    val control = if (BuildConfig.FLAVOR == "control") button(R.string.control_setup, panel, mint).apply {
        id = R.id.control_setup
    } else null
    val confirm = button(R.string.confirm)
        .apply { id = R.id.confirm }
    private fun stopButton() = button(R.string.stop, Color.rgb(76, 46, 61), context.getColor(R.color.pip_night_rose))
    val stop = stopButton().apply { id = R.id.stop }
    private val pinnedStop = stopButton().apply {
        id = R.id.pinned_stop
        visibility = View.GONE
        setOnClickListener { stop.performClick() }
    }
    val change = button(R.string.change_list, ink, mint).apply { id = R.id.change_list }
    val speak = if (assistant) button(R.string.speak, panel, mint).apply {
        id = R.id.speak
        if (config.screenWidthDp >= 360 && config.fontScale <= 1.2f) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.tool_mic, 0, 0, 0)
            compoundDrawablePadding = dp(5)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
    } else null
    val language = if (assistant) button(R.string.voice_language, panel, mint).apply { id = R.id.language } else null
    private val setup = if (assistant) setupPanel() else null
    val choose = if (assistant) button(R.string.choose_assistant, panel, mint) else null
    val catalog = button(R.string.catalog, panel, mint).apply { id = R.id.catalog }
    val apps = button(R.string.apps, panel, mint).apply { id = R.id.apps }
    val timer = tool(R.string.timer, R.drawable.tool_countdown, R.id.timer)
    val map = tool(R.string.map, R.drawable.tool_location, R.id.map)
    val day = tool(R.string.day, R.drawable.tool_calendar, R.id.day)
    val suggestion = button(R.string.suggestion_help, panel, mint).apply {
        id = R.id.suggestion
        visibility = View.GONE
    }
    val timerStatus = label(R.string.timer, 20, mint).apply {
        id = R.id.timer_status
        typeface = strong
    }
    val timerControl = button(R.string.pause).apply { id = R.id.timer_control }
    val timerRow = LinearLayout(context).apply {
        if (stackControls) orientation = LinearLayout.VERTICAL
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
        cell(timerStatus)
        cell(timerControl, 0f)
        visibility = View.GONE
    }
    private val cards = items.associateWith(::card)
    private var nextExample = R.string.circle_tide
    private val example = button(nextExample, panel, mint).apply {
        id = R.id.circle_tide
        textSize = 14f
        setOnClickListener { submit(context.getString(nextExample)) }
    }
    private val board = FrameLayout(context)
    private val drawing = GuideInk(context).apply {
        id = R.id.practice_ink
        contentDescription = context.getString(R.string.practice_ink)
    }
    private data class PendingMark(val mark: GuideMark, val card: View?)
    private var pendingMark: PendingMark? = null
    val hasInk get() = pendingMark != null || drawing.visibility == View.VISIBLE

    init {
        surface.addView(root, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        surface.addView(pinnedStop, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            val margin = dp(maxOf(20, (config.screenWidthDp - 500) / 2))
            setMargins(margin, dp(5), margin, dp(9))
        })
        if (Build.VERSION.SDK_INT >= 30) {
            surface.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        val body = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            val maxWidth = if (wide) 1020 else 500
            val gutter = dp(maxOf(20, (config.screenWidthDp - maxWidth) / 2))
            setPadding(gutter, dp(if (compact) 10 else 18), gutter, dp(if (compact) 12 else 24))
        }
        root.addView(body)
        fun column(): LinearLayout {
            if (!wide) return body
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                body.addView(this, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    if (body.childCount > 0) marginStart = dp(28)
                })
            }
        }
        val commands = column()
        val demo = column()
        with(commands) {
            with(row(0, stacked = false)) {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.pip_idle)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, dp(if (compact) 60 else 72), dp(48))
                cell(heading(R.string.title, if (config.fontScale > 1.3f) 25 else 30))
                if (columnWidth >= 340 * config.fontScale) {
                    val edition = if (assistant && control == null) R.string.badge_assist else R.string.badge_tools
                    cell(label(edition, 11, mint).apply {
                        letterSpacing = 0.08f
                        background = tile(panel)
                        setPadding(dp(11), dp(6), dp(11), dp(6))
                    }, 0f)
                }
            }
            with(row(if (compact) 10 else 16)) {
                cell(input)
                if (speak != null) cell(speak, 0f)
            }
            line(status)
            with(row(0)) {
                cell(preview)
                cell(confirm)
                cell(stop, 0.8f)
            }
            line(suggestion, 8)
            line(detail)
            line(timerRow, 12)
            with(row(if (compact) 10 else 16)) {
                cell(timer)
                cell(map, 1.2f)
                cell(day, 1.2f)
            }
            with(row(8)) {
                cell(catalog, 1.5f)
                cell(apps)
            }
            if (control != null) line(control, 8)
            if (language != null) line(language, 8)
            line(quick, 6)
        }
        with(demo) {
            val inline = minOf(500, columnWidth) >= 340 * config.fontScale
            with(row(if (compact) 8 else 22)) {
                cell(heading(R.string.practice, 19))
                if (inline) cell(example, 0f)
                cell(change, 0f)
            }
            if (!inline) line(example, 6)
            board.addView(LinearLayout(context).apply {
                if (stackControls) orientation = LinearLayout.VERTICAL
                isBaselineAligned = false
                cards.values.forEach { cell(it) }
            }, MATCH_PARENT, WRAP_CONTENT)
            board.addView(drawing, MATCH_PARENT, MATCH_PARENT)
            line(board, 6)
            with(row(12)) {
                for (id in listOf(R.string.where_tide, R.string.open_it, R.string.open_reef)) {
                    cell(button(id).apply { setOnClickListener { submit(context.getString(id)) } },
                        if (id == R.string.where_tide) 1.35f else 1f)
                }
            }
            line(heading(R.string.android_apps), if (compact) 12 else 22)
            if (!compact) line(label(R.string.shortcut_hint, 15, muted), 6)
            with(row(if (compact) 8 else 12)) {
                for ((title, target) in listOf(R.string.camera to Destination.CAMERA,
                    R.string.wifi to Destination.WIFI, R.string.settings to Destination.SETTINGS)) {
                    cell(button(title).apply { setOnClickListener { submit(target.example(context)) } })
                }
            }
        }
        if (setup != null && choose != null) {
            demo.line(heading(R.string.setup_title), if (compact) 16 else 24)
            demo.line(setup, 10)
            demo.line(label(R.string.assistant_disclosure, 15, muted), 12)
            demo.line(choose, 12)
        }
        root.setOnScrollChangeListener { _, _, _, _, _ -> if (hasInk) clearMovedMark() }
        val moved = View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (drawing.isShown && (l != oldL || t != oldT || r != oldR || b != oldB)) clearMovedMark()
        }
        for (view in listOf(surface, root, board) + cards.values) view.addOnLayoutChangeListener(moved)
        for (card in cards.values) card.findViewById<View>(R.id.practice_label).addOnLayoutChangeListener(moved)
        ready(false)
    }

    private fun setupPanel() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = tile(panel)
        setPadding(dp(14), dp(12), dp(14), dp(14))
        val stacked = minOf(500, columnWidth) - 28 < 272 * config.fontScale
        fun indicator(title: Int, valueId: Int) {
            with(row(if (childCount == 0) 0 else 8, stacked)) {
                // Shared layout tests also construct this panel on Android 8.
                @Suppress("ObsoleteSdkInt")
                if (Build.VERSION.SDK_INT >= 28) isScreenReaderFocusable = true
                cell(label(title, 15, muted))
                cell(label(R.string.setup_unknown, 15).apply {
                    id = valueId
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }, 0f)
            }
        }
        indicator(R.string.setup_gesture, R.id.setup_gesture)
        indicator(R.string.setup_speech, R.id.setup_speech)
        indicator(R.string.setup_mic, R.id.setup_mic)
        line(label(R.string.setup_type, 15), 14)
        line(label(R.string.setup_voice_try, 15).apply {
            id = R.id.setup_voice_tip
            visibility = View.GONE
        }, 5)
    }

    fun showSetup(assigned: Boolean?, speech: Boolean, microphone: Boolean, microphoneNeedsReview: Boolean = false) {
        val card = setup ?: return
        fun status(id: Int, enabled: Boolean?, yes: Int, no: Int) {
            val value = card.findViewById<TextView>(id)
            value.setText(when (enabled) {
                true -> yes
                false -> no
                null -> R.string.setup_unknown
            })
            value.setTextColor(if (enabled == true) mint else Color.WHITE)
        }
        status(R.id.setup_gesture, assigned, R.string.setup_assigned, R.string.setup_unassigned)
        status(R.id.setup_speech, speech, R.string.setup_detected, R.string.setup_missing)
        status(R.id.setup_mic, microphone, R.string.setup_granted, R.string.setup_denied)
        card.findViewById<TextView>(R.id.setup_voice_tip).apply {
            visibility = if (speech) View.VISIBLE else View.GONE
            setText(when {
                microphone -> R.string.setup_voice_try
                microphoneNeedsReview -> R.string.setup_voice_review
                else -> R.string.setup_voice_permission
            })
        }
    }

    fun clearInk() {
        pendingMark = null
        drawing.clear()
        if (nextExample != R.string.circle_tide) {
            nextExample = R.string.circle_tide
            example.setText(nextExample)
        }
    }

    private fun clearMovedMark() {
        clearInk()
        status.setText(R.string.practice_cleared)
    }

    fun drawPractice(mark: GuideMark, screen: Screen) {
        val card = mark.label?.let { name ->
            val item = screen.unique(name) ?: return status.setText(
                if (screen.visible.count { it.label.equals(name, true) } > 1) R.string.ambiguous
                else R.string.no_match)
            cards[item] ?: return status.setText(R.string.no_match)
        }
        nextExample = when (mark.shape) {
            InkShape.CIRCLE -> R.string.point_reef
            InkShape.POINT -> R.string.underline_tide
            InkShape.UNDERLINE -> R.string.draw_wave
            InkShape.WAVE -> R.string.draw_star
            InkShape.STAR -> R.string.draw_heart
            InkShape.HEART -> R.string.circle_tide
        }
        example.setText(nextExample)
        status.text = context.getString(R.string.practice_hint, context.getString(nextExample))
        pendingMark = PendingMark(mark, card)
        root.invalidate()
    }

    private fun keyboardVisible(): Boolean {
        val insets = surface.rootWindowInsets ?: return false
        if (Build.VERSION.SDK_INT >= 30) return insets.isVisible(WindowInsets.Type.ime())
        @Suppress("DEPRECATION")
        return insets.systemWindowInsetBottom > insets.stableInsetBottom
    }

    // Measure only after the keyboard has closed and Stop has settled.
    private fun placeMark(pending: PendingMark) {
        pendingMark = null
        val anchor = pending.card ?: cards.values.first()
        val safe = Rect(0, 0, anchor.width, anchor.height)
        val visible = Rect()
        if (!anchor.isShown || safe.isEmpty || anchor.height > root.height) {
            return status.setText(R.string.practice_clipped)
        }
        if (!anchor.getLocalVisibleRect(visible) || visible != safe) {
            if (!anchor.requestRectangleOnScreen(safe, true)) return status.setText(R.string.practice_clipped)
            pendingMark = pending
            root.postInvalidateOnAnimation()
            return
        }
        val target = pending.card?.let { card ->
            board.offsetDescendantRectToMyCoords(card, safe)
            val label = card.findViewById<TextView>(R.id.practice_label)
            if (!label.isShown || label.text != pending.mark.label) return status.setText(R.string.no_match)
            Rect(0, label.paddingTop, label.width, label.height - label.paddingBottom).also {
                board.offsetDescendantRectToMyCoords(label, it)
            }
        }
        if (target == null) safe.set(0, 0, board.width, artworkHeight + dp(12))
        if (!drawing.drawMark(pending.mark.shape, target, safe)) status.setText(R.string.practice_clipped)
    }

    fun keepStopVisible(needed: () -> Boolean) {
        val row = stop.parent as View
        val visible = Rect()
        surface.viewTreeObserver.addOnPreDrawListener {
            val pinned = needed() && (!row.getLocalVisibleRect(visible) || visible.height() < row.height)
            if (pinned == (pinnedStop.visibility == View.VISIBLE)) {
                val mark = pendingMark
                if (mark != null && !keyboardVisible()) placeMark(mark)
                return@addOnPreDrawListener true
            }
            pinnedStop.visibility = if (pinned) View.VISIBLE else View.GONE
            stop.visibility = if (pinned) View.INVISIBLE else View.VISIBLE
            false
        }
    }

    fun showAnswer(answer: String) {
        status.text = answerText(answer, mint)
    }

    fun ready(value: Boolean) {
        confirm.isEnabled = value
        confirm.isActivated = value
        preview.isActivated = !value
    }

    val hasPoint get() = detail.visibility != View.VISIBLE && cards.values.any { it.isSelected }

    fun renderList(screen: Screen, point: Item?) {
        detail.visibility = View.GONE
        for ((item, view) in cards) {
            view.visibility = if (item in screen.visible) View.VISIBLE else View.GONE
            val selected = item == point
            if (view.isSelected != selected) view.isSelected = selected
        }
    }
}
