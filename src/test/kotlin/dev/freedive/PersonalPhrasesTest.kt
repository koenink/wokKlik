package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalPhrasesTest {
    @Test fun namesAcceptDifferentScriptsWithoutGuessingOrChangingTheirMeaning() {
        for (phrase in listOf("Ireki pantailaren ezarpenak", "ካሜራውን ክፈት", "ക്യാമറ തുറക്കൂ",
            "បើកកាមេរ៉ា", "ავიღოთ ფოტო", "Whakatuwheratia te kāmera", "चित्र दिखाना")) {
            assertEquals(phrase, phraseName("  $phrase "))
        }
        assertEquals("mōku", phraseName("mo\u0304ku"))
        assertEquals("Mōku!", phraseName("Mōku!"))
        assertEquals("x".repeat(96), phraseName("x".repeat(96)))
    }

    @Test fun builtInsHiddenCharactersAndBrokenNamesCannotBeSaved() {
        for (value in listOf("", "    ", "?", "1234", "a\nb", "x\u200by", "\u202eclick",
            "x".repeat(97), "Stop", "请停", "キャンセル", "Open camera", "打开计算器",
            "Abre la cámara", "Kamerayı aç", "Launch app Notebooks", "Type @example.org", "Timer 5 minutes")) {
            assertNull(value, phraseName(value))
        }
    }

    @Test fun aPhraseCannotRunDirectlyOrSurviveAnEdit() {
        val request = ParsedRequest("Ireki pantailaren ezarpenak")
        val screen = Screen(4, emptyList())
        val session = Session()
        val target = Destination.DISPLAY
        val preview = session.preview(request, screen, target)!!
        assertFalse(preview.canRunDirectly(request.command, false))
        assertNull(session.confirm(request.text + "!", screen))
        assertNull(session.confirm(request.text, screen))
        assertEquals(preview, session.preview(request, screen, target))
        assertEquals(preview, session.confirm(request.text, screen))
        assertNull(session.confirm(request.text, screen))
        assertNull(session.preview(ParsedRequest("Stop"), screen, target))
    }
}
