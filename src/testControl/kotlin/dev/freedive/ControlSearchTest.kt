package dev.freedive

import dev.freedive.ControlStep.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlSearchTest {
    private fun node(id: Int, label: String) = ControlTarget(
        label, ControlNode("0.$id", id, null, null, null), 0, id * 100, 250, id * 100 + 90, clickable = true
    )
    private val start = node(1, "Search")
    private val song = node(2, "Song").copy(editor = true, editable = true, clickable = false)
    private val find = node(3, "Find")
    private val request = Search("Sea Glass")
    private fun screen(vararg controls: ControlTarget) = ControlScreen("test", 1, controls.toList())

    @Test fun aSearchBindsOnlyToTheVisibleForm() {
        val home = screen(start)
        val form = screen(song, find)
        val plan = ControlPlan(listOf(request), model = false, quick = true, started = 10L)
        assertTrue(plan.prepareSearch(home))
        assertEquals(listOf(Tap("Search"), request), plan.steps)
        assertFalse(home.canContinue(plan.current, request, screen(start, find)))
        assertTrue(home.canContinue(plan.current, request, form))
        plan.advance(home)
        assertTrue(plan.prepareSearch(form))
        assertEquals(listOf(Tap("Search"), Type("Song", "Sea Glass"), Tap("Find")), plan.steps)
        assertEquals(Decision.REVIEW, form.decision(plan.current, false, true))
        assertEquals(10L, plan.started)
        plan.advance(form)
        assertEquals("Sea Glass", plan.entries.single().text)
        assertTrue(plan.last)
    }

    @Test fun doNotGuessAtAFormOrLoopBackToTheOpener() {
        val occupied = song.copy(editable = false)
        val other = song.copy(node = song.node.copy(path = "0.5"), label = "Artist")
        for (page in listOf(
            screen(find), screen(song), screen(occupied, find), screen(song, other, find),
            screen(song, find, start), screen(song.copy(label = "Password"), find),
            screen(song, find.copy(available = false)), screen(start.copy(checked = false)),
            screen(start, start.copy(available = false)), screen(song, node(3, "Send"))
        )) assertNull(page.searchSteps(request, canOpen = true))
        assertNull(screen(start).searchSteps(request, canOpen = false))
        assertNull(screen(start).searchSteps(Search("418392"), canOpen = true))
        assertEquals(listOf(Type("Song", "Sea Glass"), Tap("Find")),
            screen(song, find).searchSteps(request, canOpen = true))
    }

    @Test fun generatedSearchNeverRebindsAfterTyping() {
        val form = screen(song, find)
        val filled = song.copy(editable = false)
        for (steps in listOf(listOf(request), listOf(request, ReadRow(request.text)))) {
            val plan = ControlPlan(steps, model = false, quick = true, started = 10L)
            assertTrue(plan.prepareSearch(form))
            plan.advance(form)
            assertEquals(Tap("Find"), plan.current)
            assertTrue(plan.prepareSearch(screen(filled, find)))
            for (changed in listOf(
                screen(filled, find.copy(node = find.node.copy(source = 77))),
                screen(filled, find.copy(top = find.top + 1)),
                screen(filled, find.copy(checked = false)),
                screen(filled, find, start),
                screen(filled, song.copy(node = song.node.copy(source = 88)), find),
                screen(filled.copy(node = song.node.copy(source = 88)), find)
            )) assertFalse(plan.prepareSearch(changed))
            if (!plan.last) assertFalse(plan.prepareSearch(screen(filled, find, node(4, request.text))))
        }
    }

    @Test fun onlyAnExactLocalLookupCanFinishWithItsOwnRow() {
        val expected = listOf(request, ReadRow(request.text))
        assertFalse(expected.validSequence(model = true))
        for (text in listOf(
            "Look up “Sea Glass” in this app", "Can you look up Sea Glass here?",
            "Could you please look up Sea Glass in this app for me?",
            "Search this app for Sea Glass and read its row", "Search here for Sea Glass then read its row?",
            "Search here for “Sea Glass” then read the row for “Sea Glass”",
            "在此应用搜索“Sea Glass”然后读取所在行", "Busca “Sea Glass” en esta app luego lee su fila",
            "Cherche dans cette appli “Sea Glass” puis lis sa ligne",
            "Suche in dieser App nach “Sea Glass” dann lies die Zeile",
            "このアプリで「Sea Glass」を検索して、次にその行を読んで", "このアプリでSea Glass を検索、次にその行を読んで"
        )) {
            assertEquals(text, expected, controlSteps(text))
            assertFalse(text, validPlannerInput(text, listOf("Search", "Find")))
            assertFalse(text, validPlannerInput(text, emptyList()))
        }
        for (text in listOf(
            "Read its row", "Look up Sea Glass for me in this app",
            "Look up “418392” here", "Look up “Password” in this app", "Look up " + "x".repeat(97) + " here",
            "Search here for Sea Glass then read the row for Weekend",
            "Search here for Sea Glass then read its row then tap Find",
            "Tap Search then search here for Sea Glass then read its row",
            "Tap Find then read its row", "Search here for Sea Glass then read its row twice"
        )) assertNull(text, controlSteps(text))
    }

    @Test fun aWebSearchIsOneUserRequestAndCannotComeFromTheModel() {
        val web = Open(WebSearch(SearchSite.GOOGLE, "Sea Glass"))
        val video = Open(WebSearch(SearchSite.YOUTUBE, "Sea Glass"))
        for ((request, step) in listOf(
            "Search Sea Glass" to web, "Google Sea Glass" to web, "Look up Sea Glass" to web,
            "Could you search for Sea Glass?" to web, "Search the web for Sea Glass" to web,
            "搜索Sea Glass" to web, "在 YouTube 上搜索 Sea Glass" to video,
            "Find Sea Glass on YouTube" to video, "open youtube and search for Sea Glass" to video,
            "search YouTube for Sea Glass" to video
        )) {
            assertEquals(request, listOf(step), controlSteps(request))
            assertFalse(request, validPlannerInput(request, listOf("Search")))
            assertEquals(PlannerError.INVALID_REPLY, PlannerResult(listOf(step)).checkedFor("Open camera", emptyList()).error)
        }
    }

    @Test fun aSearchCannotBeInferredFromAFieldOrASecondInstruction() {
        for (text in listOf(
            "Search", "Search for", "Don't google cats", "Search my messages for boats",
            "Search here", "search this app", "Search for boats then tap Buy", "Search for boats and send it",
            "Search my email", "Google my password", "Search for 489276", "Google boats cancel",
            "Google boats stop", "Search for boats\u202E", "Look up tide pools here and send them",
            "搜索小猫然后点击购买", "Search for cats on Spotify", "Open Google and search for dogs then scroll"
        )) assertNull(text, controlSteps(text))
    }

    @Test fun standaloneSearchAndRowCommandsStayLocal() {
        for (text in listOf("Search this app for “Sea Glass”", "Search here for Sea Glass",
            "在此应用搜索“Sea Glass”", "Busca “Sea Glass” en esta app", "Cherche dans cette appli “Sea Glass”",
            "Suche in dieser App nach “Sea Glass”", "このアプリで「Sea Glass」を検索")) {
            assertEquals(text, listOf(request), controlSteps(text))
            assertFalse(text, validPlannerInput(text, listOf("Search")))
            assertNull(controlSteps("Tap Search then $text"))
        }
        for (text in listOf("Read the row for Sea Glass", "Read row with “Sea Glass”", "读取“Sea Glass”所在行",
            "Lee la fila de “Sea Glass”", "Lis la ligne de “Sea Glass”", "Lies die Zeile für “Sea Glass”",
            "「Sea Glass」の行を読んで")) {
            assertEquals(text, listOf(ReadRow("Sea Glass")), controlSteps(text))
            assertFalse(text, validPlannerInput(text, listOf("Song")))
        }
        assertNull(controlSteps("Search this app for Sea Glass then tap Send"))
        assertNull(controlSteps("Read row for Song then tap Find"))
    }
}
