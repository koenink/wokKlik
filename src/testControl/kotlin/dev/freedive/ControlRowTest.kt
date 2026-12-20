package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ControlRowTest {
    private fun cell(path: String, label: String, left: Int, right: Int, top: Int = 40, bottom: Int = 60) =
        ControlTarget(label, ControlNode(path, path.hashCode(), "android.widget.TextView", null, null),
            left, top, right, bottom)

    private val number = cell("0.1.3", "02", 0, 20)
    private val song = cell("0.1.4", "Sea Glass", 20, 260, 32, 68)
    private val duration = cell("0.1.5", "4:08", 260, 300)
    private fun screen(vararg cells: ControlTarget) = ControlScreen("example.music", 9, cells.toList())

    @Test fun aDurationQuestionOnlyReadsTheNamedVisibleRow() {
        val question = ControlStep.ReadRow("Sea Glass", durationOnly = true)
        for (text in listOf(
            "How long is Sea Glass?", "What's the duration of “Sea Glass”?",
            "Could you tell me how long Sea Glass is?", "“Sea Glass”的时长是多少？",
            "¿Cuánto dura Sea Glass?", "Combien de temps dure «Sea Glass» ?",
            "Wie lange dauert Sea Glass?", "「Sea Glass」は何分ですか？"
        )) {
            assertEquals(text, listOf(question), controlSteps(text))
            assertFalse(text, validPlannerInput(text, listOf("Sea Glass", "Search")))
            assertFalse(text, validPlannerInput(text, emptyList()))
        }
        assertFalse(listOf(question).validSequence(model = true))
        assertNull(controlSteps("How long is Sea Glass then tap Find"))
        assertNull(controlSteps("Search here for Sea Glass then how long is Sea Glass?"))
        assertNull(controlSteps("How long is “Password”?"))
        assertNull(controlSteps("How long is “418392”?"))
        assertNull(screen(number, song, duration).rowAnswer(question))
        assertEquals("1:23:45", screen(song, duration.copy(label = "Duration: 1:23:45")).rowAnswer(question))
        assertEquals("02 · Sea Glass · 4:08", screen(number, song, duration).rowAnswer(question.copy(durationOnly = false)))
        for (page in listOf(
            screen(number, song), screen(song, duration.copy(label = "3:91")),
            screen(number.copy(label = "3:26"), song, duration),
            screen(song, duration.copy(top = 90, bottom = 120)),
            screen(song, duration.copy(clickable = true)), screen(song, duration.copy(available = false)),
            screen(number, song, duration, cell("0.2.1", "SEA GLASS", 0, 110, 80, 100))
        )) assertNull(page.rowAnswer(question))
    }

    @Test fun aClockShapeIsNotByItselfEvidenceOfDuration() {
        val title = "Studio Handoff"
        val anchor = cell("0.1.4", title, 20, 260, 32, 68)
        val question = ControlStep.ReadRow(title, durationOnly = true)
        fun row(vararg fields: String): ControlScreen = screen(anchor, *fields.mapIndexed { i, field ->
            cell("0.1.${5 + i}", field, 260 + 90 * i, 350 + 90 * i)
        }.toTypedArray())
        for (fields in listOf(
            listOf("Preview", "0:48"), listOf("Offset", "1:15"), listOf("Ends", "11:20"),
            listOf("4:08"), listOf("Expires: 3:09"), listOf("Playback position", "2:26"),
            listOf("Duration: 4:08", "Duration: 2:15"),
            listOf("Duration: 4:08", "2:15"),
            listOf("Duration", "Preview: 1:08", "4:08"),
            listOf("Preview: 1:08", "Duration", "4:08"),
            listOf("Duration: 4:08–5:01")
        )) assertNull(fields.toString(), row(*fields.toTypedArray()).rowAnswer(question))

        for (role in listOf("Duration", "Duración")) {
            val beforeTitle = number.copy(label = role)
            assertNull(role, screen(beforeTitle, anchor, duration).rowAnswer(question))
            assertNull(role, screen(beforeTitle.copy(label = "$role: 11:20"), anchor, duration).rowAnswer(question))
        }
        val bareAlbumShape = screen(number, anchor, duration)
        assertNull(bareAlbumShape.rowAnswer(question))
        assertEquals("02 · Studio Handoff · 4:08", bareAlbumShape.rowAnswer(question.copy(durationOnly = false)))
        assertEquals("4:08", row("Duration: 4:08", "Preview: 0:47").rowAnswer(question))
        assertEquals("4:08", row("Duración", "4:08").rowAnswer(question))
        assertEquals("4:08", row("Durée\u202F:\u00A04:08").rowAnswer(question))
        assertEquals("4:08", row("时长：4:08").rowAnswer(question))
    }

    @Test fun readsOnlyTheRequestedTrackEvenWhenAndroidFlattensTheList() {
        val tracks = screen(
            cell("0.1.1", "Golden Hour", 20, 260, 0, 26), cell("0.1.2", "3:42", 260, 300, 2, 24),
            number, song, duration,
            cell("0.1.6", "03", 0, 20, 78, 98), cell("0.1.7", "Last Ferry", 20, 260, 72, 104)
        )
        val expected = listOf("02", "Sea Glass", "4:08")
        for (label in listOf("02", "SEA GLASS", "4:08")) assertEquals(expected, tracks.readRow(label))
        assertNull(tracks.readRow("Glass"))
        assertNull(tracks.readRow("Sea Glass "))
    }

    @Test fun usesOnlyImmediateSiblingsAndOrdersByVisiblePosition() {
        val other = cell("0.10.6", "Separate", 300, 370)
        val nested = cell("0.1.4.0", "Nested", 300, 380)
        val labels = screen(cell("0.1.1", "4:08", 150, 210), cell("0.1.2", "海浪", 10, 140), other, nested)
        assertEquals(listOf("海浪", "4:08"), labels.readRow("海浪"))
        assertNull(labels.readRow("Separate"))
        assertNull(labels.readRow("Nested"))
        assertNull(screen(song).readRow("Sea Glass"))
        assertNull(screen(song, other).readRow("Sea Glass"))
    }

    @Test fun neverChoosesBetweenMatchingLabels() {
        val duplicate = cell("0.2.1", "sea glass", 0, 130, 75, 98)
        for (copy in listOf(duplicate, duplicate.copy(available = false), duplicate.copy(editor = true))) {
            assertNull(screen(number, song, duration, copy).readRow("Sea Glass"))
        }
    }

    @Test fun unclearGeometryOrMissingSiblingsStopTheRead() {
        for (value in listOf(
            duration.copy(left = 259), duration.copy(left = 300), duration.copy(top = 58, bottom = 78),
            duration.copy(top = 65, bottom = 130), duration.copy(left = 610, right = 650),
            duration.copy(node = duration.node.copy(path = "0.1.7"))
        )) assertNull(screen(number, song, value).readRow("Sea Glass"))
    }

    @Test fun aPartialPrivateOrInteractiveCellCannotBecomeARowAnswer() {
        for (value in listOf(
            duration.copy(available = false), duration.copy(label = ""), duration.copy(editor = true),
            duration.copy(editable = true), duration.copy(clickable = true), duration.copy(longClickable = true),
            duration.copy(checked = false), duration.copy(caption = song.node),
            duration.copy(node = duration.node.copy(className = "android.view.View")),
            duration.copy(label = "Password"), duration.copy(label = "418392"), duration.copy(label = "a@example.org")
        )) {
            val tracks = screen(number, song, value)
            assertNull(tracks.readRow("Sea Glass"))
            assertNull(tracks.readRow(value.label))
        }
        assertNull(screen(number, song.copy(label = "24"), duration).readRow("02"))
    }
}
