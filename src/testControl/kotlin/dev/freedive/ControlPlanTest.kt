package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlPlanTest {
    private fun button(text: String, id: Int = 1) = ControlTarget(text,
        ControlNode("0.$id", id, "Button", null, null), 0, 0, 100, 100, clickable = true)
    private fun screen(vararg targets: ControlTarget) = ControlScreen("dev.example", 9, targets.toList())

    @Test fun dragNeedsTwoDistinctVisibleTargetsAndSeparateReview() {
        val song = button("Blue Reef").copy(draggable = true)
        val list = button("Weekend", 2)
        val ui = screen(song, list)
        val move = ControlStep.Drag(song.label, list.label)
        assertEquals(song, ui.resolve(move))
        assertEquals(Decision.REVIEW, ui.decision(move, model = false, quick = true))
        assertEquals(Decision.MANUAL, ui.decision(move, model = true, quick = true))
        assertNull(screen(song, list.copy(available = false)).resolve(move))
        assertNull(screen(song, list.copy(editor = true)).resolve(move))
        assertNull(screen(song.copy(draggable = false), list).resolve(move))
        assertNull(screen(song, list, button("WEEKEND", 3)).resolve(move))
        assertNull(screen(song, list.copy(node = song.node)).resolve(move))
        assertEquals(Decision.MANUAL, screen(song, button("Delete", 2))
            .decision(ControlStep.Drag("Blue Reef", "Delete"), model = false, quick = true))
        assertEquals(Decision.MANUAL, screen(song.copy(label = "Buy"), list)
            .decision(ControlStep.Drag("Buy", "Weekend"), model = false, quick = true))
        assertFalse(listOf(move).validSequence(model = true))
    }

    @Test fun anUnnamedEntryNeedsExactlyOneEmptyNamedFieldAndAlwaysPauses() {
        val step = ControlStep.Type(null, "Blue Reef")
        val search = button("Search").copy(clickable = false, editor = true, editable = true)
        val ui = screen(search)
        assertEquals(search, ui.resolve(step))
        assertEquals(Decision.REVIEW, ui.decision(step, model = false, quick = true))
        assertNull(screen(search, search.copy(label = "Song", editable = false)).resolve(step))
        assertNull(screen(search.copy(editable = false)).resolve(step))
        assertNull(screen(search.copy(label = "")).resolve(step))
        assertNull(screen(search.copy(label = "Password")).resolve(step))
        assertFalse(listOf(step).validSequence(model = true))
        assertFalse(listOf(step, ControlStep.Tap("Find")).validSequence(model = false))
    }

    @Test fun directNavigationIsBoundToTheActualLabel() {
        val ui = screen(button("Search"))
        val search = ControlStep.Tap("Search")
        assertEquals(Decision.DIRECT, ui.decision(search, model = false, quick = true))
        assertEquals(Decision.REVIEW, ui.decision(search, model = true, quick = true))
        assertEquals(Decision.REVIEW, ui.decision(search, model = false, quick = false))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.TapAt(60, 30), false, true))
        assertEquals(Decision.MISSING, ui.decision(ControlStep.Tap("Search again"), false, true))
        assertEquals(Decision.REVIEW, screen(button("Weekend")).decision(ControlStep.Tap("Weekend"), false, true))
        assertEquals(Decision.MANUAL, screen(button("Send")).decision(ControlStep.Tap("Send"), false, true))
        assertEquals(Decision.MANUAL, screen(button("付款")).decision(ControlStep.TapAt(20, 10), false, true))
        assertEquals(Decision.MANUAL, screen(button("Buy now")).decision(ControlStep.Tap("Buy now"), true, true))
    }

    @Test fun onlyASearchFieldCanTakeTextWithoutAnExtraStep() {
        for (label in listOf("Expand", "Collapse", "Show more", "Show less", "展开", "收起")) {
            val control = button(label)
            val page = screen(control.copy(editor = true, editable = true, clickable = false))
            assertEquals(Decision.DIRECT, screen(control).decision(ControlStep.Tap(label), false, true))
            assertEquals(Decision.REVIEW, page.decision(ControlStep.Type(label, "Sunset"), false, true))
        }
        for (label in listOf("Find", "Search", "Filter", "搜索", "Buscar", "検索")) {
            val page = screen(button(label).copy(editor = true, editable = true, clickable = false))
            assertEquals(Decision.DIRECT, page.decision(ControlStep.Type(label, "Sunset"), false, true))
        }
    }

    @Test fun editedFieldsAndDuplicatesAreNotShared() {
        val ui = screen(button("Search"), button("Tide", 2), button("tide", 3), button("Delete", 4),
            button("Hidden", 5).copy(available = false), button("Song", 6).copy(editor = true))
        assertEquals(listOf("Search"), ui.shareableLabels())
        assertEquals(Decision.MISSING, ui.decision(ControlStep.Tap("Tide"), false, true))
        assertFalse(ui.sameApp(ui.copy(windowId = 10)))
        assertFalse(ui.sameApp(ui.copy(packageName = "other")))
    }

    @Test fun reviewIsRequiredForATextChangeOutsideSearch() {
        val ui = screen(button("Song").copy(editor = true, editable = true))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Type("Song", "Sea Glass"), false, true))
        assertEquals(Decision.MANUAL, ui.decision(ControlStep.Type("Song", "password"), false, true))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Back, false, true))
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Open(Destination.SETTINGS), true, true))
    }

    @Test fun anUnrelatedChangeCannotEnableAnExistingNextAction() {
        val search = button("Search")
        val find = button("Find", 2)
        val before = screen(search, find, button("One", 3))
        val after = screen(search, find, button("Two", 3))
        val tap = ControlStep.Tap("Search")
        val next = ControlStep.Tap("Find")
        assertFalse(before.canContinue(tap, next, after))
        assertTrue(screen(search).canContinue(tap, next, after))
        assertTrue(before.canContinue(tap, next, screen(find)))
        assertTrue(before.canContinue(tap, next, screen(search.copy(selected = true), find)))
        assertFalse(before.canContinue(tap, next, screen(find).copy(windowId = 10)))
        assertTrue(before.canContinue(tap, ControlStep.WaitFor("Result"), after))
    }

    @Test fun scrollUntilHasOneBoundedLocalPlan() {
        val seek = ControlStep.ScrollUntil(ScrollDirection.DOWN, "Blue Reef")
        val plan = ControlPlan(listOf(seek), false, false, 500)
        assertEquals(seek, plan.until)
        assertEquals(List(MAX_STEPS) { ControlStep.Scroll(ScrollDirection.DOWN) }, plan.steps)
        assertFalse(validPlannerInput("Scroll down until Blue Reef", listOf("Find")))
        assertThrows(IllegalArgumentException::class.java) { ControlPlan(listOf(seek), true, true, 0) }
        assertThrows(IllegalArgumentException::class.java) {
            ControlPlan(listOf(seek, ControlStep.Tap("Find")), false, true, 0)
        }
    }

    @Test fun repeatedScrollNeedsAMovingViewport() {
        val scroll = ControlStep.Scroll(ScrollDirection.DOWN)
        val region = button("List").copy(clickable = false, scrollActions = mapOf(scroll.direction to 1))
        val item = button("Track", 2).copy(node = ControlNode("0.1.0", 4, "TextView", null, null))
        val before = screen(region, item, button("One", 3))
        val unrelated = screen(region, item, button("Two", 3))
        assertFalse(before.canContinue(scroll, scroll, unrelated))
        assertTrue(before.canContinue(scroll, scroll, screen(region, item.copy(top = -16))))
        val top = region.copy(scrollActions = mapOf(scroll.direction to 1, ScrollDirection.UP to 2))
        assertTrue(before.canContinue(scroll, scroll, screen(top, item)))
    }

    @Test fun planOnlyAdvancesWhenAskedAndExpires() {
        val plan = ControlPlan(listOf(ControlStep.Tap("Search"), ControlStep.Type("Song", "Sea Glass")),
            model = false, quick = true, started = 100)
        assertFalse(plan.valid(99))
        assertTrue(plan.valid(100))
        assertFalse(plan.valid(100 + Session.LIFETIME_MS))
        assertFalse(plan.last)
        plan.advance(screen(button("Search")))
        assertTrue(plan.last)
        assertThrows(IllegalStateException::class.java) { plan.advance(screen()) }
        assertThrows(IllegalArgumentException::class.java) {
            ControlPlan(listOf(ControlStep.Home, ControlStep.Tap("Find")), false, true, 100)
        }
    }

    @Test fun onlyOneVisibleNonEditorLabelCanFinishAWait() {
        val result = button("4:08").copy(clickable = false)
        val wait = ControlStep.WaitFor(result.label)
        assertEquals(LabelMatch.FOUND, screen(result).match(wait))
        assertEquals(LabelMatch.ABSENT, screen(button("14:08")).match(wait))
        assertEquals(LabelMatch.UNAVAILABLE, screen(result, result.copy(available = false)).match(wait))
        assertEquals(LabelMatch.UNAVAILABLE, screen(result.copy(available = false)).match(wait))
        assertEquals(LabelMatch.UNAVAILABLE, screen(result.copy(editor = true, editable = true)).match(wait))
        assertEquals(LabelMatch.UNAVAILABLE, screen(button("PIN")).match(ControlStep.WaitFor("PIN")))
        assertEquals(Decision.DIRECT, screen().decision(wait, model = false, quick = false))
        assertEquals(Decision.MANUAL, screen().decision(wait, model = true, quick = true))
        assertNull(screen(result).resolve(wait))
    }

    @Test fun waitTimeNeverExtendsThePlanOrEnablesAnotherStep() {
        val wait = ControlStep.WaitFor("4:08")
        val find = ControlStep.Tap("Find")
        val plan = ControlPlan(listOf(find, wait), model = false, quick = true, started = 100)
        plan.advance(screen(button("Find")))
        assertTrue(plan.last)
        assertEquals(5_300L, plan.waitDeadline(300))
        val expires = 100 + Session.LIFETIME_MS
        assertEquals(expires, plan.waitDeadline(expires - 10))
        assertThrows(IllegalStateException::class.java) { plan.advance(screen()) }
        assertThrows(IllegalArgumentException::class.java) { ControlPlan(listOf(wait, find), false, true, 0) }
        assertThrows(IllegalArgumentException::class.java) { ControlPlan(listOf(wait), true, true, 0) }
    }

    @Test fun laterActionsRememberExactlyWhichFieldsWereFilled() {
        val song = button("Song").copy(editor = true, editable = true, clickable = false)
        val artist = song.copy(label = "Artist", node = song.node.copy(path = "0.2"))
        val plan = ControlPlan(listOf(ControlStep.Type("Song", "Sea Glass"),
            ControlStep.Type("Artist", "Tide"), ControlStep.Tap("Find")), false, true, 100)
        plan.advance(screen(song, artist))
        val afterFirstField = plan.entries
        plan.advance(screen(artist))
        assertEquals(listOf("Sea Glass"), afterFirstField.map { it.text })
        assertEquals(listOf(song, artist), plan.entries.map { it.target })
        assertEquals(listOf("Sea Glass", "Tide"), plan.entries.map { it.text })
    }

    @Test fun checkableControlsNeverRunFromTheNavigationList() {
        for (checked in listOf(true, false)) {
            val toggle = button("Search").copy(checked = checked)
            assertEquals(Decision.REVIEW, screen(toggle).decision(ControlStep.Tap("Search"), false, true))
            val field = toggle.copy(editor = true, editable = true)
            assertEquals(Decision.REVIEW, screen(field).decision(ControlStep.Type("Search", "Tide"), false, true))
            val scroll = toggle.copy(scrollActions = mapOf(ScrollDirection.DOWN to 5))
            assertEquals(Decision.REVIEW,
                screen(scroll).decision(ControlStep.Scroll(ScrollDirection.DOWN), false, true))
        }
    }

    @Test fun aBorrowedTitleStaysLocalAndRequiresReview() {
        val target = button("Search").copy(caption = button("Search", 2).node)
        val ui = screen(target)
        assertEquals(Decision.REVIEW, ui.decision(ControlStep.Tap("Search"), false, true))
        assertTrue(ui.shareableLabels().isEmpty())
    }

    @Test fun shareOnlyActionsAndKeepStaticLabelsForLocalInspection() {
        val name = button("Song title").copy(clickable = false)
        val ui = screen(name, button("Try", 2), button("Search", 3).copy(editor = true, editable = true),
            button("Hold", 4).copy(clickable = false, longClickable = true),
            button("More", 5).copy(clickable = false, scrollActions = mapOf(ScrollDirection.DOWN to 5)),
            button("a@example.org", 6), button("Private key", 7))
        assertEquals(name, ui.resolve(ControlStep.Point("Song title")))
        assertEquals(listOf("Try", "Search", "Hold", "More"), ui.shareableLabels())
    }
}
