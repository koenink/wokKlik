package dev.freedive

import dev.freedive.ControlStep.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberedControlsTest {
    private fun button(id: Int, label: String) = ControlTarget(
        label, ControlNode("0.$id", id, "Button", null, null), 0, id * 20, 100, id * 20 + 20, clickable = true
    )
    private val first = button(1, "Search")
    private val second = button(2, "Search")
    private val title = button(3, "Title").copy(clickable = false)
    private val screen = ControlScreen("dev.example", 1, listOf(
        button(4, "").copy(available = false), first, button(5, "Hidden").copy(available = false),
        second, title, button(6, "Delete"), button(7, "Find")
    ))

    @Test fun numbersComeFromTheDisplayedListAndNeverPickADuplicateByName() {
        assertEquals(listOf("Search", "Search", "Title", "Delete", "Find"), screen.numberedTargets.map { it.label })
        assertEquals(listOf("Find"), screen.shareableLabels())
        assertNull(screen.resolve(Tap("Search")))
        assertNull(screen.resolve(Point("Search")))
        for (request in listOf("Tap #2", "Tap number 2", "Click number two", "请点击2号", "轻点第二个", "点按编号2")) {
            val step = controlSteps(request, screen)!!.single()
            assertSame(request, second, screen.resolve(step))
            assertEquals(Decision.REVIEW, screen.decision(step, model = false, quick = true))
        }
        for (request in listOf("Point to #3", "Point to number three", "指向3号", "指向第三个")) {
            val step = controlSteps(request, screen)!!.single()
            assertSame(request, title, screen.resolve(step))
            assertEquals(Decision.DIRECT, screen.decision(step, model = false, quick = true))
        }
    }

    @Test fun onlyTheOriginalInspectionCanResolveANumber() {
        assertNull(screen.resolve(controlSteps("Tap #2")!!.single()))
        val tap = controlSteps("Tap #2", screen)!!.single()
        assertNull(screen.copy(windowId = 2).resolve(tap))
        assertNull(screen.copy(targets = listOf(second, first)).resolve(tap))
        assertNull(screen.copy(targets = screen.targets + button(8, "Extra")).resolve(tap))
        assertNull(screen.resolve(controlSteps("Tap #6", screen)!!.single()))
        assertNull(screen.resolve(controlSteps("Tap #3", screen)!!.single()))
        assertEquals(Decision.MANUAL, screen.decision(controlSteps("Tap #4", screen)!!.single(), false, true))
        assertThrows(IllegalArgumentException::class.java) { ControlPlan(listOf(tap), true, false, 100) }
        assertThrows(IllegalArgumentException::class.java) { ControlPlan(listOf(tap, Tap("Find")), false, true, 100) }
    }

    @Test fun quotedNumbersStayLiteralAndInvalidNumbersNeverFallBackToLabels() {
        assertEquals(Tap("#3"), controlSteps("Tap “#3”", screen)!!.single())
        assertEquals(Point("number 3"), controlSteps("Point to \"number 3\"", screen)!!.single())
        assertEquals(Tap("三号"), controlSteps("点击「三号」", screen)!!.single())
        for (request in listOf("Tap #0", "Tap #01", "Tap number 0", "Tap #999999999999", "点按0号",
            "Tap #2 then tap Find", "Tap Search then click number 2", "点击1号然后点击2号", "Long press #3",
            "Tap #1 or #2", "Tap number 3 please stop", "Tap #2 instead", "Point to #1 then tap #1",
            "Tap #1 then wait for Search", "Tap Search then wait for number 2")) {
            assertNull(request, controlSteps(request, screen))
        }
    }

    @Test fun numbersStayLocalEvenWhenSharingLabels() {
        for (request in listOf("Tap #2", "Point to number 2", "Click number two", "指向3号", "点击第一个",
            "Tap #1 then tap Find", "Tap Search then point to #3", "请点击编号2")) {
            assertFalse(request, validPlannerInput(request, emptyList()))
            assertFalse(request, validPlannerInput(request, screen.shareableLabels()))
        }
        assertTrue(validPlannerInput("Type “#3” into “Song”", listOf("Song")))
    }
}
