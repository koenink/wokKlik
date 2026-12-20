package dev.freedive

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Insets
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

internal class GuidePanel(private val context: Context) {
    enum class Mode { ASK, ANSWER, SUGGESTION, MARK, LABELS }

    private val iris = context.getColor(R.color.pip_night_accent)
    private val ink = context.getColor(R.color.pip_night)
    private val slate = context.getColor(R.color.pip_night_surface)
    private val font = context.resources.getFont(R.font.pip_sans)
    val compact = context.resources.configuration.run { screenWidthDp < 300 * fontScale }
    private var placement = Gravity.BOTTOM
    private var preferred = Gravity.BOTTOM
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private fun tile(tint: Int, radius: Int = 14) = GradientDrawable().apply {
        setColor(tint)
        cornerRadius = dp(radius).toFloat()
    }

    private fun button(textId: Int, color: Int = slate, textColor: Int = Color.WHITE) =
        Button(context).apply {
            setText(textId)
            typeface = Typeface.create(font, 580, false)
            textSize = 15f
            isAllCaps = false
            minHeight = dp(48)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            stateListAnimator = null
            background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), tile(color), null)
            setTextColor(textColor)
        }

    private var edges = Insets.NONE
    private var keyboard = 0
    val layer = FrameLayout(context).apply {
        isSaveFromParentEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
    val voicePill = VoicePill(context)
    private val annotation = ScreenArtwork(context)
    private var pendingInk: (() -> Unit)? = null
    private val box = View(context).apply {
        val border = tile(Color.TRANSPARENT, 10).apply { setStroke(dp(5), ink) }
        val ring = tile(Color.TRANSPARENT, 8).apply { setStroke(dp(2), iris) }
        background = LayerDrawable(arrayOf(border, ring)).apply {
            setLayerInset(1, dp(1), dp(1), dp(1), dp(1))
        }
        contentDescription = context.getString(R.string.guide_highlight)
        visibility = View.GONE
    }
    private val card = tile(ink, 20).apply { setStroke(dp(1), context.getColor(R.color.pip_night_stroke)) }
    private val bar = LinearLayout(context).apply {
        setPadding(dp(12), dp(2), dp(12), dp(10))
        background = card
        elevation = dp(8).toFloat()
        orientation = LinearLayout.VERTICAL
        isClickable = true
    }
    val status = TextView(context).apply {
        typeface = Typeface.create(font, 510, false)
        setTextColor(Color.WHITE)
        textSize = 15f
        setPadding(dp(4), dp(8), dp(4), dp(8))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    @SuppressLint("AppCompatCustomView")
    private val grip = object : ImageButton(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var dragged = false

        init {
            id = R.id.guide_move
            setImageResource(R.drawable.guide_move)
            background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                InsetDrawable(tile(slate, 12), dp(4), dp(6), dp(4), dp(6)), null)
            setPadding(0, 0, 0, 0)
            setOnClickListener { moveTo(if (placement == Gravity.BOTTOM) Gravity.TOP else Gravity.BOTTOM) }
        }

        override fun performClick() = isEnabled && super.performClick()

        // Hold the gesture here so the scrollable prompt never takes over a drag.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (!isEnabled) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    downX = event.rawX
                    downY = event.rawY
                    dragged = false
                    isPressed = true
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - downX)
                    val dy = event.rawY - downY
                    if (dx > slop || abs(dy) > slop) dragged = true
                    if (event.actionMasked == MotionEvent.ACTION_UP && isPressed) {
                        isPressed = false
                        if (!dragged) performClick()
                        else if (abs(dy) > maxOf(dx, slop * 2f)) {
                            moveTo(if (dy < 0) Gravity.TOP else Gravity.BOTTOM)
                        }
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> isPressed = false
            }
            return true
        }
    }
    val entry = CommandPill(context)
    val input = entry.input
    val labels = button(R.string.guide_labels, slate, iris)
    val speak = button(R.string.speak)
    val primary = button(R.string.find, iris, ink)
    val stop = button(R.string.stop, Color.rgb(66, 38, 48), context.getColor(R.color.pip_night_rose))
    private val cursor = PipCursor(context).apply { visibility = View.GONE }
    private var previousTip: PointF? = null
    val edit = PipButton(context).apply {
        contentDescription = context.getString(R.string.edit)
    }
    private val markControls = LinearLayout(context).apply {
        addView(edit, dp(48), dp(48))
        addView(ImageButton(context).apply {
            contentDescription = context.getString(R.string.stop)
            background = InsetDrawable(tile(ink, 16), dp(10))
            setImageResource(R.drawable.guide_stop)
            setPadding(0, 0, 0, 0)
            setOnClickListener { stop.performClick() }
        }, dp(48), dp(48))
    }
    private val chips = LinearLayout(context)
    private val strip = HorizontalScrollView(context).apply { addView(chips) }
    private val pages = LinearLayout(context)
    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(status, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(grip, dp(48), dp(48))
    }
    private val reply = tile(ink, 18).apply { setStroke(1, 0x42FFFFFF) }
    private val controls = LinearLayout(context)
    private val query = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(entry, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(labels, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            marginStart = dp(6)
        })
    }

    var mode = Mode.ASK
        private set
    var entryOnly = false
        set(value) {
            if (field == value) return
            field = value
            bar.background = if (value) null else card
            bar.elevation = if (value) 0f else dp(8).toFloat()
            if (value) bar.setPadding(0, 0, 0, 0) else bar.setPadding(dp(12), dp(2), dp(12), dp(10))
            header.background = if (value) reply else null
            val inset = if (value) dp(10) else 0
            header.setPadding(inset, 0, inset, 0)
            header.visible(!value)
            controls.visible(!value)
            entry.refresh(value)
            position(placement)
        }

    init {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(query)
            addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        }
        // Keep the exit row pinned above the keyboard on short screens.
        bar.addView(ScrollView(context).apply { addView(body) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        controls.apply {
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(54)
            addView(pages, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        }
        for (control in listOf(speak, primary, stop)) {
            val weight = when (control) {
                primary -> 1.3f
                speak -> 1.15f
                else -> 1f
            }
            if (compact) control.setPadding(dp(3), dp(6), dp(3), dp(6))
            control.maxLines = 1
            if (control.textSize.roundToInt() > dp(14)) {
                control.setAutoSizeTextTypeUniformWithConfiguration(
                    dp(14), control.textSize.roundToInt(), dp(1), TypedValue.COMPLEX_UNIT_PX)
            }
            controls.addView(control, LinearLayout.LayoutParams(0, MATCH_PARENT, weight).apply {
                setMargins(dp(2), dp(6), dp(2), 0)
            })
        }
        bar.addView(controls)
        layer.addView(annotation, MATCH_PARENT, MATCH_PARENT)
        layer.addView(box)
        layer.addView(cursor, MATCH_PARENT, MATCH_PARENT)
        layer.addView(bar)
        layer.addView(voicePill)
        voicePill.resized = {
            bar.visible(false)
            position(placement)
        }
        layer.addView(markControls, WRAP_CONTENT, WRAP_CONTENT)
        edit.move = { dx, dy ->
            val safe = visibleArea()
            markControls.x = (markControls.x + dx).coerceIn(safe.left.toFloat(),
                maxOf(safe.left, safe.right - markControls.width).toFloat())
            markControls.y = (markControls.y + dy).coerceIn(safe.top.toFloat(),
                maxOf(safe.top, safe.bottom - markControls.height).toFloat())
            annotation.avoid(markControlsBounds())
        }
        // Wait for the keyboard to close and the bar to take its final position.
        val drawGuide = ViewTreeObserver.OnPreDrawListener {
            if (mode == Mode.ASK && box.visibility == View.VISIBLE && moveOffLabel()) {
                return@OnPreDrawListener false
            }
            val draw = pendingInk
            if (draw != null && layer.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) != true) {
                pendingInk = null
                draw()
            }
            true
        }
        layer.viewTreeObserver.addOnPreDrawListener(drawGuide)
        layer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                // Only the first window inherits the panel's original listener.
                view.viewTreeObserver.removeOnPreDrawListener(drawGuide)
                view.viewTreeObserver.addOnPreDrawListener(drawGuide)
                position(preferred)
            }
            override fun onViewDetachedFromWindow(view: View) {
                view.viewTreeObserver.removeOnPreDrawListener(drawGuide)
                pendingInk = null
                preferred = Gravity.BOTTOM
                previousTip = null
                grip.isPressed = false
                edges = Insets.NONE
                keyboard = 0
            }
        })
        layer.setOnApplyWindowInsetsListener { _, insets ->
            edges = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
            position(placement)
            insets
        }
        show(Mode.ASK, false)
        position(Gravity.BOTTOM)
    }

    fun show(next: Mode, hasLabels: Boolean) {
        mode = next
        if (next != Mode.ASK && next != Mode.ANSWER) entryOnly = false
        entry.refresh(entryOnly)
        if (entryOnly) header.visible(next == Mode.ANSWER)
        val marked = next == Mode.MARK
        val browsing = next == Mode.LABELS
        if (next == Mode.ASK || browsing || marked) clearHighlight() else updateGrip()
        bar.visible(!marked && voicePill.visibility != View.VISIBLE)
        markControls.visible(marked)
        status.visible(!marked)
        if (!browsing) clearChoices()
        labels.visible(!entryOnly && hasLabels && !marked)
        labels.setText(if (browsing) R.string.guide_back else R.string.guide_labels)
        query.visible(!marked)
        speak.visible(!browsing && !marked)
        primary.visible(!marked)
        primary.setText(if (next == Mode.SUGGESTION) R.string.preview else R.string.find)
        stop.visible(!marked)
    }

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun updateGrip() {
        val movable = mode != Mode.MARK && box.visibility != View.VISIBLE
        if (!movable) grip.isPressed = false
        grip.isEnabled = movable
        grip.visible(movable && !entryOnly)
    }

    private fun moveTo(gravity: Int) {
        if (!grip.isEnabled || placement == gravity) return
        preferred = gravity
        position(gravity)
    }

    // A draft can meet the chosen edge when the keyboard opens.
    private fun moveOffLabel(): Boolean {
        val bar = if (voicePill.visibility == View.VISIBLE) voicePill else this.bar
        if (box.bottom <= bar.top || box.top >= bar.bottom || box.right <= bar.left || box.left >= bar.right)
            return false
        val margins = bar.layoutParams as FrameLayout.LayoutParams
        val top = if (placement == Gravity.TOP) layer.height - margins.bottomMargin - bar.height
            else margins.topMargin
        if (top < box.bottom && top + bar.height > box.top) return false
        position(if (placement == Gravity.TOP) Gravity.BOTTOM else Gravity.TOP)
        return true
    }

    private fun clearChoices() {
        pages.removeAllViews()
        pages.visible(false)
        chips.removeAllViews()
        strip.scrollTo(0, 0)
        strip.visible(false)
    }

    fun displayChoices(page: GuidePage, navigate: (Int) -> Unit, select: (String) -> Unit) {
        if (mode != Mode.LABELS) return
        clearChoices()
        val paged = page.previous != null || page.next != null
        val hint = when {
            page.choices.isEmpty() -> R.string.guide_choices_empty
            page.choices.all { it.count > 1 } -> R.string.guide_ambiguous
            paged -> R.string.guide_page_hint
            else -> R.string.guide_choices
        }
        if (paged) {
            status.text = if (page.choices.size == 1) {
                context.getString(R.string.guide_last_label, page.total, context.getString(hint))
            } else context.getString(R.string.guide_page_range,
                page.offset + 1, page.end, page.total, context.getString(hint))
            pages.visible(true)
            fun arrow(description: Int, offset: Int?, backwards: Boolean) {
                val control = ImageButton(context).apply {
                    contentDescription = context.getString(description)
                    setImageResource(R.drawable.guide_page)
                    if (backwards) rotation = 180f
                    background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), tile(slate), null)
                    setPadding(0, 0, 0, 0)
                    isEnabled = offset != null
                    if (!isEnabled) alpha = 0.45f
                    setOnClickListener {
                        if (offset != null && isAttachedToWindow && mode == Mode.LABELS) navigate(offset)
                    }
                }
                pages.addView(control, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(4) })
            }
            arrow(R.string.guide_previous, page.previous, true)
            arrow(R.string.guide_next, page.next, false)
        } else status.setText(hint)
        strip.visible(page.choices.isNotEmpty())
        for (choice in page.choices) {
            val chip = button(R.string.find, slate, iris).apply {
                maxWidth = dp(220)
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
                isEnabled = choice.count == 1
                text = if (isEnabled) choice.label else context.getString(R.string.guide_count, choice.label, choice.count)
                if (!isEnabled) setTextColor(Color.LTGRAY)
                setOnClickListener { if (isAttachedToWindow && isEnabled && mode == Mode.LABELS) select(choice.label) }
            }
            chips.addView(chip, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginEnd = dp(6)
            })
        }
    }

    private fun position(gravity: Int) {
        placement = gravity
        grip.rotation = if (gravity == Gravity.BOTTOM) 0f else 180f
        grip.contentDescription = context.getString(
            if (gravity == Gravity.BOTTOM) R.string.guide_move_top else R.string.guide_move_bottom)
        // The session can receive insets before the first layout.
        val width = layer.width.takeIf { it > 0 } ?: dp(context.resources.configuration.screenWidthDp)
        val available = (width - edges.left - edges.right).coerceAtLeast(0)
        if (voicePill.visibility == View.VISIBLE) {
            val voiceWidth = minOf(voicePill.preferredWidth, available)
            voicePill.layoutParams = FrameLayout.LayoutParams(voiceWidth, WRAP_CONTENT, gravity or Gravity.CENTER_HORIZONTAL)
                .apply { setMargins(edges.left, edges.top + dp(10), edges.right, maxOf(edges.bottom, keyboard) + dp(10)) }
        }
        val maximum = if (entryOnly) dp(240) else dp(540)
        val gutter = maxOf(dp(10), (available - maximum) / 2)
        bar.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, gravity).apply {
            setMargins(gutter + edges.left, dp(6) + edges.top,
                gutter + edges.right, dp(6) + maxOf(edges.bottom, keyboard))
        }
    }

    fun showReply() {
        if (entryOnly) header.visible(true)
    }

    fun showAnswer(answer: String) {
        position(preferred)
        status.text = answerText(answer, iris)
    }

    fun clearHighlight() {
        pendingInk = null
        cursor.clear()
        annotation.clear()
        box.visibility = View.GONE
        updateGrip()
        if (placement != preferred) position(preferred)
    }

    private fun localBounds(screenBounds: Rect): Rect {
        val origin = IntArray(2)
        layer.getLocationOnScreen(origin)
        return Rect(screenBounds).apply { offset(-origin[0], -origin[1]) }
    }

    private fun visibleArea(draft: Boolean = false): Rect {
        val bottom = if (draft) maxOf(edges.bottom, keyboard) else edges.bottom
        return Rect(edges.left, edges.top, layer.width - edges.right, layer.height - bottom)
    }

    private fun markControlsBounds() = Rect(0, 0, markControls.width, markControls.height).apply {
        offset(markControls.x.roundToInt(), markControls.y.roundToInt())
    }

    fun annotate(request: GuideAnnotation, screenBounds: Rect?, occupied: List<Rect>) {
        show(Mode.MARK, true)
        position(if (screenBounds != null && localBounds(screenBounds).bottom > layer.height - dp(138))
            Gravity.TOP else Gravity.BOTTOM)
        pendingInk = {
            val safe = visibleArea()
            val target = screenBounds?.let(::localBounds)
            markControls.x = (safe.right - markControls.width - dp(4)).toFloat()
            markControls.y = (if (placement == Gravity.TOP) safe.top + dp(8)
                else safe.bottom - markControls.height - dp(8)).toFloat()
            safe.inset(dp(5), dp(5))
            if (!annotation.render(request, target, safe, occupied.map(::localBounds), markControlsBounds())) {
                show(Mode.ASK, true)
                status.setText(if (target != null && !safe.contains(target)) R.string.guide_clipped
                    else R.string.guide_no_space)
            }
        }
    }

    fun highlight(screenBounds: Rect, draft: Boolean = false): Boolean {
        val bounds = localBounds(screenBounds)
        val safe = visibleArea(draft)
        if (bounds.isEmpty || !safe.contains(bounds)) return false
        // Prefer the chosen edge while editing unless it obscures the label.
        if (!draft) position(if (bounds.centerY() > layer.height / 2) Gravity.TOP else Gravity.BOTTOM)
        bounds.inset(-dp(6), -dp(6))
        if (!bounds.intersect(safe)) return false
        box.layoutParams = FrameLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left
            topMargin = bounds.top
        }
        box.alpha = if (draft) 0.8f else 1f
        box.visibility = View.VISIBLE
        updateGrip()
        if (!draft && layer.isAttachedToWindow) {
            val start = previousTip ?: PointF(bar.x + bar.width / 2f, bar.y + bar.height / 2f)
            val end = PointF(bounds.exactCenterX(), bounds.exactCenterY())
            cursor.fly(start, end) { previousTip = end }
        }
        return true
    }
}
