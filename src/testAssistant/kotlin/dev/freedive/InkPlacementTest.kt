package dev.freedive

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InkPlacementTest {
    @Test fun aNoteFitsBelowATopCornerLabelButNeverOverStop() {
        val safe = InkBox(6, 24, 246, 170)
        val label = InkBox(6, 24, 66, 48)
        val stop = InkBox(68, 24, 116, 72)
        assertEquals(InkBox(6, 75, 150, 115), inkPlacement(safe, 144, 40, label, listOf(stop), 3))
        assertNull(inkPlacement(safe, 144, 100, label, listOf(stop), 3))
        assertNull(inkPlacement(safe, 144, 40, label.copy(top = 23), emptyList(), 3))
        assertNull(inkPlacement(safe, 0, 0, null, emptyList(), 3))
        assertNull(inkPlacement(safe, 20, 25, null, listOf(safe), 3))
    }

    @Test fun matchesEveryPixelSearchOnCrowdedScreens() {
        val random = Random(481)
        repeat(500) {
            val safe = InkBox(2, 3, 24, 18)
            val width = random.nextInt(1, 14)
            val height = random.nextInt(1, 10)
            val gap = random.nextInt(3)
            val anchor = if (random.nextBoolean()) InkBox(6, 6, 12, 9) else null
            val occupied = List(random.nextInt(10)) {
                val x = random.nextInt(-5, 26)
                val y = random.nextInt(-8, 19)
                InkBox(x, y, x + random.nextInt(1, 10), y + random.nextInt(1, 9))
            }
            val obstacles = occupied + listOfNotNull(anchor)
            val focus = anchor ?: safe
            val candidates = mutableMapOf<InkBox, Int>()
            for (x in safe.left..safe.right - width) for (y in safe.top..safe.bottom - height) {
                if (obstacles.any { x < it.right + gap && x + width > it.left - gap &&
                        y < it.bottom + gap && y + height > it.top - gap }) continue
                val dx = x - (focus.left + (focus.width - width) / 2)
                val dy = y - (focus.top + (focus.height - height) / 2)
                candidates[InkBox(x, y, x + width, y + height)] = dx * dx + dy * dy
            }
            val result = inkPlacement(safe, width, height, anchor, occupied, gap)
            if (candidates.isEmpty()) assertNull(result)
            else assertEquals(candidates.values.min(), candidates[result])
        }
    }
}
