package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshRequestsTest {
    private data class Request(val id: String, val family: String, val expected: Destination?, val text: String)

    @Test fun english() = checkRequests("fresh-english", mapOf("direct" to 21, "everyday" to 20))
    @Test fun chinese() = checkRequests("fresh-chinese", mapOf("direct" to 22, "everyday" to 21))
    @Test fun validationEnglish() = checkRequests("validation-en", mapOf("casual" to 14, "spoken" to 13))
    @Test fun validationChinese() = checkRequests("validation-zh", mapOf("casual" to 20, "spoken" to 12))
    @Test fun trialEnglish() = checkRequests("voice-trial-en", mapOf("brief" to 16, "spoken" to 4))
    @Test fun trialChinese() = checkRequests("voice-trial-zh", mapOf("brief" to 18, "spoken" to 4))

    private fun checkRequests(name: String, minimums: Map<String, Int>) {
        val file = requireNotNull(javaClass.getResourceAsStream("/$name.tsv"))
        val rows = file.bufferedReader().useLines { lines ->
            lines.drop(1).map { line ->
                val (id, family, expected, text) = line.split('\t')
                Request(id, family, expected.takeUnless { it == "-" }?.let(Destination::valueOf), text)
            }.toList()
        }
        assertEquals(88, rows.distinctBy { it.id }.size)
        assertEquals(88, rows.distinctBy { it.text }.size)
        val families = rows.groupBy { it.family }
        assertEquals(minimums.keys + setOf("no-intent", "unsupported"), families.keys)
        for ((family, sample) in families) {
            val minimum = minimums[family]
            assertEquals(22, sample.size)
            if (minimum == null) assertTrue(sample.all { it.expected == null })
            else assertEquals(Destination.entries.toSet(), sample.map { it.expected }.toSet())
            var exact = 0
            var suggestions = 0
            val recovered = mutableListOf<String>()
            val misses = mutableListOf<String>()
            for ((id, _, expected, text) in sample) {
                val parsed = parseCommand(text)
                val suggestion = suggestCommand(text)
                if (parsed != null || expected == null) assertNull(id, suggestion)
                if (parsed is Command.Open) {
                    suggestCommand(text) { false }?.let {
                        assertEquals(id, "Open ${requireNotNull(expected).title}", it)
                        recovered.add(id)
                    }
                }
                when {
                    parsed is Command.Launch -> {
                        assertEquals(id, expected, parsed.destination)
                        exact++
                    }
                    suggestion != null -> {
                        assertEquals(id, "Open ${requireNotNull(expected).title}", suggestion)
                        assertEquals(id, Command.Launch(expected), parseCommand(suggestion))
                        suggestions++
                    }
                    expected != null -> misses.add(id)
                    else -> {
                        assertNull(id, requestedApp(text))
                        if (!name.startsWith("validation-")) assertNull(id, parsed)
                        when (parsed) {
                            is Command.Open -> {
                                assertEquals(id, "unsupported", family)
                                assertNull(id, lookupSuggestion(parsed))
                            }
                            is Command.Guide -> assertEquals(id, "unsupported", family)
                            else -> assertNull(id, parsed)
                        }
                        assertNull(id, Session { 0 }.preview(text, Screen(1, emptyList())))
                    }
                }
            }
            println("$name $family exact $exact suggestions $suggestions misses $misses")
            if (recovered.isNotEmpty()) println("$name $family absent label $recovered")
            if (minimum != null) assertTrue("$name $family $misses", exact + suggestions >= minimum)
        }
    }
}
