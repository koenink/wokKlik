package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InkStreamTest {
    private val line = listOf(0, 3, 12, 34, 56, 78)
    private val other = listOf(7, 8, 0, 0, 100, 100)

    private fun strokes(vararg chunks: String) = buildList {
        val stream = InkStream { addAll(it) }
        chunks.forEach(stream::feed)
    }

    @Test fun aBurstDeliversOneBatchWithoutLosingTheLastCompletedStroke() {
        val batches = mutableListOf<List<InkStroke>>()
        val stream = InkStream { batches.add(it) }
        stream.feed("""{"draw":[$line,$other,[]]}""")
        assertEquals(listOf(requireNotNull(InkDrawing.from(listOf(line, other))).strokes), batches)
    }

    @Test fun emitsFirstStrokeBeforeTheNextLineOrClosingObjectArrives() {
        val actual = mutableListOf<InkStroke>()
        val stream = InkStream { actual.addAll(it) }
        val drawing = requireNotNull(InkDrawing.from(listOf(line, other)))
        stream.feed("""{"draw":[[0,3,12,34,56,78""")
        assertTrue(actual.isEmpty())
        stream.feed("]")
        assertEquals(drawing.strokes.take(1), actual)
        stream.feed(",[7,8,0,0,100,10")
        assertEquals(1, actual.size)
        stream.feed("0]")
        assertEquals(drawing.strokes, actual)
        stream.feed("]}")
        assertEquals(drawing.strokes, actual)
    }

    @Test fun acceptsEveryChunkBoundaryAndJsonWhitespace() {
        val content = " \n{\t\"draw\" \r: [\n$line \t, \r[ 7,8,0,0, 100,100\t]\n] }"
        val expected = requireNotNull(InkDrawing.from(listOf(line, other))).strokes
        for (split in 0..content.length) {
            assertEquals("Split at $split", expected, strokes(content.take(split), content.drop(split)))
        }
        assertEquals(expected, strokes(*content.chunked(1).toTypedArray()))
    }

    @Test fun onlyPreviewsExplicitDrawingRowsAtTheStartOfAnObject() {
        for (prefix in listOf("", "Text ", "[", "{", """{"canvas":1,"draw":[""",
            """{"foo":{"draw":[""", """{"d raw":[""", """{"draw":""", """{"draw":[,""")) {
            assertTrue(prefix, strokes("$prefix$line]}").isEmpty())
        }
        val valid = """{"draw":[$line]}"""
        assertEquals(1, strokes(valid, valid).size)
        assertEquals(1, strokes("""{"draw":[$line,[],""", "$other]}").size)
        assertEquals(1, strokes("""{"draw":[$line""", "$other]}").size)
    }

    @Test fun malformedRowsStopPreviewingEvenIfValidRowsFollow() {
        for (bad in listOf("1.0", "1e1", "01", "\"1\"", "+1", "-1", "101", "null", "10000000",
            "1 0", "1,,2", "2,", "\u00a02", "0x01", "true")) {
            assertTrue(bad, strokes("""{"draw":[[0,3,12,34,56,$bad],$line]}""").isEmpty())
        }
    }

    @Test fun limitsCharactersRowsPointsAndCoordinatesPerStroke() {
        fun repeated(row: List<Int>, count: Int) = strokes("""{"draw":${List(count) { row }}}""").size
        val full = listOf(2, 3) + List(128) { it % 100 }
        assertEquals(64, repeated(line, 65))
        assertEquals(12, repeated(full, 13))
        assertEquals(0, repeated(full + listOf(10, 20), 1))
        assertTrue(strokes(" ".repeat(AGENT_REPLY_LIMIT), """{"draw":[$line]}""").isEmpty())
    }
}
