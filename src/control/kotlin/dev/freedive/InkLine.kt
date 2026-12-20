package dev.freedive

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val inkColors = intArrayOf(
    0xFF352737.toInt(), 0xFFF75D38.toInt(), 0xFFED9E1B.toInt(), 0xFF269C78.toInt(),
    0xFF387BDC.toInt(), 0xFF8D59CF.toInt(), 0xFFEA5684.toInt(), 0xFFFFFFFF.toInt()
)

// Sample the centerline once. Both the pressure ribbon and the nib use its arc length.
internal class InkLine(val stroke: InkStroke, page: RectF) {
    private val unit = page.width() / 100f
    private val nib = unit * (0.24f + 0.17f * stroke.width)
    private val color = inkColors[stroke.colorIndex]
    private val loop = stroke.closed
    val startX = page.left + stroke.points.first().x * unit
    val startY = page.top + stroke.points.first().y * unit
    val endX = page.left + stroke.points.last().x * unit
    val endY = page.top + stroke.points.last().y * unit
    val path = Path().apply {
        moveTo(startX, startY)
        stroke.trace { a, b, c, d, x, y ->
            cubicTo(page.left + a * unit, page.top + b * unit, page.left + c * unit, page.top + d * unit,
                page.left + x * unit, page.top + y * unit)
        }
    }
    private val measure = PathMeasure(path, false)
    private val length = measure.length
    private val count = (length / unit * 2.2f).roundToInt().coerceIn(20, 768)
    private val edges = FloatArray((count + 1) * 4)
    private val pos = FloatArray(2)
    private val tangent = FloatArray(2)
    private val outline = Path()
    private var drawn = -1f
    val duration = (108 + length / unit * 5.2f + stroke.points.size * 8).toLong().coerceAtMost(1_680)
    val gestureDuration = duration.coerceIn(145, 420)

    // Only sample a ribbon when its turn comes under the pen.
    private fun sampleEdges() {
        for (i in 0..count) {
            val t = i.toFloat() / count
            sample(t)
            val radius = radius(t)
            val dx = -tangent[1] * radius
            val dy = tangent[0] * radius
            edges[i * 4] = pos[0] - dx
            edges[i * 4 + 1] = pos[1] - dy
            edges[i * 4 + 2] = pos[0] + dx
            edges[i * 4 + 3] = pos[1] + dy
        }
    }

    // Never inject a dot or a tight loop that Android may interpret as a tap.
    fun movesPast(slop: Float): Boolean {
        for (ms in 16 until gestureDuration.toInt() step 16) {
            sample(ms.toFloat() / gestureDuration)
            if (hypot(pos[0] - startX, pos[1] - startY) > slop) return true
        }
        return false
    }

    private fun radius(t: Float): Float {
        val taper = if (loop) 1f else {
            val k = minOf(t * 8f, (1f - t) * 5f, 1f)
            0.26f + 0.74f * k * k * (3f - 2f * k)
        }
        val pressure = 0.77f + 0.21f * abs(tangent[1]) + 0.11f * sin(t * 2f * PI).toFloat()
        return nib * pressure * taper
    }

    private fun sample(t: Float) {
        if (!measure.getPosTan(length * t, pos, tangent)) {
            pos[0] = startX
            pos[1] = startY
        }
    }

    fun point(t: Float, out: FloatArray) {
        sample(t)
        out[0] = pos[0]
        out[1] = pos[1]
    }

    fun paint(canvas: Canvas, paint: Paint, t: Float) {
        if (t <= 0f) return
        if (t != drawn) {
            outline.rewind()
            if (length == 0f) {
                outline.addCircle(startX, startY, nib * (0.25f + 0.95f * t), Path.Direction.CW)
            } else {
                if (drawn < 0f) sampleEdges()
                val last = (t * count).toInt()
                sample(t)
                val radius = radius(t)
                val dx = -tangent[1] * radius
                val dy = tangent[0] * radius
                outline.moveTo(edges[0], edges[1])
                for (i in 1..last) outline.lineTo(edges[4 * i], edges[4 * i + 1])
                outline.lineTo(pos[0] - dx, pos[1] - dy)
                outline.quadTo(pos[0] + tangent[0] * radius * 1.5f, pos[1] + tangent[1] * radius * 1.5f,
                    pos[0] + dx, pos[1] + dy)
                for (i in last downTo 0) outline.lineTo(edges[4 * i + 2], edges[4 * i + 3])
                outline.quadTo(startX - (edges[3] - edges[1]) * 0.75f,
                    startY + (edges[2] - edges[0]) * 0.75f, edges[0], edges[1])
                outline.close()
            }
            drawn = t
        }
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawPath(outline, paint)
    }
}
