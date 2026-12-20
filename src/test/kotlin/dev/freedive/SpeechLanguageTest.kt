package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SpeechLanguageTest {
    @Test fun acceptsLanguageScriptRegionAndVariant() {
        assertEquals(SpeechLanguage.ENGLISH, SpeechLanguage.parse(" en-us "))
        assertEquals(SpeechLanguage.MANDARIN, SpeechLanguage.parse("ZH-cn"))
        assertEquals("es-419", SpeechLanguage.parse("es-419")?.tag)
        assertEquals("sr-Latn-RS", SpeechLanguage.parse("SR-latn-rs")?.tag)
        assertEquals("yue-Hant-HK", SpeechLanguage.parse("yue-Hant-HK")?.tag)
        assertEquals("ca-ES-valencia", SpeechLanguage.parse("ca-ES-valencia")?.tag)
        assertEquals("ar", SpeechLanguage.parse("ar")?.tag)
    }

    @Test fun rejectsPartialAndNonSpeechTagsInsteadOfFallingBackToDefault() {
        for (value in listOf(
            "", "fr_CA", "en-US-", "en-US now", "fr--CA", "en-💬", "fr-CA\u202E",
            "und", "mul", "zxx", "x-private", "fr-x-demo", "en-US-u-ca-japanese", "a".repeat(500)
        )) {
            assertNull(value, SpeechLanguage.parse(value))
        }
    }

    @Test fun filtersInstalledPacksByCodeAndNativeOrLocalizedName() {
        val choices = speechChoices(listOf("fr-CA", "fr-ca", "ja-JP", "en--US"), Locale.ENGLISH)
        assertEquals(2, choices.size)
        val french = choices.single { it.language.tag == "fr-CA" }
        assertTrue(french.matches("fr-ca"))
        assertTrue(french.matches("FRANÇAIS"))
        assertTrue(french.matches("French"))
        assertFalse(french.matches("Japanese"))
        assertTrue(choices.single { it.matches("ja-JP") }.matches("日本語"))
    }
}
