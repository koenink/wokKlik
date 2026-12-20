package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PracticeMarkTest {
    @Test fun marksOnlyNamedPracticeCardsOrSketches() {
        fun matches(mark: GuideMark, vararg requests: String) {
            for (text in requests) assertEquals(text, mark, practiceMark(text))
        }
        matches(GuideMark(InkShape.CIRCLE, "Tide"), "Circle Tide", "Can you circle TIDE?", "请圈出潮汐。", "圈出 Tide")
        matches(GuideMark(InkShape.POINT, "Reef"), "Point to Reef", "指向珊瑚礁", "请指向 Reef")
        matches(GuideMark(InkShape.UNDERLINE, "Tide"), "Underline Tide", "给潮汐画下划线")
        matches(GuideMark(InkShape.WAVE), "Draw a wave", "画一道波浪线")
        matches(GuideMark(InkShape.STAR), "Please draw a star.", "画一颗星星")
        matches(GuideMark(InkShape.HEART), "Draw a heart", "画爱心")
    }

    @Test fun refusesOtherLabelsReferencesAndExtraInstructions() {
        for (text in listOf("Circle Timer", "Underline Camera", "Point to Practice list", "圈出设置",
            "Circle it", "指向它", "Circle Tide or Reef", "给潮汐和珊瑚礁画下划线", "Don't circle Tide",
            "Circle Tide and open it", "指向潮汐然后打开相机", "Draw a wave on Reef", "画爱心再画星星",
            "Draw a star\n", "Circle Ti\u200Bde", "Circle\tTide", " ".repeat(120) + "圈出潮汐")) {
            assertNull(text, practiceMark(text))
        }
    }

    @Test fun drawingCannotCarryAnEarlierApprovalOrCreateAnOpenItTarget() {
        val session = Session()
        val screen = Screen(1, listOf(Item(1, "Tide"), Item(2, "Reef")))
        for (first in listOf("Where is Tide?", "Open Tide")) {
            session.preview(first, screen)
            assertNull(session.preview("Circle Tide", screen))
            assertFalse(session.hasPendingWork)
            assertNull(session.preview("Open it", screen))
        }
    }
}
