package dev.freedive

import java.util.IllformedLocaleException
import java.util.Locale

@JvmInline
value class SpeechLanguage private constructor(val tag: String?) {
    companion object {
        val DEVICE = SpeechLanguage(null)
        val ENGLISH = SpeechLanguage("en-US")
        val MANDARIN = SpeechLanguage("zh-CN")

        fun parse(value: String): SpeechLanguage? {
            val code = value.trim()
            if (code.length !in 2..63 || '_' in code) return null
            // Locale.forLanguageTag silently discards malformed suffixes.
            val locale = try {
                Locale.Builder().setLanguageTag(code).build()
            } catch (_: IllformedLocaleException) {
                return null
            }
            if (locale.language.length !in 2..3 || locale.hasExtensions()) return null
            if (locale.language in listOf("und", "zxx", "mul", "mis")) return null
            return SpeechLanguage(locale.toLanguageTag())
        }
    }
}

internal data class SpeechChoice(
    val language: SpeechLanguage,
    val nativeName: String,
    val localName: String
) {
    fun matches(query: String): Boolean =
        language.tag.orEmpty().contains(query, ignoreCase = true) ||
            nativeName.contains(query, ignoreCase = true) || localName.contains(query, ignoreCase = true)
}

internal fun speechChoices(tags: List<String>, displayLocale: Locale): List<SpeechChoice> =
    tags.mapNotNull(SpeechLanguage::parse).distinct().map { language ->
        val locale = Locale.forLanguageTag(requireNotNull(language.tag))
        SpeechChoice(language, locale.getDisplayName(locale), locale.getDisplayName(displayLocale))
    }.sortedBy { it.localName }
