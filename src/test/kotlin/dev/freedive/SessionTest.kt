package dev.freedive

import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    private val session = Session()
    private val tide = Item(1, "Tide")
    private val screen = Screen(0, listOf(tide, Item(2, "Reef")))
    private val command = "Open Tide"

    @Test fun previewReusesTheParsedTaskAndBindsApprovalToTheOriginalText() {
        val text = "  Search maps for Tide Park! "
        val request = ParsedRequest(text)
        val task = (request.command as Command.Launch).destination
        val preview = session.preview(request, screen) as Action.Handoff
        assertSame(task, preview.destination)
        assertNull(request.suggestCommand())
        assertNull(session.confirm("Search maps for Tide Park", screen))
        assertNull(session.confirm(text, screen))
        assertEquals(preview, session.preview(ParsedRequest(text), screen))
        assertEquals(preview, session.confirm(text, screen))
        assertNull(session.confirm(text, screen))
    }

    @Test fun switchingToAFallbackOrStopRevokesApproval() {
        val fallback = ParsedRequest("Take me to the camera")
        session.preview(command, screen)
        assertNull(session.preview(fallback, screen))
        val suggestion = requireNotNull(fallback.suggestCommand())
        assertEquals("Open Camera", suggestion)
        assertFalse(session.hasPendingWork)
        assertNull(session.confirm(command, screen))
        assertNull(session.confirm(suggestion, screen))

        assertEquals(Action.Handoff(Destination.CAMERA), session.preview(ParsedRequest(suggestion), screen))
        val stop = ParsedRequest("请取消")
        assertNull(session.preview(stop, screen))
        assertEquals(Command.Stop, stop.command)
        assertNull(stop.suggestCommand())
        assertNull(session.confirm(suggestion, screen))
    }

    @Test fun bothHintsAndPreviewsExpireWithoutWaitingForUiCallbacks() {
        var now = 50L
        val timed = Session { now }
        timed.preview("find Tide", screen)
        now += Session.LIFETIME_MS
        assertNull(timed.preview("Open it", screen))
        timed.preview(command, screen)
        now += Session.LIFETIME_MS
        assertNull(timed.confirm(command, screen))
        assertFalse(timed.hasPendingWork)
        timed.preview(command, screen)
        now += Session.LIFETIME_MS - 1
        assertEquals(Action.Open(tide), timed.confirm(command, screen))
    }

    @Test fun timerAndMapNeedOneUnchangedApproval() {
        val timer = "Set a timer for 5 minutes"
        val maps = "Search maps for Tide Park"
        assertEquals(Action.Timer(300), session.preview(timer, screen))
        assertNull(session.confirm("Set a timer for 6 minutes", screen))
        assertNull(session.confirm(timer, screen))
        assertEquals(Action.Timer(300), session.preview("倒计时5分钟", screen))
        assertEquals(Action.Timer(300), session.confirm("倒计时5分钟", screen))
        assertNull(session.confirm("倒计时5分钟", screen))
        val expected = Action.Handoff(MapSearch("Tide Park"))
        assertEquals(expected, session.preview(maps, screen))
        assertNull(session.confirm(maps, screen.copy(revision = 1)))
        session.preview(maps, screen)
        session.edit()
        assertNull(session.confirm(maps, screen))
    }

    @Test fun onlyPendingWorkNeedsAPauseMessage() {
        assertFalse(session.hasPendingWork)
        session.preview("find Tide", screen)
        assertTrue(session.hasPendingWork)
        session.cancel()
        assertFalse(session.hasPendingWork)
        val handoff = "open Wi-Fi settings"
        session.preview(handoff, screen)
        assertTrue(session.hasPendingWork)
        assertEquals(Action.Handoff(Destination.WIFI), session.confirm(handoff, screen))
        assertFalse(session.hasPendingWork)
        assertNull(session.confirm(handoff, screen))
    }

    @Test fun uniqueTargetAndSingleUse() {
        assertNull(session.confirm(command, screen))
        assertEquals(Action.Open(tide), session.preview(command, screen))
        assertEquals(Action.Open(tide), session.confirm(command, screen))
        assertNull(session.confirm(command, screen))
    }

    @Test fun noGuessing() {
        for (text in listOf("", "open", "delete Tide", "do not open Tide", "open Ti", "open Tide then send")) {
            assertNull(session.preview(text, screen))
        }
        for (items in listOf(
            listOf(tide, Item(3, "TIDE")),
            listOf(tide.copy(enabled = false)),
            listOf(tide, Item(1, "Other"))
        )) assertNull(session.preview(command, Screen(0, items)))
    }

    @Test fun staleApprovalIsConsumed() {
        for (changed in listOf(
            screen.copy(revision = 2),
            screen.copy(visible = screen.visible.reversed()),
            Screen(0, listOf(Item(4, "Tide"))),
            Screen(0, emptyList())
        )) {
            session.preview(command, screen)
            assertNull(session.confirm(command, changed))
            assertNull(session.confirm(command, screen))
        }
    }

    @Test fun editCancelAndFailedPreviewInvalidateApproval() {
        session.preview(command, screen)
        assertNull(session.confirm("Open Reef", screen))
        session.preview(command, screen)
        session.cancel()
        assertNull(session.confirm(command, screen))
        session.preview(command, screen)
        session.preview("send", screen)
        assertNull(session.confirm(command, screen))
    }

    @Test fun wifiRequiresFreshApproval() {
        val wifi = " open Wi-Fi settings "
        assertEquals(Action.Handoff(Destination.WIFI), session.preview(wifi, screen))
        assertNull(session.confirm(wifi, screen.copy(revision = 1)))
        session.preview(wifi, screen)
        assertEquals(Action.Handoff(Destination.WIFI), session.confirm(wifi, screen))
    }

    @Test fun demoAliasesNeedOneCurrentTarget() {
        for ((alias, item) in listOf("潮汐" to tide, "珊瑚礁" to Item(2, "Reef"))) {
            val guide = "${alias}在哪里？"
            val open = "打开${alias}"
            assertEquals(Action.Point(item), session.preview(guide, screen))
            assertEquals(Action.Open(item), session.preview("打开它", screen))
            assertEquals(Action.Open(item), session.confirm("打开它", screen))
            assertEquals(Action.Open(item), session.preview(open, screen))
            assertEquals(Action.Open(item), session.confirm(open, screen))

            for (items in listOf(emptyList(), listOf(item, item.copy(id = 3)))) {
                val changed = Screen(1, items)
                assertNull(session.preview(guide, changed))
                assertNull(session.preview("打开它", changed))
                assertNull(session.preview(open, changed))
            }
        }
    }

    @Test fun politeFollowUpNeedsFreshGuidanceAndOneMatchingConfirmation() {
        val guide = "请问潮汐在哪里？"
        val followUp = "Can you open it?"
        assertNull(session.preview(followUp, screen))
        assertEquals(Action.Point(tide), session.preview(guide, screen))
        assertNull(session.preview("请打开它", screen.copy(revision = 1)))
        assertEquals(Action.Point(tide), session.preview(guide, screen))
        assertEquals(Action.Open(tide), session.preview(followUp, screen))
        assertNull(session.confirm("Open it", screen))
        assertNull(session.confirm(followUp, screen))
        assertEquals(Action.Point(tide), session.preview("Please find Tide", screen))
        assertEquals(Action.Open(tide), session.preview("请打开它", screen))
        assertEquals(Action.Open(tide), session.confirm("请打开它", screen))
        assertNull(session.confirm("请打开它", screen))
        assertNull(session.preview("Please open Tide", Screen(1, listOf(tide, Item(2, "TIDE")))))
    }

    @Test fun guidanceNeverAuthorizesAnAction() {
        assertEquals(Action.Point(tide), session.preview("Where is Tide?", screen))
        assertNull(session.confirm("Where is Tide?", screen))
        assertNull(session.preview("open it", screen))
        session.preview("find Tide", screen)
        session.edit()
        assertEquals(Action.Open(tide), session.preview("open it", screen))
        assertEquals(Action.Open(tide), session.confirm("open it", screen))
        assertNull(session.confirm("open it", screen))
    }

    @Test fun aDraftCanPointButCannotSupplyApprovalOrAHint() {
        session.preview(command, screen)
        assertEquals(tide, session.draft("打开潮汐", screen))
        assertFalse(session.hasPendingWork)
        assertNull(session.confirm(command, screen))
        assertEquals(screen.visible[1], session.draft("Where is Reef?", screen))
        assertNull(session.preview("Open it", screen))
        assertNull(session.draft("Open Ti", screen))
        assertNull(session.draft("Find Tide", Screen(0, listOf(tide, Item(3, "TIDE")))))
        assertNull(session.draft("Find Tide", Screen(0, listOf(tide.copy(enabled = false)))))
        assertNull(session.draft("Launch app Tide", screen))
    }

    @Test fun typingAFollowUpOneKeyAtATimePreservesOnlyTheSubmittedHint() {
        val guide = "Where is Tide?"
        for (followUp in listOf("Open it", "Open that!", "Can you open it?", "Could you open it",
            "Please open it", "请打开它", "打开这个")) {
            session.preview(guide, screen)
            for (n in guide.length downTo 0) session.draft(guide.take(n), screen)
            for (n in 1..followUp.length) session.draft(followUp.take(n), screen)
            assertEquals(followUp, Action.Open(tide), session.preview(followUp, screen))
            assertEquals(Action.Open(tide), session.confirm(followUp, screen))
            assertNull(session.confirm(followUp, screen))
        }
    }

    @Test fun conflictingOrInvalidInputRetiresTheHintEvenWhenErased() {
        for (draft in listOf("Where is Reef", "Where is Monday", "打开珊瑚礁", "Open camera",
            "Stop", "Launch app Maps", "12 + 9", "Open it\n", " ".repeat(121), null)) {
            session.preview("Find Tide", screen)
            session.draft(draft, screen)
            assertFalse(draft, session.hasPendingWork)
            session.draft("", screen)
            assertNull(session.preview("Open it", screen))
        }
    }

    @Test fun phoneticCompositionOnlyAppliesToAnUncommittedSuffix() {
        session.preview("Find Tide", screen)
        session.draft("dakai", screen, composingFrom = 0)
        session.draft("打开", screen)
        session.draft("打开ta", screen, composingFrom = 2)
        session.draft("打开它", screen)
        assertEquals(Action.Open(tide), session.preview("打开它", screen))
        for ((text, start) in listOf("dakai" to -1, "Where is Monday" to 9, "打开Reef" to 2,
            "stop" to 0, "cancel" to 0, "Monday" to 0, "打开Monday" to 2, "请stop" to 1)) {
            session.preview("Find Tide", screen)
            session.draft(text, screen, composingFrom = start)
            assertNull(session.preview("Open it", screen))
        }
        session.preview("Find Tide", screen)
        for ((text, start) in listOf("Qing'da" to 0, "请dakai" to 1, "请打kai" to 2,
            "请打开zhe" to 3, "请打开这ge" to 4)) {
            session.draft(text, screen, composingFrom = start)
            assertTrue(text, session.hasPendingWork)
        }
        assertEquals(Action.Open(tide), session.preview("请打开这个", screen))
    }

    @Test fun editingDoesNotExtendTheHintDeadline() {
        var now = 0L
        val timed = Session { now }
        timed.preview("Find Tide", screen)
        now = Session.LIFETIME_MS - 1
        timed.draft("Open i", screen)
        now++
        assertNull(timed.preview("Open it", screen))
        timed.preview("Find Tide", screen)
        timed.draft("Open it", screen.copy(revision = 1))
        assertNull(timed.preview("Open it", screen))
    }

    @Test fun stopChangeOrInterveningCommandClearsTheHint() {
        session.preview("find Reef", screen)
        assertNull(session.preview("open it", screen.copy(revision = 1)))
        session.preview("find Tide", screen)
        session.cancel()
        assertNull(session.preview("open it", screen))
        session.preview("find Tide", screen)
        session.preview("打开相机", screen)
        assertNull(session.preview("打开它", screen))
        assertNull(session.confirm("打开相机", screen))
    }

    @Test fun newInputRevokesHandoffEvenIfRestored() {
        session.preview("打开相机", screen)
        session.edit()
        assertNull(session.confirm("打开相机", screen))
    }
}
