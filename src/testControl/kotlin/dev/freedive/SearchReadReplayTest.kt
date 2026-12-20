package dev.freedive

import dev.freedive.ControlStep.*
import kotlin.system.measureNanoTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Synthetic snapshots only. Includes fixture construction and assertions, not Android dispatch.
// FREEDIVE_REPLAY_TIMING=1 ./gradlew testControlDebugUnitTest --tests '*SearchReadReplayTest' --rerun-tasks --info
class SearchReadReplayTest {
    private fun goals(title: String) = listOf(
        "Search here for “$title” then read its row",
        "在此应用搜索“$title”然后读取所在行",
        "Busca “$title” en esta app y luego lee su fila",
        "Cherche dans cette appli “$title” puis lis sa ligne",
        "Suche in dieser App nach “$title” dann lies die Zeile",
        "このアプリで「$title」を検索、次にその行を読んで"
    )

    private val titles = listOf("Café Bleu", "潮汐", "North → East", "Now and then")
    private fun target(label: String, index: Int, x: Int, y: Int, widget: String = "TextView") = ControlTarget(
        label, ControlNode("0.1.$index", index, "android.widget.$widget", null, null), x, y, x + 100, y + 45
    )
    private val home = ControlScreen("demo", 1, listOf(target("Search", 0, 0, 0, "Button").copy(clickable = true)))
    private val find = target("Find", 2, 110, 0, "Button").copy(clickable = true)
    private fun form(field: String, empty: Boolean) = home.copy(targets = listOf(
        target(field, 1, 0, 0, "EditText").copy(editor = true, editable = empty), find
    ))
    private fun ControlScreen.withRows(title: String, other: String = "Other") = copy(targets = targets + listOf(
        target(other, 3, 0, 60), target("2:41", 4, 110, 60),
        target(title, 5, 0, 120), target("3:19", 6, 110, 120)
    ))

    @Test fun replaySearchToExactResult() {
        val timed = System.getenv("FREEDIVE_REPLAY_TIMING") == "1"
        val samples = mutableListOf<Long>()
        val warmups = if (timed) 5 else 0
        val repeats = if (timed) 10 else 1
        repeat(warmups + repeats) { pass ->
            for (title in titles) for (goal in goals(title)) {
                for (field in listOf("Search", "Song")) for (open in listOf(true, false)) {
                    val elapsed = measureNanoTime { replay(goal, title, field, open) }
                    if (timed && pass >= warmups) samples += elapsed
                }
            }
        }
        if (timed) {
            samples.sort()
            fun percentile(p: Int) = samples[(samples.size * p - 1) / 100]
            println("Synthetic JVM replay n=${samples.size} p50_ns=${percentile(50)} p95_ns=${percentile(95)}")
        }
    }

    private fun replay(goal: String, title: String, field: String, open: Boolean) {
        val steps = controlSteps(goal)
        assertEquals(goal, listOf(Search(title), ReadRow(title)), steps)
        assertFalse(goal, requireNotNull(steps).validSequence(model = true))
        val plan = ControlPlan(steps, model = false, quick = true, started = 10L)
        val empty = form(field, empty = true)
        val filled = form(field, empty = false)
        val result = filled.withRows(title)
        if (!open) {
            assertTrue(plan.prepareSearch(home))
            assertEquals(Tap("Search"), plan.current)
            assertEquals(Decision.DIRECT, home.decision(plan.current, plan.model, plan.quick))
            assertTrue(home.canContinue(plan.current, plan.steps[1], empty))
            plan.advance(home)
        }
        assertTrue(plan.prepareSearch(empty))
        assertEquals(Type(field, title), plan.current)
        val expected = if (field == "Search") Decision.DIRECT else Decision.REVIEW
        assertEquals(expected, empty.decision(plan.current, plan.model, plan.quick))
        plan.advance(empty) // assume review, if required, and exact field read-back succeeded
        val entry = plan.entries.single()
        assertEquals(title, entry.text)
        assertEquals(entry.target.copy(editable = false), result.targets.single { it.editor })
        assertTrue(plan.prepareSearch(filled))
        assertEquals(Tap("Find"), plan.current)
        assertEquals(Decision.DIRECT, filled.decision(plan.current, plan.model, plan.quick))
        assertEquals(LabelMatch.FOUND, result.match(WaitFor(title)))
        assertTrue(filled.canContinue(plan.current, plan.steps[plan.position + 1], result))
        plan.advance(filled)
        assertTrue(plan.last)
        assertEquals(ReadRow(title), plan.current)
        assertEquals(Decision.DIRECT, result.decision(plan.current, plan.model, plan.quick))
        assertEquals(listOf(title, "3:19"), result.readRow(title))
        assertTrue(plan.valid(10L + Session.LIFETIME_MS - 1))
        assertFalse(plan.valid(10L + Session.LIFETIME_MS))
    }

    @Test fun lookupCannotAuthorizeAnExtraActionOrDifferentRow() {
        for (title in titles) {
            assertNull(controlSteps("Search here for “$title” then read the row for “Other”"))
            for (goal in goals(title)) assertNull(goal, controlSteps("$goal → Tap Send"))
        }
        for (goal in goals("418392")) assertNull(goal, controlSteps(goal))
    }

    @Test fun neverContinueOnStaleOrAmbiguousResults() {
        val filled = form("Search", empty = false)
        for (title in titles) {
            val result = filled.withRows(title)
            val row = ReadRow(title)
            val duplicate = filled.withRows(title, title)
            val disabled = duplicate.targets.first { it.label == title }
            val hidden = result.targets.last().copy(available = false)
            for (bad in listOf(
                filled.withRows("Unrelated"), result.copy(windowId = 2), result.copy(packageName = "another"),
                duplicate, duplicate.copy(targets = duplicate.targets.map {
                    if (it == disabled) it.copy(available = false) else it
                }),
                result.copy(targets = result.targets.dropLast(1) + hidden),
                result.copy(targets = result.targets.dropLast(1) + hidden.copy(label = "418392", available = true))
            )) assertFalse(filled.canContinue(Tap("Find"), row, bad))
            val stale = filled.withRows(title, "Earlier")
            assertFalse(stale.canContinue(Tap("Find"), row, result))
        }
    }
}
