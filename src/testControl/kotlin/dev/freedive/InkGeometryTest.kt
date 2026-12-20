package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InkGeometryTest {
    private val page = InkBox(0, 0, 400, 800)

    private fun row(id: Int, box: InkBox, type: String = "View") = ControlTarget(
        "Row $id", ControlNode("0.$id", id, type, null, null), box.left, box.top, box.right, box.bottom
    )

    @Test fun overlapCountsOnlySharedArea() {
        val a = InkBox(0, 0, 100, 100)
        assertEquals(10_000, a.overlap(a))
        assertEquals(2_500, a.overlap(InkBox(50, 50, 150, 150)))
        assertEquals(0, a.overlap(InkBox(100, 0, 200, 100)))
        assertEquals(0, a.overlap(InkBox(0, 100, 100, 200)))
        assertEquals(0, a.overlap(InkBox(300, 300, 400, 400)))
        assertEquals(400, a.overlap(InkBox(10, 10, 30, 30)))
    }

    @Test fun fitKeepsACardInsideTheArea() {
        assertEquals(InkBox(40, 60, 140, 110), page.fit(40, 60, 100, 50))
        assertEquals(InkBox(0, 0, 100, 50), page.fit(-30, -30, 100, 50))
        assertEquals(InkBox(300, 750, 400, 800), page.fit(390, 790, 100, 50))
        assertEquals(page, page.fit(5, 5, 400, 800))
        assertEquals(200, page.centerX)
        assertEquals(400, page.centerY)
    }

    @Test fun aKeyboardOutsideTheAreaLeavesItUntouched() {
        assertSame(page, page.clearOfKeyboard(InkBox(0, 800, 400, 1000), 100, 100))
        val keyboard = InkBox(0, 500, 400, 800)
        assertEquals(InkBox(0, 0, 400, 500), page.clearOfKeyboard(keyboard, 100, 100))
        assertNull(page.clearOfKeyboard(keyboard, 100, 600))
        assertNull(page.clearOfKeyboard(page, 1, 1))
    }

    @Test fun noScreenOrAMissingAnchorFallsBackToTheWholeArea() {
        for (placement in listOf(AnswerPlacement(null, null), AnswerPlacement(null, 1),
            AnswerPlacement(ControlScreen("dev.example", 1, emptyList()).forAgent("Notes"), 3))) {
            assertEquals(page.width, placement.maxWidth(page, 120, 80, 4))
            assertEquals(page.height, placement.maxHeight(page, 200, 80, 4))
            val card = placement.place(page, 200, 120, 4)
            assertEquals(200 * 120, page.overlap(card))
            assertEquals(page.centerX, card.centerX)
        }
    }

    @Test fun aScrollingListDoesNotPushTheCardAway() {
        val list = row(1, page).copy(scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val screen = ControlScreen("dev.example", 1, listOf(list)).forAgent("Notes")
        assertEquals(AnswerPlacement(null, null).place(page, 200, 120, 4), AnswerPlacement(screen, null).place(page, 200, 120, 4))
    }

    @Test fun aCardAvoidsASelectedRowBeforePlainText() {
        val area = InkBox(0, 0, 300, 300)
        val text = row(1, InkBox(0, 0, 300, 150))
        val selected = row(2, InkBox(0, 150, 300, 300)).copy(selected = true)
        val screen = ControlScreen("dev.example", 1, listOf(text, selected)).forAgent("Notes")
        val card = AnswerPlacement(screen, null).place(area, 300, 150, 0)
        assertEquals(0, card.overlap(selected.let { InkBox(it.left, it.top, it.right, it.bottom) }))
    }

    @Test fun aClosedStrokeNeedsFourPointsReturningToItsStart() {
        fun stroke(vararg xy: Int) = InkStroke(0, 1, xy.toList().chunked(2) { InkPoint(it[0], it[1]) })
        assertFalse(stroke(10, 10, 50, 50, 10, 10).closed)
        assertTrue(stroke(10, 10, 50, 10, 50, 50, 10, 10).closed)
        assertFalse(stroke(10, 10, 50, 10, 50, 50, 10, 11).closed)
    }

    @Test fun aRejectedRowLeavesTheBuilderAndEarlierDrawingsIntact() {
        val builder = InkDrawing.Builder()
        assertNull(builder.finish())
        assertNull(builder.add(listOf(0, 1, 0, 0, 101, 0)))
        assertNull(builder.finish())
        assertNotNull(builder.add(listOf(0, 1, 0, 0, 50, 50)))
        val first = requireNotNull(builder.finish())
        assertNotNull(builder.add(listOf(3, 2, 10, 10, 90, 90)))
        assertEquals(1, first.strokeCount)
        assertEquals(2, requireNotNull(builder.finish()).strokeCount)
    }

    @Test fun thePointBudgetIsSharedAcrossStrokes() {
        val builder = InkDrawing.Builder()
        val full = listOf(1, 2) + List(128) { it % 100 }
        repeat(12) { assertNotNull(builder.add(full)) }
        assertNull(builder.add(listOf(0, 1, 0, 0, 10, 10)))
        assertEquals(12, requireNotNull(builder.finish()).strokeCount)
    }
}
