package dev.freedive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt

private fun Rect.box() = InkBox(left, top, right, bottom)

/** Read-only artwork. Coordinates are relative to this layer, not the display. */
internal class ScreenArtwork(context: Context) : FrameLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val ink = GuideInk(context)
    private val excluded = Rect()
    private val iris = context.getColor(R.color.pip_night_accent)
    private val note = TextView(context).apply {
        setTextColor(Color.rgb(252, 250, 247))
        typeface = Typeface.create(resources.getFont(R.font.pip_sans), 540, false)
        textSize = 15f
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            setColor(context.getColor(R.color.pip_night))
            setStroke(dp(1), context.getColor(R.color.pip_night_stroke))
            cornerRadius = dp(16).toFloat()
        }
    }

    init {
        isSaveFromParentEnabled = false
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        contentDescription = context.getString(R.string.guide_annotation)
        addView(ink, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(note)
        clear()
    }

    fun render(request: GuideAnnotation, target: Rect?, safe: Rect, occupied: List<Rect>, controls: Rect): Boolean {
        clear()
        if (safe.isEmpty || controls.isEmpty || (request.label == null) != (target == null)) return false
        if (target != null && (target.isEmpty || !safe.contains(target) || Rect.intersects(controls, target))) {
            return false
        }
        val blocks = (occupied + controls).map { it.box() }
        avoid(controls)
        fun place(w: Int, h: Int) = inkPlacement(safe.box(), w, h, target?.box(), blocks, dp(6))

        when (request) {
            is GuideMark -> {
                val area = if (target != null) safe else {
                    val wave = request.shape == InkShape.WAVE
                    val sizes = if (wave) listOf(292, 222, 164, 120) else listOf(204, 154, 112, 82)
                    val free = sizes.firstNotNullOfOrNull { size ->
                        place(dp(size), dp(if (wave) size / 2 else size))
                    } ?: return false
                    Rect(free.left, free.top, free.right, free.bottom)
                }
                if (!ink.drawMark(request.shape, target, area)) return false
            }
            is GuideNote -> {
                val brand = context.getString(R.string.guide_brand)
                note.text = SpannableString(brand + " · " + request.text).apply {
                    setSpan(ForegroundColorSpan(iris), 0, brand.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // Try the natural width first, then wrap into a narrower gap.
                val free = listOf(260, 188, 132).firstNotNullOfOrNull { width ->
                    note.measure(MeasureSpec.makeMeasureSpec(minOf(dp(width), safe.width()), MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                    if (note.lineCount > 4) null else place(note.measuredWidth, note.measuredHeight)
                } ?: run {
                    note.text = ""
                    return false
                }
                val left = Gravity.getAbsoluteGravity(Gravity.START, LAYOUT_DIRECTION_LTR)
                note.layoutParams = LayoutParams(free.width, free.height, Gravity.TOP or left).apply {
                    leftMargin = free.left
                    topMargin = free.top
                }
                note.visibility = VISIBLE
                if (target != null) ink.drawMark(InkShape.UNDERLINE, target, safe)
            }
        }
        visibility = VISIBLE
        return true
    }

    // A long arrow or a dragged Stop control can reach beyond the initial
    // target. Leave the control's entire touch area clear even during animation.
    fun avoid(controls: Rect) {
        excluded.set(controls)
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val saved = canvas.save()
        canvas.clipOutRect(excluded)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(saved)
    }

    fun clear() {
        ink.clear()
        note.text = ""
        note.visibility = GONE
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        clear()
        super.onDetachedFromWindow()
    }
}
