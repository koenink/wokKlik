package dev.freedive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickRunPolicyTest {
    private val screen = Screen(1, listOf(Item(1, "Tide")))

    private fun direct(text: String, busy: Boolean = false): Boolean {
        val request = ParsedRequest(text)
        val action = Session().preview(request, screen) ?: return false
        return action.canRunDirectly(request.command, busy)
    }

    @Test fun onlyExactLocalTasksAndDataFreeHandoffsRun() {
        assertTrue(direct("Open Tide"))
        assertTrue(direct("打开相机"))
        assertTrue(direct("Open Wi-Fi settings"))
        assertTrue(direct("Timer 3 minutes"))
        assertFalse(direct("Timer 3 minutes", busy = true))
        assertFalse(direct("Search maps for Tide Park"))
        assertFalse(direct("Open calendar on 2027-02-01"))
        assertFalse(direct("Don't open Camera"))
        assertFalse(direct("Open Camera then call someone"))
        assertFalse(direct("Take me to the camera"))
        assertFalse(direct("Where is Tide?"))
        assertFalse(Action.Open(screen.visible.first()).canRunDirectly(Command.FollowUp, false))
    }
}
