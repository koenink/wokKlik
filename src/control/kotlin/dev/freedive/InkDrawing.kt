package dev.freedive

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import kotlin.math.hypot

internal data class InkPoint(val x: Int, val y: Int)

internal data class InkStroke(val colorIndex: Int, val width: Int, val points: List<InkPoint>) {
    val closed = points.size > 3 && points.first() == points.last()

    // The tangent bisects the two pen directions, even at uneven point spacing.
    fun trace(cubic: (Float, Float, Float, Float, Float, Float) -> Unit) {
        fun distance(a: InkPoint, b: InkPoint) = hypot((b.x - a.x).toFloat(), (b.y - a.y).toFloat())
        fun control(v: Int, offset: Float) = (v + offset).coerceIn(0f, 100f)
        val last = points.lastIndex
        for (i in 0 until last) {
            val a = points[i]
            val b = points[i + 1]
            val length = distance(a, b)
            if (length == 0f) continue
            val before = points.getOrNull(i - 1) ?: if (closed) points[last - 1] else a
            val after = points.getOrNull(i + 2) ?: if (closed) points[1] else b
            val incoming = length / distance(before, a).coerceAtLeast(1f)
            val outgoing = length / distance(b, after).coerceAtLeast(1f)
            val dx = b.x - a.x
            val dy = b.y - a.y
            cubic(
                control(a.x, (dx + (a.x - before.x) * incoming) / 6f),
                control(a.y, (dy + (a.y - before.y) * incoming) / 6f),
                control(b.x, -(dx + (after.x - b.x) * outgoing) / 6f),
                control(b.y, -(dy + (after.y - b.y) * outgoing) / 6f),
                b.x.toFloat(), b.y.toFloat()
            )
        }
    }
}

// Each row is one pen-down stroke on a 100 x 100 page, in drawing order.
internal class InkDrawing private constructor(val strokes: List<InkStroke>) {
    val strokeCount get() = strokes.size

    // Apply the same row and page limits to previews and final drawings.
    class Builder {
        private val strokes = mutableListOf<InkStroke>()
        private var total = 0

        fun add(row: List<Int>): InkStroke? {
            if (strokes.size >= MAX_STROKES || row.size !in 6..MAX_ROW || row.size % 2 != 0) return null
            if (row[0] !in 0..7 || row[1] !in 1..8 || total + (row.size - 2) / 2 > MAX_POINTS) return null
            val points = (2 until row.size step 2).map { i ->
                if (row[i] !in 0..100 || row[i + 1] !in 0..100) return null
                InkPoint(row[i], row[i + 1])
            }
            total += points.size
            return InkStroke(row[0], row[1], points).also { strokes.add(it) }
        }

        fun finish() = if (strokes.isEmpty()) null else InkDrawing(strokes.toList())
    }

    companion object {
        const val MAX_STROKES = 64
        private const val MAX_POINTS = 768
        const val MAX_ROW = 2 + 2 * 64

        fun from(rows: List<List<Int>>): InkDrawing? {
            val drawing = Builder()
            for (row in rows) drawing.add(row) ?: return null
            return drawing.finish()
        }

        fun read(reader: JsonReader): InkDrawing? {
            val drawing = Builder()
            try {
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return null
                reader.beginArray()
                while (reader.hasNext()) {
                    if (reader.peek() != JsonToken.BEGIN_ARRAY) return null
                    reader.beginArray()
                    val row = mutableListOf<Int>()
                    while (reader.hasNext()) {
                        if (row.size == MAX_ROW || reader.peek() != JsonToken.NUMBER) return null
                        row += reader.nextString().toIntOrNull() ?: return null
                    }
                    reader.endArray()
                    drawing.add(row) ?: return null
                }
                reader.endArray()
            } catch (_: IOException) {
                return null
            }
            return drawing.finish()
        }
    }
}
