package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLabelsTest {
    private fun row(label: String, key: Int = 1) = ControlTarget(
        label, ControlNode("0.$key", key, "View", null, null), 0, 0, 300, 300
    )

    private fun item(target: ControlTarget) = AgentItem(1, target.label, target)

    @Test fun riskyWordsMatchWholeWordsAcrossLanguages() {
        for (label in listOf("Sign in", "Place order", "Unsubscribe", "Download", "Request money", "Save changes",
            "Like", "Mail", "Reply all", "Invite friends", "Enviar", "Supprimer", "Löschen", "删除", "送信",
            "PIN", "Card number", "Recovery email")) {
            assertTrue(label, label.riskyControl())
        }
        for (label in listOf("Settings", "Gallery", "Explore", "Weather", "Signal", "Booking", "Mailbox", "Likes",
            "Following", "Inbox", "Spinner", "Pinterest", "Sender")) {
            assertFalse(label, label.riskyControl())
        }
    }

    @Test fun aSafeActionLabelCannotChangeStateOrHideAChallenge() {
        for (label in listOf("Explore", "Next", "Albums", "Today")) assertTrue(label, label.safeActionLabel())
        for (label in listOf("", " ", "Start", "Add to list", "Turn on", "Delete", "Verify you are human",
            "Clear history", "保存")) {
            assertFalse(label, label.safeActionLabel())
        }
    }

    @Test fun mentionsUsesWordEdgesAndEscapesLabels() {
        assertTrue("Open Clock now".mentions("clock"))
        assertFalse("Open Clockwork".mentions("Clock"))
        assertFalse("Open Clock".mentions(" "))
        assertTrue("Learn C++ today".mentions("C++"))
        assertFalse("Learn CPP today".mentions("C++"))
        assertTrue("Open Wi-Fi now".mentions("Wi-Fi"))
        assertFalse("Open Wi-Finder".mentions("Wi-Fi"))
        assertTrue("Find (draft) notes".mentions("(draft)"))
    }

    @Test fun suppliesJoinsSplitSpeechButNotNeighbouringWords() {
        assertTrue("Search for Mr Beast".supplies("MrBeast"))
        assertTrue("Busca MrBeast".supplies("Mr Beast"))
        assertFalse("Search Mr Beastly".supplies("MrBeast"))
        assertFalse("Search for Mr".supplies("MrBeast"))
        assertTrue("打开时钟应用".supplies("时钟"))
        assertFalse("打开时间应用".supplies("时钟"))
        assertFalse("Open Clock".supplies(""))
        assertFalse("Open Clock".supplies("   "))
    }

    @Test fun flagsDescribeOnlyRealCapabilities() {
        assertEquals("read", item(row("Title")).flags())
        assertEquals("tap", item(row("Play").copy(clickable = true)).flags())
        val tab = row("Albums").copy(clickable = true, node = row("Albums").node.copy(className = "android.widget.TabView"))
        assertEquals("tap select", item(tab).flags())
        assertEquals("type", item(row("Song").copy(editor = true, editable = true, longClickable = true)).flags())
        assertEquals("tap on", item(row("Wi-Fi").copy(clickable = true, checked = true)).flags())
        assertEquals("tap off", item(row("Wi-Fi").copy(clickable = true, checked = false)).flags())
        assertEquals("hold drag", item(row("Card").copy(longClickable = true, draggable = true)).flags())
        val list = row("List").copy(scrollActions = linkedMapOf(ScrollDirection.UP to 1, ScrollDirection.DOWN to 2))
        assertEquals("scroll up/down", item(list).flags())
        assertEquals("canvas", item(row("Drawing canvas")).flags())
        assertEquals("read", item(row("Drawing canvas").copy(right = 120)).flags())
    }

    @Test fun evidenceRejectsTapOnlyEditorAndBorrowedLabels() {
        fun page(vararg targets: ControlTarget) = ControlScreen("dev.example", 1, targets.toList()).forAgent("Notes")
        assertTrue(page(row("Saved")).evidence("saved"))
        assertFalse(page(row("Saved").copy(clickable = true)).evidence("Saved"))
        assertTrue(page(row("Saved").copy(clickable = true, selected = true)).evidence("Saved"))
        assertFalse(page(row("Saved").copy(caption = row("Saved", 2).node)).evidence("Saved"))
        assertFalse(page(row("Saved").copy(editor = true, editable = true)).evidence("Saved"))
        assertFalse(page(row("Saved")).evidence("Save"))
        assertFalse(page(row("Saved"), row("saved", 2).copy(clickable = true)).evidence("Saved"))
    }

    @Test fun reasoningEffortIsOnlySentForKnownModelIds() {
        assertEquals("minimal", fastEffort("gpt-5"))
        assertEquals("minimal", fastEffort("gpt-5-nano-2025-08-07"))
        assertEquals("none", fastEffort("gpt-5.1"))
        assertEquals("none", fastEffort("gpt-5.4-mini-2026-03-01"))
        assertEquals("low", fastEffort("gpt-6.2-astra"))
        for (model in listOf("gpt-4o", "gpt-5-chat-latest", "GPT-5", "gpt-5-2025-8-7", "gpt-5 ", "models/gpt-5",
            "gpt-5-2025-08-07-2025-08-07", "")) {
            assertNull(model, fastEffort(model))
        }
    }

    @Test fun durationQuestionsKeepOnlyTheTitle() {
        for ((goal, title) in listOf(
            "How long does Blue Reef play?" to "Blue Reef",
            "Could you please tell me the duration of Sea Glass?" to "Sea Glass",
            "What's Tide's runtime" to "Tide",
            "¿Cuánto tiempo dura Marea?" to "Marea",
            "Quelle est la durée de Vague ?" to "Vague",
            "Wie lange läuft Welle?" to "Welle",
            "海浪这首歌多长？" to "海浪",
            "海浪の再生時間を教えてください" to "海浪"
        )) assertEquals(goal, title, contextualDurationTitle(goal))
        for (goal in listOf("", "Play Blue Reef", "How long is the drive home", "x".repeat(MAX_GOAL + 1))) {
            assertNull(goal.take(20), contextualDurationTitle(goal))
        }
    }

    @Test fun aReviewedQueryIsComparedByContentNotLength() {
        val node = row("Search").node
        val field = SearchField(node, "otters")
        assertEquals(field, SearchField(node, "otters"))
        assertEquals(field.hashCode(), SearchField(node, "otters").hashCode())
        assertNotEquals(field, SearchField(node, "ottirs"))
        assertNotEquals(field, SearchField(node.copy(path = "0.2"), "otters"))
        assertFalse(field.equals("otters"))
    }
}
