package dev.freedive

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlNodeTest {
    @Test fun aPhotoTimestampIsOmittedWithoutHidingTheImage() {
        val image = AccessibilityNodeInfo().apply { className = "android.widget.ImageView" }
        fun isMetadata(description: String): Boolean {
            image.contentDescription = description
            return image.hasOnlyImageTimestamp(listOf(description))
        }
        val label = "Photo taken on Dec 19, 2026 4:37:44 AM"
        assertNull(controlLabel(label))
        assertTrue(isMetadata(label))
        assertFalse(isMetadata("3829"))
        assertFalse(isMetadata("Sample marker 19, 2026 4:37:44 AM"))
        assertFalse(isMetadata("6239 $label"))
        assertFalse(isMetadata("Passcode $label"))
        image.text = "4192"
        assertFalse(isMetadata(label))
    }

    @Test fun embeddedHomeViewsAreOpaqueButOnlyForAnAgentInTheSameWindow() {
        val widget = AccessibilityNodeInfo().apply {
            className = "android.widget.FrameLayout"
            packageName = "example.forecast"
            text = "Widget contents"
            isVisibleToUser = true
            setBoundsInScreen(Rect(40, 50, 220, 320))
        }
        fun inspect(home: Boolean = true, agent: Boolean = true, window: Int = widget.windowId): ControlScreen {
            val scan = ControlScan("example.launcher", window, mutableListOf(widget), fresh = true, agent = agent) { home }
            scan.visit(widget, "0.1", Rect(0, 0, 600, 1200), true)
            return scan.screen()
        }
        val home = inspect()
        assertFalse(home.visionSafe)
        assertTrue(home.forAgent("Home").items.isEmpty())
        val region = home.targets.single()
        assertFalse(region.available)
        assertEquals("", region.label)
        assertEquals(40, region.left)
        assertEquals(320, region.bottom)
        assertThrows(IllegalArgumentException::class.java) { inspect(home = false) }
        assertThrows(IllegalArgumentException::class.java) { inspect(agent = false) }
        assertThrows(IllegalArgumentException::class.java) { inspect(window = widget.windowId + 1) }
        widget.isPassword = true
        assertThrows(IllegalArgumentException::class.java) { inspect() }
    }

    @Test fun refreshedButtonMustStillHaveOneName() {
        val node = AccessibilityNodeInfo().apply {
            text = "Search"
            contentDescription = "Search"
        }
        assertEquals("Search", node.controlName(editor = false, empty = false, associated = null))
        node.contentDescription = "Send"
        assertThrows(IllegalArgumentException::class.java) {
            node.controlName(editor = false, empty = false, associated = null)
        }
    }

    @Test fun anEditorCannotHideAPrivateLabelBehindItsHint() {
        val node = AccessibilityNodeInfo().apply {
            isEditable = true
            hintText = "Search"
            text = "Search"
            isShowingHintText = true
        }
        val empty = emptyEditor(node.text, node.hintText, node.isShowingHintText)
        assertEquals("Search", node.controlName(editor = true, empty = empty, associated = "Search"))
        assertThrows(IllegalArgumentException::class.java) {
            node.controlName(editor = true, empty = empty, associated = "Password")
        }
        node.contentDescription = "Verification code"
        assertThrows(IllegalArgumentException::class.java) {
            node.controlName(editor = true, empty = empty, associated = "Search")
        }
    }

    @Test fun editedContentNeverBecomesALabel() {
        val node = AccessibilityNodeInfo().apply {
            isEditable = true
            text = "Sea Glass"
            contentDescription = "Sea Glass"
        }
        val empty = emptyEditor(node.text, node.hintText, node.isShowingHintText)
        assertNull(node.controlName(editor = true, empty = empty, associated = null))
        node.hintText = "Search"
        assertEquals("Search", node.controlName(editor = true, empty = empty, associated = null))
    }
}
