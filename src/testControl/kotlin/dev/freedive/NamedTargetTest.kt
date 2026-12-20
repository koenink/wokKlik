package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamedTargetTest {
    private fun tab(name: String, i: Int, selected: Boolean = false) = ControlTarget(
        name, ControlNode("0.2.$i", i, "android.widget.FrameLayout", "demo:id/tab_menu_$name".lowercase().replace(' ', '_'), null),
        i * 100, 500, (i + 1) * 100, 600, clickable = !selected, selected = selected
    )

    private fun screen(vararg rows: ControlTarget) = ControlScreen("demo.app", 4, rows.toList()).forAgent("Clock")

    private val timer = tab("Timer", 1, selected = true)
    private val alarm = tab("Alarm", 2)
    private val stopwatch = tab("Stopwatch", 3)

    @Test fun appResolutionAcceptsActualLauncherLabelsAndRefusesAmbiguity() {
        val app = LaunchableApp("Été+", "example.reader", "Start", 2, 8, 45)
        assertEquals(app, listOf(app).uniqueApp("été+"))
        assertNull(listOf(app).uniqueApp("Été"))
        assertNull(listOf(app, app.copy(packageName = "another.reader")).uniqueApp("Été+"))
    }

    @Test fun pointingUsesTheWholeDrawerAndRejectsAmbiguousOrUnavailableIcons() {
        val icon = tab("Marigold", 68).copy(longClickable = true)
        val rows = (0..67).map { tab("Orchid $it", it).copy(longClickable = true) }
        val labels = setOf("Orchid 66", "Marigold")
        val page = ControlScreen("launcher", 4, rows + icon)
        assertEquals(icon, page.launcherIcon("marigold", labels))
        assertNull(page.launcherIcon("Mary", labels))
        assertNull(page.copy(targets = listOf(icon)).launcherIcon("Marigold", labels))
        assertNull(page.copy(targets = page.targets + tab("Marigold", 69)).launcherIcon("Marigold", labels))
        assertNull(page.copy(targets = rows + icon.copy(available = false)).launcherIcon("Marigold", labels))
        assertNull(page.copy(needsUser = true).launcherIcon("Marigold", labels))
    }

    @Test fun aDrawerListMustContainSeveralKnownIconsAndNoQuery() {
        val list = ControlTarget("", ControlNode("0.2", 10, "List", null, null), 0, 0, 500, 900,
            scrollActions = mapOf(ScrollDirection.DOWN to 1))
        val page = ControlScreen("launcher", 1, listOf(list, tab("Lily", 0).copy(longClickable = true),
            tab("Rose", 1).copy(longClickable = true)))
        val apps = setOf("Lily", "Rose")
        assertEquals(list, page.launcherList(apps))
        assertNull(page.launcherList(setOf("Lily")))
        assertNull(page.copy(editorSizes = listOf(1)).launcherList(apps))
        val outer = list.copy(node = list.node.copy(path = "0"))
        assertNull(page.copy(targets = page.targets + outer).launcherList(apps))
    }

    @Test fun minimalRealtimeReasoningDependsOnlyOnProviderAndModel() {
        val provider = ModelProvider.OPENAI
        assertTrue(minimalRealtimeReasoning(provider, "gpt-realtime-2"))
        assertTrue(minimalRealtimeReasoning(provider, "gpt-realtime-2.1"))
        assertTrue(minimalRealtimeReasoning(provider, "gpt-realtime-2-2026-01-09"))
        assertFalse(minimalRealtimeReasoning(provider, "gpt-realtime"))
        assertFalse(minimalRealtimeReasoning(ModelProvider.CUSTOM, "gpt-realtime-2"))
    }

    @Test fun preparedRepliesAreOnlyForTheOriginalGoalWithoutScreenContext() {
        val step = PreparedStep("Blue Sky then the forecast")
        val turn = AgentTurn("Blue Sky then the forecast", null, emptyList(), emptyList())
        assertEquals(turn, step.turn)
        val modelReply = PlannerResult(action = AgentAction.Open("Blue Sky", "Forecast"))
        step.result = modelReply
        for (other in listOf(
            turn.copy(goal = "Blue Sky then the forecast tomorrow"),
            turn.copy(goal = turn.goal.lowercase()),
            turn.copy(screen = screen(timer)),
            turn.copy(image = "an image"),
            turn.copy(applications = listOf("Blue Sky")),
            turn.copy(history = listOf("Opened Blue Sky")),
            turn.copy(feedback = "Retry"),
            turn.copy(checkNumber = true),
            turn.copy(progressed = true),
            turn.copy(standalone = true)
        )) assertNull(step.take(other))
        assertEquals(modelReply, step.take(turn))
        assertNull(step.take(turn))
    }

    @Test fun aPreparedTurnCanReturnAnyModelDecisionWithoutLocallyPredictingAnAction() {
        for ((goal, action) in listOf(
            "an analogy for gravity" to AgentAction.Answer("Imagine a curved path."),
            "那是什么" to AgentAction.Inspect,
            "Open Clock then show me the timer" to AgentAction.Blocked
        )) {
            val step = PreparedStep(goal)
            assertNull(step.result)
            step.result = PlannerResult(action = action)
            assertEquals(action, step.take(AgentTurn(goal, null, emptyList(), emptyList()))?.action)
        }
    }

    @Test fun cancellingSpeechDiscardsEvenALateReply() {
        val step = PreparedStep("Open Clock then show me the timer")
        val state = ListeningState(null, prepared = step)
        state.cancel()
        step.result = PlannerResult(action = AgentAction.Open("Clock", "timer"))
        assertNull(step.take(step.turn))
    }

    @Test fun theModelSuppliesTheOperationAndBothLabelsMustMatch() {
        val other = screen(timer, tab("Daily Forecast", 2)).source.forAgent("Blue Sky")
        val goal = "En Blue Sky, Daily Forecast por favor"
        assertEquals(AgentAction.Tap(2, true), other.namedTarget(goal, "Daily Forecast"))
        assertEquals(AgentAction.Point(2), other.namedTarget(goal, "Daily Forecast", point = true))
        assertNull(other.namedTarget(goal, "Timer"))
        assertNull(other.namedTarget("Open Daily Forecast", "Daily Forecast"))
    }

    @Test fun pointingPrefersAControlOverItsCaptionAndNeverTaps() {
        val caption = timer.copy(node = timer.node.copy(className = "android.widget.TextView", viewId = null))
        val ui = screen(caption, timer, alarm)
        val goal = "Where is the timer in Clock"
        assertEquals(AgentAction.Point(2), ui.namedTarget(goal, "Timer", point = true))
        assertNull(screen(caption).namedTarget(goal, "Timer", point = true))
        assertNull(ui.namedTarget(goal, "Alarm", point = true))
    }

    @Test fun anUnfinishedTabBarCannotAuthorizeATap() {
        val goal = "Show me the Alarm tab in Clock"
        val loading = screen(timer, alarm, stopwatch.copy(available = false))
        assertTrue(loading.hasLoadingTabs("Alarm"))
        assertFalse(loading.hasLoadingTabs("Weather"))
        assertNull(loading.namedTarget(goal, "Alarm"))
        val ready = screen(timer, alarm, stopwatch)
        assertFalse(ready.hasLoadingTabs("Alarm"))
        assertTrue(loading.hasLoadingTabs())
        val row = checkNotNull(ready.item(2))
        assertTrue(ready.awaitingTabLayout(loading.source, row))
        val reported = ready.copy(source = ready.source.copy(tabRows = listOf(ready.source.targets.map { it.node })))
        assertTrue(reported.awaitingTabLayout(loading.source, row))
        assertNull(reported.afterLayout(ready.source, row))
        assertNull(ready.afterLayout(loading.source, row))
        assertFalse(ready.awaitingTabLayout(loading.source.copy(windowId = 2), row))
        assertFalse(ready.awaitingTabLayout(screen(timer, alarm.copy(available = false), stopwatch).source, row))
        assertFalse(ready.awaitingTabLayout(screen(timer, tab("Other", 2), stopwatch.copy(available = false)).source, row))
        assertEquals(AgentAction.Tap(2, true), ready.namedTarget(goal, "Alarm"))
    }

    @Test fun onlyACompleteSelectionRowCanDisambiguateAnActivityNoun() {
        val goal = "Show me my past activity"
        val first = tab("Home", 1, selected = true)
        val next = tab("Previous", 2)
        fun decision(id: String, title: String = next.label, complete: Boolean = true): Decision {
            val destination = next.copy(label = title, node = next.node.copy(viewId = "demo:id/$id"))
            val group = if (complete) listOf(first.node, destination.node) else listOf(destination.node)
            val ui = screen(first, destination).source.copy(tabRows = listOf(group))
            val item = checkNotNull(ui.forAgent("Library").item(2))
            return item.tapDecision(goal, screen = ui)
        }
        assertEquals(Decision.DIRECT, decision("tab_call_history"))
        assertEquals(Decision.DIRECT, decision("nav_purchase_overview"))
        assertEquals(Decision.MANUAL, decision("tab_call_history", complete = false))
        assertEquals(Decision.MANUAL, decision("tab_call_history", "Call"))
        for (id in listOf("tab_call", "tab_call_now", "tab_send", "tab_place_order", "tab_delete_history",
            "tab_delete_call_history", "button_call_history")) {
            assertEquals(id, Decision.MANUAL, decision(id))
        }
    }

    @Test fun aVerifiedTabCanMoveWithAnIdleSearchFieldDuringLaunch() {
        val field = ControlTarget("Search", ControlNode("0.1", 9, "EditText", null, null),
            0, 10, 480, 70, editor = true, editable = true)
        val tabs = listOf(tab("Library", 1, selected = true), tab("Albums", 2))
        val source = ControlScreen("example.gallery", 3, tabs + field,
            editorSizes = listOf(0), tabRows = listOf(tabs.map { it.node }))
        fun shifted(screen: ControlScreen) = screen.copy(targets = screen.targets.map {
            it.copy(top = it.top + 20, bottom = it.bottom + 20)
        })
        fun follow(start: ControlScreen, end: ControlScreen): AgentScreen? {
            val page = start.forAgent("Gallery")
            return page.afterLayout(end, page.items.single { it.target.node == tabs.last().node })
        }
        assertEquals(shifted(source).forAgent("Gallery"), follow(source, shifted(source)))
        val caption = ControlTarget("Albums", ControlNode("0.2.2.0", 7, "TextView", null, null), 104, 508, 192, 590)
        val repeated = source.copy(targets = source.targets + caption)
        assertEquals(shifted(repeated).forAgent("Gallery"), follow(repeated, shifted(repeated)))
        val relabeled = source.copy(targets = listOf(tabs.first(), tabs.last().copy(clickAction = "Open"), field))
        assertNull(follow(source, shifted(relabeled)))
        for (unsafe in listOf(
            source.copy(tabRows = emptyList()),
            source.copy(editorSizes = listOf(3)),
            source.copy(targets = source.targets + caption.copy(clickable = true)),
            source.copy(targets = tabs + field.copy(editorFocused = true)),
            source.copy(targets = tabs + field.copy(editable = false))
        )) {
            assertNull(follow(source, shifted(unsafe)))
            assertNull(follow(unsafe, shifted(unsafe)))
        }
    }

    @Test fun aHeadingCannotReplaceASelectedTabOnTheSecondRead() {
        val goal = "Show me the Timer tab in Clock"
        val before = screen(timer, alarm, stopwatch)
        val heading = timer.copy(selected = false, node = timer.node.copy(className = "android.widget.TextView", viewId = null))
        assertTrue(before.sameNamedSelection(before, goal, "Timer"))
        assertFalse(screen(heading, alarm, stopwatch).sameNamedSelection(before, goal, "Timer"))
        assertFalse(screen(timer.copy(node = timer.node.copy(uniqueId = "other")), alarm).sameNamedSelection(before, goal, "Timer"))
        assertFalse(before.source.copy(windowId = 8).forAgent("Clock").sameNamedSelection(before, goal, "Timer"))
    }

    @Test fun aNavigationIdAloneDoesNotAuthorizeTapping() {
        val goal = "Open Clock then select Alarm"
        assertNull(screen(alarm).namedTarget(goal, "Alarm"))
        assertNull(screen(alarm, stopwatch).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm, stopwatch.copy(selected = true)).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(node = alarm.node.copy(path = "0.1.2"))).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(node = alarm.node.copy(viewId = "demo:id/tab_start"))).namedTarget(goal, "Alarm"))
        val buttons = listOf(timer, alarm).map { it.copy(node = it.node.copy(className = "android.widget.Button")) }
        assertNull(screen(*buttons.toTypedArray()).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(checked = false)).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, alarm.copy(longClickable = true)).namedTarget(goal, "Alarm"))
        assertNull(screen(timer, tab("Buy", 2)).namedTarget("Open Clock then show Buy", "Buy"))
    }

    @Test fun ambiguousMissingOrSensitiveTargetsNeverResolve() {
        for (goal in listOf("Open Clock then show Alarm", "Where is Alarm in Clock?")) {
            assertNull(screen(timer, alarm, alarm.copy(available = false)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm, tab("ALARM", 3)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm.copy(editor = true)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm.copy(available = false)).namedTarget(goal, "Alarm"))
            assertNull(screen(timer, alarm, tab("Verify you are human", 3)).namedTarget(goal, "Alarm"))
            val fillers = List(AGENT_MAX_ITEMS) { tab("Item", it + 3).copy(clickable = false) }
            assertNull(screen(timer, alarm, *fillers.toTypedArray(), tab("Alarm", 90)).namedTarget(goal, "Alarm"))
        }
    }
}
