package dev.freedive

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ControlTreeTest {
    private val node = ControlNode("0.2", 12, "Button", "song", null)
    private val song = ControlTarget("Song", node, 30, 40, 150, 110, clickable = true)
    private val field = song.copy(label = "Search", clickable = false, editor = true, editable = true)
    private fun screen(vararg rows: ControlTarget) = ControlScreen("example.player", 3, rows.toList())

    @Test fun framesExpireAndCannotFollowAChangedOrPrivateWindow() {
        val visible = screen(song).copy(visionSafe = true)
        val frame = ScreenFrame(visible, "test frame", 100)
        assertEquals("test frame", frame.forScreen(visible, 130))
        assertNull(frame.forScreen(visible, 99))
        assertNull(frame.forScreen(visible, 800))
        assertNull(frame.forScreen(visible.copy(windowId = 4), 140))
        assertNull(frame.forScreen(visible.copy(visionSafe = false), 140))
        assertNull(frame.forScreen(visible.copy(targets = listOf(field)), 140))
    }

    @Test fun matchWholeVisibleLabelsOnly() {
        val text = song.copy(label = "Café", clickable = false)
        val list = screen(song, text)
        assertEquals(song, list.resolve(ControlStep.Tap("song")))
        assertEquals(text, list.resolve(ControlStep.Point("CAFÉ")))
        assertNull(list.resolve(ControlStep.Tap("Café")))
        assertNull(list.resolve(ControlStep.Tap("Song", hold = true)))
        assertNull(list.resolve(ControlStep.Point("Caf")))
        assertNull(list.resolve(ControlStep.Tap("Song ")))
        assertNull(list.resolve(ControlStep.Open(Destination.CAMERA)))
        val hold = song.copy(longClickable = true)
        assertEquals(hold, screen(hold).resolve(ControlStep.Tap("SONG", hold = true)))
    }

    @Test fun rejectDuplicatesEvenWhenOnlyOneCanBeClicked() {
        val list = screen(song, song.copy(label = "song", available = false))
        assertNull(list.resolve(ControlStep.Tap("Song")))
        assertNull(list.resolve(ControlStep.Point("Song")))
        assertNull(screen(song.copy(available = false)).resolve(ControlStep.Tap("Song")))
        assertNull(screen(song.copy(available = false)).resolve(ControlStep.Point("Song")))
    }

    @Test fun coordinatesNeedOneCompleteNamedActionAtThatPoint() {
        val point = ControlStep.TapAt(30, 40)
        assertEquals(song, screen(song).resolve(point))
        assertNull(screen(song).resolve(ControlStep.TapAt(150, 40)))
        assertNull(screen(song).resolve(ControlStep.TapAt(30, 110)))
        assertNull(screen(song, song.copy(label = "Other")).resolve(point))
        assertNull(screen(song.copy(label = "")).resolve(point))
        assertNull(screen(song.copy(available = false)).resolve(point))
        assertNull(screen(song.copy(clickable = false)).resolve(point))
    }

    @Test fun placeholderOnlyCountsAsEmptyWhenAndroidAgrees() {
        assertTrue(emptyEditor(null, null, false))
        assertTrue(emptyEditor("", "Song", true))
        assertTrue(emptyEditor(StringBuilder("Song"), "Song", true))
        assertFalse(emptyEditor("Song", "Song", false))
        assertFalse(emptyEditor("Song", null, true))
        assertFalse(emptyEditor("Other", "Song", true))
        assertFalse(emptyEditor(" ", "Song", false))
    }

    @Test fun typingNeedsOneEmptyLabeledField() {
        val type = ControlStep.Type("Search", "晚风")
        val label = field.copy(editor = false, editable = false)
        assertEquals(field, screen(label, field).resolve(type))
        assertNull(screen(field, field.copy(editable = false)).resolve(type))
        assertNull(screen(field.copy(editable = false)).resolve(type))
        assertNull(screen(field).resolve(type.copy(text = "x".repeat(MAX_ENTRY + 1))))
        assertNull(screen(field).resolve(type.copy(text = "Hello\n")))
        assertNull(screen(field).resolve(type.copy(text = " ")))
        assertNull(screen(field).resolve(type.copy(text = "a\u202eb")))
    }

    @Test fun occupiedFieldsKeepOnlyStaticNamesForDuplicateChecks() {
        val label = controlName(null, "Search", "Golden Hour", null, editor = true)
        assertEquals("Search", label)
        assertEquals("Search", controlName(null, null, "Golden Hour", "Search", editor = true))
        val other = field.copy(node = node.copy(path = "0.3", source = 13), label = label.orEmpty(), editable = false)
        val both = screen(field, other)
        val step = ControlStep.Type("Search", "Sea Glass")
        assertEquals(Decision.MISSING, both.decision(step, model = false, quick = true))
        assertEquals(Decision.DIRECT, screen(field).decision(step, model = false, quick = true))
        assertTrue(both.shareableLabels().isEmpty())
        assertEquals(listOf(field), both.numberedTargets)
        assertNull(screen(other).resolve(ControlStep.Point("Search")))
    }

    @Test fun scrollOnlyWhenDirectionHasOneEligibleView() {
        val up = ControlStep.Scroll(ScrollDirection.UP)
        val page = song.copy(label = "", clickable = false, scrollActions = mapOf(ScrollDirection.UP to 5))
        assertEquals(page, screen(song, page).resolve(up))
        assertNull(screen(page).resolve(ControlStep.Scroll(ScrollDirection.DOWN)))
        assertNull(screen(page, page).resolve(up))
        assertNull(screen(page).resolve(ControlStep.Point("")))
    }

    @Test fun recheckTheWholeScreenAndStableViewIdentity() {
        val preview = screen(song)
        assertNotEquals(preview, preview.copy(windowId = 4))
        assertNotEquals(preview, preview.copy(packageName = "example.other"))
        for (changed in listOf(
            song.copy(label = "Reef"), song.copy(left = 29), song.copy(selected = true),
            song.copy(checked = true), song.copy(clickable = false), song.copy(available = false),
            song.copy(node = node.copy(path = "0.3")), song.copy(node = node.copy(source = 99)),
            song.copy(node = node.copy(viewId = "replace")), song.copy(node = node.copy(className = "Custom"))
        )) assertNotEquals(preview, screen(changed))
    }

    @Test fun refuseSensitiveFieldsEvenWhenTheViewOmitsItsPasswordFlag() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
            InputType.TYPE_TEXT_VARIATION_PHONETIC)) {
            assertTrue(privateInput(InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        }
        assertTrue(privateInput(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(privateInput(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_FILTER))
        assertFalse(privateInput(InputType.TYPE_CLASS_NUMBER))
        for (name in listOf("passwordEntry", "pin_input", "otp", "email", "verification_code", "cvv",
            "cardNumber", "token", "security_answer", "密码", "验证码", "private_key", "fullName", "home_address")) {
            assertTrue(name, privateControl(name))
        }
        for (name in listOf("Song", "Spin", "Search", "Search songs", "search_src_text", "เพลง", "搜索")) {
            assertFalse(name, privateControl(name))
        }
    }

    @Test fun screenDataHasBoundsAndNeverBecomesAnInstruction() {
        for (value in listOf("", "abc\n", "hi\u202e", "Reef\u200b", "Password", "104857", "a@test.example", "123 456",
            "a".repeat(MAX_LABEL + 1), "https://example.org")) assertNull(value, controlLabel(value))
        for (value in listOf("Save", "搜索", "Búsqueda", "हिन्दी", "찾기", "音楽", "Search songs", "A & B")) {
            assertEquals(value, controlLabel(value))
        }
    }

    @Test fun excludeTheAssistantAndSystemSurfaces() {
        for (pkg in listOf("android", "dev.freedive.control", "com.android.settings", "com.android.systemui",
            "com.google.android.permissioncontroller", "com.android.packageinstaller", "com.vendor.keyguard")) {
            assertFalse(pkg, controlApp(pkg, "dev.freedive.control"))
        }
        assertTrue(controlApp("example.notes", "dev.freedive.control"))
        assertTrue(controlApp("org.example.player", "dev.freedive.control"))
    }

    @Test fun conflictingButtonNamesPreventDispatch() {
        assertEquals("Search", controlName("Search", null, "search", null))
        assertThrows(IllegalArgumentException::class.java) {
            controlName("Search", null, "Send", null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            controlName("Search", null, null, "Delete")
        }
    }

    @Test fun editorHintsDoNotOverrideSensitiveOrConflictingNames() {
        fun search(description: String?, linked: String?) =
            controlName(null, "Search", description, linked, editor = true, empty = true)
        assertEquals("Search", search(null, "Search"))
        for (other in listOf("Password", "PIN", "Payment", "Send", "验证码", "a@example.org")) {
            assertThrows(IllegalArgumentException::class.java) { search(other, null) }
            assertThrows(IllegalArgumentException::class.java) { search(null, other) }
        }
        assertNull(controlName(null, null, "Private content", null, editor = true))
    }

    @Test fun recognizeAndroidAndPixelWidgetHostsWithoutSkippingOrdinaryContainers() {
        assertTrue(isWidgetHost("android.appwidget.AppWidgetHostView"))
        assertTrue(isWidgetHost(StringBuilder("com.android.launcher3.widget.LauncherAppWidgetHostView")))
        assertFalse(isWidgetHost("example.other.LauncherAppWidgetHostView"))
        assertFalse(isWidgetHost("android.widget.FrameLayout"))
        assertFalse(isWidgetHost(null))
    }

    @Test fun embeddedViewsFromAnotherPackageAreIsolatedOnlyOnTheDefaultHomeScreen() {
        val launcher = "example.home"
        val foreign = "example.forecast"
        val host = "android.appwidget.AppWidgetHostView"
        val view = "android.widget.FrameLayout"
        assertTrue(isAgentWidget(launcher, launcher, host) { false })
        assertFalse(isAgentWidget(launcher, launcher, view) { true })
        assertTrue(isAgentWidget(launcher, foreign, host) { true })
        assertTrue(isAgentWidget(launcher, foreign, view) { true })
        assertFalse(isAgentWidget(launcher, foreign, view) { false })
        assertFalse(isAgentWidget(launcher, foreign, host) { false })
        assertFalse(isAgentWidget(launcher, null, view) { true })
        assertFalse(isAgentWidget(launcher, "", view) { true })
    }

    @Test fun homeWidgetsDoNotHideNearbyShortcutsOrPermitCoveredControls() {
        val widget = ControlNode("0.1", 1, null, null, null).opaqueRegion(0, 20, 300, 180)
        val covered = song.copy(label = "Covered")
        val camera = song.copy(label = "Camera", node = node.copy(path = "0.3", source = 13), top = 180, bottom = 300)
        val home = screen(*listOf(widget, covered, camera).outsideRegions(listOf(widget)).toTypedArray())
        val page = home.forAgent("Home")
        assertEquals(listOf("Camera"), page.items.map { it.label })
        assertEquals(camera, home.resolve(ControlStep.Point("Camera")))
        assertNull(home.resolve(ControlStep.Tap("Covered")))
        val point = checkNotNull(page.item(1))
        assertEquals(page, page.beforePoint(home, point))
        val moved = widget.copy(bottom = 181)
        val changed = screen(*listOf(moved, covered, camera).outsideRegions(listOf(moved)).toTypedArray())
        assertNull(page.beforePoint(changed, point))
        assertFalse(page.stableTarget(changed, camera))
    }

    @Test fun aMaskedTabKeepsItsContentsAndResourceNameOutOfTheScreen() {
        val item = node.copy(viewId = "example:id/tab_voicemail")
        assertTrue(privateControl("Voicemail"))
        assertTrue(item.canMaskNavigationId())
        for (id in listOf("tab_email", "tab_userEmail", "field_myemail", "tab_account_password",
            "tab_voicemail_password", "tab_mypassword", "nav_apitoken", "tab_otp")) {
            assertFalse(id, item.copy(viewId = id).canMaskNavigationId())
        }
        val region = item.opaqueRegion(0, 0, 200, 125)
        assertNull(region.node.viewId)
        assertNull(region.node.className)
        val peer = song.copy(label = "Albums", left = 210, right = 290)
        val visible = listOf(region, song, peer).outsideRegions(listOf(region))
        assertEquals(listOf("Albums"), screen(*visible.toTypedArray()).forAgent("Songs").items.map { it.label })
    }

    @Test fun opaqueWidgetsBlockAmbiguousCaptionsAndOverlappingInkWithoutBecomingTargets() {
        val widget = ControlNode("0.3", 13, "android.appwidget.AppWidgetHostView", null, null)
            .opaqueRegion(120, 70, 230, 185)
        val title = song.copy(clickable = false)
        assertNull(controlCaption(listOf(title, widget)))
        val canvas = ControlTarget("Canvas", node.copy(path = "1"), 0, 0, 360, 500)
        val page = screen(widget, canvas)
        assertEquals(listOf(canvas), page.numberedTargets)
        assertEquals(listOf(canvas), page.forAgent("Sketch").items.map { it.target })
        assertNull(page.resolve(ControlStep.TapAt(140, 80)))
        assertFalse(page.clearCanvas(canvas))
        assertTrue(screen(widget.copy(top = 500, bottom = 600), canvas).clearCanvas(canvas))
    }

    @Test fun onlyAnUnambiguousCaptionCanNameAButton() {
        val name = song.copy(label = "Search", clickable = false)
        val send = name.copy(label = "Send")
        assertEquals(name, controlCaption(listOf(name)))
        for (other in listOf(send, name, name.copy(label = "Details"), name.copy(label = ""))) {
            assertNull(controlCaption(listOf(name, other)))
        }
        assertNull(controlCaption(listOf(name.copy(checked = false))))
        assertNull(controlCaption(listOf(name.copy(available = false))))
    }

    @Test fun aTitleAndTrackCountRemainReadableWithoutGrantingEitherButtonAccess() {
        val title = song.copy(label = "Weekend", clickable = false)
        val subtitle = song.copy(label = "3 tracks · 10 min", clickable = false)
        val rows = listOf(title, subtitle)
        assertNull(controlCaption(rows))
        assertEquals(title, screen(title, subtitle).resolve(ControlStep.Point("Weekend")))
        assertNull(screen(title, subtitle).resolve(ControlStep.Tap("Weekend")))
    }
}
