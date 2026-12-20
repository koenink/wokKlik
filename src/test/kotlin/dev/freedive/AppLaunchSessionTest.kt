package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AppLaunchSessionTest {
    private val target = LaunchableApp("Notebooks", "example.notes",
        "example.notes.NotebookActivity", 1, 10, 10101)
    private val command = "Launch app Notebooks"
    private val screen = Screen(0, listOf(Item(1, "Tide")))
    private var time = 0L
    private val session = Session { time }

    @Test fun onlyOneExactApprovalForAnApp() {
        assertNull(session.preview(command, screen))
        assertNull(session.previewApp("Launch app Camera", screen, target))
        assertNull(session.previewApp("Launch app Notebooks then open settings", screen, target))
        assertEquals(LaunchApp(target), session.previewApp(command, screen, target))
        assertEquals(LaunchApp(target), session.confirm(command, screen))
        assertNull(session.confirm(command, screen))
    }

    @Test fun aNewScreenEditOrTimeoutInvalidatesApproval() {
        session.previewApp(command, screen, target)
        assertNull(session.confirm(command, screen.copy(revision = 1)))
        session.previewApp(command, screen, target)
        session.edit()
        assertNull(session.confirm(command, screen))
        session.previewApp(command, screen, target)
        assertNull(session.confirm("启动应用 Notebooks", screen))
        session.previewApp(command, screen, target)
        time += Session.LIFETIME_MS
        assertNull(session.confirm(command, screen))
        assertFalse(session.hasPendingWork)
    }

    @Test fun noFallbackToAnUnrelatedSettingsPage() {
        for (text in listOf("Launch app settings", "Launch app settings\n", "Launch app Tide",
            "Launch \u001capp settings", "\u001fLaunch app settings")) {
            session.preview("Open camera", screen)
            assertNull(session.preview(text, screen))
            assertFalse(session.hasPendingWork)
        }
        assertEquals(Action.Handoff(Destination.APPS), session.preview("Open app settings", screen))
    }
}
