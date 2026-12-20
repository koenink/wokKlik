package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InkDrawingTest {
    private val line = listOf(0, 2, 0, 0, 100, 100)

    @Test fun keepsPenOrderColorAndWidthWithoutRetainingInput() {
        val row = mutableListOf(7, 8, 20, 80, 65, 40, 90, 55)
        val drawing = requireNotNull(InkDrawing.from(listOf(line, row)))
        row.clear()
        assertEquals(2, drawing.strokeCount)
        assertEquals(0, drawing.strokes.first().colorIndex)
        val last = drawing.strokes.last()
        assertEquals(7, last.colorIndex)
        assertEquals(8, last.width)
        assertEquals(listOf(InkPoint(20, 80), InkPoint(65, 40), InkPoint(90, 55)), last.points)
    }

    @Test fun rejectsAnEntireDrawingWithOneBadStroke() {
        assertNull(InkDrawing.from(emptyList()))
        for (row in listOf(emptyList(), line.dropLast(1), line + 4, listOf(8, 1, 1, 2, 3, 4),
            listOf(-1, 1, 1, 2, 3, 4), listOf(0, 0, 1, 2, 3, 4), listOf(0, 9, 1, 2, 3, 4),
            listOf(0, 1, -1, 2, 3, 4), listOf(0, 1, 1, 2, 3, 101))) {
            assertNull(InkDrawing.from(listOf(line, row)))
        }
    }

    @Test fun boundsCostPerLineAndAcrossThePage() {
        val full = listOf(2, 3) + List(128) { it % 100 }
        assertNotNull(InkDrawing.from(List(12) { full }))
        assertNull(InkDrawing.from(List(12) { full } + listOf(line)))
        assertNull(InkDrawing.from(listOf(full + listOf(8, 8))))
        assertNotNull(InkDrawing.from(List(64) { line }))
        assertNull(InkDrawing.from(List(65) { line }))
    }

    @Test fun curvesGoThroughAnchorsAndTheirControlHullStaysOnThePage() {
        val row = listOf(2, 1, 1, 99, 0, 100, 0, 0, 100, 0, 100, 100, 0, 100, 1, 99)
        val stroke = requireNotNull(InkDrawing.from(listOf(row))).strokes.single()
        assertTrue(stroke.closed)
        var i = 1
        stroke.trace { a, b, c, d, x, y ->
            assertTrue(listOf(a, b, c, d).all { it in 0f..100f })
            val point = stroke.points[i++]
            assertEquals(point.x.toFloat(), x)
            assertEquals(point.y.toFloat(), y)
        }
        assertEquals(stroke.points.size, i)
        val dot = requireNotNull(InkDrawing.from(listOf(listOf(1, 4, 40, 60, 40, 60)))).strokes.single()
        assertFalse(dot.closed)
        dot.trace { _, _, _, _, _, _ -> error("A dot has no travel") }
    }
}
