package dev.freedive

import android.view.accessibility.AccessibilityNodeInfo
import dev.freedive.ControlStep.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleSelectionTest {
    private val query = ReadSelection("Second view")
    private val group = SelectionCollection(ControlNode("0.1", 61, "ScrollView", "example:id/choices", null), 1, 2)
    private val item = SelectionEvidence(
        ControlNode("0.1.4", 42, "LinearLayout", null, null), group, 0, 1, listOf(100, 20, 200, 60), true
    )

    @Test fun aSelectionReadIsLocalAndCannotBeCombinedWithAnAction() {
        for (goal in listOf("Is Second view selected?", "Is “Second view” selected?", "“Second view”选中了吗？")) {
            assertEquals(goal, listOf(query), controlSteps(goal))
            assertFalse(goal, validPlannerInput(goal, listOf("Second view", "Search")))
            assertFalse(goal, validPlannerInput(goal, emptyList()))
        }
        for (goal in listOf(
            "Is Second view or First view selected?",
            "Is Second view selected then tap Search",
            "Tap Search then is Second view selected",
            "Is Second view selected? Never mind",
            "Is “Password” selected?",
            "Is “Submit” selected?"
        )) assertNull(goal, controlSteps(goal))
        assertFalse(listOf(query).validSequence(model = true))
        assertFalse(listOf(query, Tap("Search")).validSequence(model = false))
        assertEquals(Decision.MANUAL, ControlScreen("example.app", 1, emptyList())
            .decision(query, model = false, quick = true))
        assertEquals(PlannerError.INVALID_REPLY, PlannerResult(listOf(query))
            .checkedFor("Is Second view selected?", listOf("Second view")).error)
    }

    private val peer = item.copy(
        node = item.node.copy(path = "0.1.3", source = 41), column = 0, bounds = listOf(0, 20, 100, 60)
    )

    @Test fun bothNativeFlagsRequireOneActivePeerInACompleteSingleGroup() {
        for (expected in listOf(true, false)) {
            val probe = SelectionProbe(query.label)
            probe.record(listOf(null, "Another view"), group, peer.copy(selected = !expected))
            probe.record(listOf(null, "SECOND VIEW", "Second view"), group, item.copy(selected = expected))
            assertEquals(expected, probe.answer()?.target?.selected)
        }

        for (states in listOf(listOf(false, false), listOf(true, true))) {
            val probe = SelectionProbe(query.label)
            probe.record(listOf("Second view"), group, item.copy(selected = states[0]))
            probe.record(listOf("Another view"), group, peer.copy(selected = states[1]))
            assertNull(states.toString(), probe.answer())
        }
        val incomplete = SelectionProbe(query.label)
        incomplete.record(listOf("Second view"), group, item)
        assertNull(incomplete.answer())
        incomplete.record(listOf("Another view"), group, peer.copy(column = item.column, selected = false))
        assertNull(incomplete.answer())
        val conflictingPeer = SelectionProbe(query.label)
        conflictingPeer.record(listOf("Second view"), group, item)
        conflictingPeer.record(listOf("Another view"), group, null)
        assertNull(conflictingPeer.answer())
    }

    @Test fun aMissingDuplicateClippedOrConflictingItemCannotAnswer() {
        fun withPeer() = SelectionProbe(query.label).apply {
            record(listOf("Another view"), group, peer.copy(selected = false))
        }
        val missing = withPeer()
        missing.record(listOf("Second view extended"), group, item)
        assertNull(missing.answer())
        for (duplicate in listOf(item, null)) {
            val duplicateProbe = withPeer()
            duplicateProbe.record(listOf("Second view"), group, item)
            duplicateProbe.record(listOf("SECOND VIEW"), group, duplicate)
            assertNull(duplicateProbe.answer())
        }
        val otherGroup = withPeer()
        otherGroup.record(listOf("Second view"), group, item)
        assertEquals(true, otherGroup.answer()?.target?.selected)
        otherGroup.record(listOf("SECOND VIEW"), null, null)
        assertNull(otherGroup.answer())

        val conflict = withPeer()
        conflict.record(listOf("Second view", "First view"), group, item)
        assertNull(conflict.answer())
        val clipped = withPeer()
        clipped.record(listOf("Second view"), group, null)
        assertNull(clipped.answer())
    }

    @Test fun anActionSetTextNodeIsAnEditorEvenWithoutEditableClassOrInputType() {
        assertTrue(isControlEditor(false, 0, "android.view.View", listOf(AccessibilityNodeInfo.ACTION_SET_TEXT)))
        assertTrue(isControlEditor(false, 0, "android.widget.EditText", emptyList()))
        assertFalse(isControlEditor(false, 0, "android.widget.LinearLayout", emptyList()))
        assertThrows(IllegalArgumentException::class.java) { checkEditorLabels(null, "Access code", "Password") }
    }
}
