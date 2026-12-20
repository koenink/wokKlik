package dev.freedive

import android.content.Context
import java.text.Normalizer

private val phraseCharacters = Regex("""[\p{L}\p{M}\p{N} '’.,!?¿¡؟。，！？।-]+""")
private val letter = Regex("""\p{L}""")

private fun phraseKey(value: String) = if (value.length in 1..96) {
    Normalizer.normalize(value.trim(' '), Normalizer.Form.NFC)
} else null

// Use the same spelling for saving and lookup. Preserve case and punctuation.
internal fun phraseName(value: String): String? {
    val name = phraseKey(value) ?: return null
    if (!phraseCharacters.matches(name) || !letter.containsMatchIn(name)) return null
    if (isAppRequest(name) || isMapRequest(name) || parseCommand(name) != null) return null
    if (suggestCommand(name) { false } != null) return null
    return name
}

internal class PersonalPhrases(context: Context) {
    private val saved = context.getSharedPreferences("personal_phrases", Context.MODE_PRIVATE)

    operator fun get(value: String): Destination? {
        val key = phraseKey(value) ?: return null
        val name = saved.getString(key, null) ?: return null
        // A built-in command added after the phrase was saved still wins.
        if (phraseName(key) == null) return null
        return Destination.entries.firstOrNull { it.name == name }
    }

    val entries get() = saved.all.keys.sorted().map { it to get(it) }

    fun add(value: String, destination: Destination): Boolean {
        val key = phraseName(value) ?: return false
        if (saved.contains(key)) return false
        saved.edit().putString(key, destination.name).apply()
        return true
    }

    fun forget(name: String) {
        saved.edit().remove(name).apply()
    }
}
