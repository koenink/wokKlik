package dev.freedive

import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test

class SuggestionTimingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    private data class Case(val id: String, val target: Destination?, val text: String, val exact: Boolean)

    private fun report(message: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$message\n") })
    }

    private fun state(): String {
        val pss = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss
        val thermal = if (Build.VERSION.SDK_INT >= 29) {
            instrumentation.targetContext.getSystemService(PowerManager::class.java)?.currentThermalStatus
        } else null
        return "pss_kb=$pss thermal=${thermal ?: "unavailable"}"
    }

    @Test fun commandSuggestions() {
        assumeTrue(arguments.getString("benchmark") == "true")
        report("api=${Build.VERSION.SDK_INT} model=${Build.MODEL} abi=${Build.SUPPORTED_ABIS.first()}")
        report("before ${state()}")

        // Resolve one request before loading the fixture or warming the parser.
        val request = "Take me to the camera"
        val start = SystemClock.elapsedRealtimeNanos()
        val parsed = ParsedRequest(request)
        val first = parsed.command ?: parsed.suggestCommand()
        val firstNs = SystemClock.elapsedRealtimeNanos() - start
        check(first == "Open Camera")
        report("first_ns=$firstNs")

        val fixture = instrumentation.context.assets.open("suggestions-heldout.tsv")
        val direct = setOf("launch", "polite-open", "zh-polite-open")
        val groups = fixture.bufferedReader().useLines { lines ->
            lines.drop(1).map { line ->
                val (id, family, expected, text) = line.split('\t')
                Case(id, if (expected == "-") null else Destination.valueOf(expected), text, family in direct)
            }.groupBy { it.id.take(2) }
        }
        check(groups.keys == setOf("en", "zh"))
        for ((language, cases) in groups) measure(language, cases)
        report("after ${state()}")
    }

    private fun measure(language: String, cases: List<Case>) {
        check(cases.size == 65 && cases.count { it.target != null } == 25 && cases.count { it.exact } == 5)
        val passes = 30
        val samples = LongArray(cases.size * passes)
        repeat(passes) {
            for (row in cases) {
                val parsed = ParsedRequest(row.text)
                if (parsed.command == null) parsed.suggestCommand()
            }
        }

        var exact = 0
        var suggested = 0
        for (index in samples.indices) {
            val row = cases[index % cases.size]
            val start = SystemClock.elapsedRealtimeNanos()
            val parsed = ParsedRequest(row.text)
            val command = parsed.command
            val suggestion = if (command == null) parsed.suggestCommand() else null
            samples[index] = SystemClock.elapsedRealtimeNanos() - start

            // Check every result outside the timed region, including all refusal rows.
            check(!row.exact || command is Command.Launch) { "Missed exact request ${row.id}" }
            if (command is Command.Launch) {
                check(command.destination == row.target) { "Unexpected launch on ${row.id}" }
                exact++
            } else if (suggestion != null) {
                check(row.target != null && suggestion == "Open ${row.target.title}") { "Bad suggestion on ${row.id}" }
                suggested++
            }
        }
        check(exact == 5 * passes && suggested == 20 * passes) { "Coverage changed for $language" }
        val sorted = samples.sortedArray()
        val p50 = sorted[(sorted.size - 1) / 2]
        val p95 = sorted[(sorted.size * 95 - 1) / 100]
        report("$language n=${samples.size} exact=$exact suggested=$suggested p50_ns=$p50 p95_ns=$p95")
        if (arguments.getString("raw") == "true") {
            samples.asList().chunked(cases.size).forEachIndexed { pass, values ->
                report("$language pass=${pass + 1} ns=${values.joinToString(",")}")
            }
        }
    }
}
