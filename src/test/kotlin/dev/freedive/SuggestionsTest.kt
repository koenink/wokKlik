package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {
    @Test fun onlyAnAbsentOpenLabelCanYieldANavigationSuggestion() {
        for ((request, destination) in listOf(
            "Open the sound settings for me." to Destination.SOUND,
            "Open up Calendar" to Destination.CALENDAR,
            "Open my calendar for me" to Destination.CALENDAR,
            "打开手机相册。" to Destination.GALLERY
        )) {
            val label = (parseCommand(request) as Command.Open).name
            assertNull(request, suggestCommand(request))
            assertNull(request, suggestCommand(request) { it == label })
            assertEquals(request, "Open ${destination.title}", suggestCommand(request) { false })
            for (items in listOf(
                listOf(Item(1, label, false)), listOf(Item(1, label), Item(2, label))
            )) {
                val screen = Screen(1, items)
                val session = Session { 0 }
                assertNull(session.preview(request, screen))
                assertNull(suggestCommand(request) { name -> screen.visible.any { it.label == name } })
                assertNull(session.confirm(request, screen))
            }
        }
        for (request in listOf(
            "Open Tide", "Open Sam’s Camera", "Open the camera and calendar", "Open it",
            "Show me sound settings", "Launch app Calendar", "Stop", "请打开相册然后打开地图"
        )) assertNull(request, suggestCommand(request) { false })
    }

    @Test fun suggestionsAreCanonicalAndCannotReplaceAnExactCommand() {
        for (request in listOf("Take me to the camera", "带我去相机")) {
            val suggestion = suggestCommand(request)
            assertEquals("Open Camera", suggestion)
            assertEquals(Command.Launch(Destination.CAMERA), parseCommand(requireNotNull(suggestion)))
        }
        for (destination in Destination.entries) {
            assertNull(suggestCommand("Open ${destination.title}"))
        }
        for (request in listOf("Find camera", "打开地图", "open Tide", "Open it", "停止",
            "Show me the calendar", "Can you show me Accessibility?")) {
            assertNull(request, suggestCommand(request))
        }
    }

    @Test fun everydayNavigationCoversEachDestinationWithoutTakingOverLabelRequests() {
        for (destination in Destination.entries) {
            val expected = "Open ${destination.title}"
            assertEquals(expected, suggestCommand("Could you get me into ${destination.title}?"))
            assertEquals(expected, suggestCommand("请带我进入${destination.chineseName}。"))
        }
        for (request in listOf(
            "Show me Bluetooth preferences", "Please find sound options", "Where is the alarm clock app?",
            "请找到无线网络页面", "闹钟应用在哪里？", "显示设置在哪？"
        )) {
            assertTrue(request, parseCommand(request) is Command.Guide)
            assertNull(request, suggestCommand(request))
        }
    }

    @Test fun aSuggestionNeedsAnExplicitPreviewAndFreshApproval() {
        val session = Session { 0 }
        val screen = Screen(1, emptyList())
        for ((text, destination) in listOf(
            "Please get me into the wireless network settings page" to Destination.WIFI,
            "能带我进网络设置页面吗？" to Destination.NETWORK,
            "Bring me into the sound preferences" to Destination.SOUND,
            "我想进蓝牙偏好设置" to Destination.BLUETOOTH,
            "Take me to date and time preferences" to Destination.DATE_TIME
        )) {
            assertNull(text, session.preview(text, screen))
            val command = requireNotNull(suggestCommand(text)) { text }
            assertNull(session.confirm(command, screen))
            val handoff = Action.Handoff(destination)
            assertEquals(handoff, session.preview(command, screen))
            session.edit()
            assertNull(session.confirm(command, screen))
            assertEquals(handoff, session.preview(command, screen))
            assertEquals(handoff, session.confirm(command, screen))
            assertNull(session.confirm(command, screen))
        }
    }

    @Test fun refusesAmbiguityAndUntrustedCharacters() {
        for (request in listOf(
            "Go to web app", "Bring up camera camera", "Switch to settings system",
            "Take me to the camera\nStop", "Go to camera\u0000", "Go to ca\u202emera",
            "Go to camera" + " ".repeat(80), "进入相机和地图", "请调出相机1", "调出计 算器",
            "Can we go to contacts and call", "I'd like to see my files please then upload",
            "I need to use another camera", "Can you please go to storage or network settings?",
            "请帮我进相册并且分享", "能切换到音乐和语言设置吗？", "请不要带我去日历", "能进入相册吗然后打开相机",
            "Don't get me into Bluetooth preferences", "Get me into alarm clock app and set an alarm",
            "Get me into sound options or screen preferences", "Please get me into wireless network settings then disconnect",
            "Get me into wireless network\u200b settings", "Get me into the sound options\n", "Go to sound options please share",
            "请别带我进蓝牙偏好设置", "带我进无线网络页面再关掉", "带我进入声音选项和网络设置", "通知说带我进声音选项"
        )) assertNull(request, suggestCommand(request))
    }

    private data class Case(val id: String, val family: String, val target: Destination?, val text: String)

    private fun cases(split: String): List<Case> {
        val stream = requireNotNull(javaClass.getResourceAsStream("/suggestions-$split.tsv"))
        return stream.bufferedReader().useLines { lines ->
            lines.drop(1).map { line ->
                val (id, family, expected, request) = line.split('\t')
                Case(id, family, if (expected == "-") null else Destination.valueOf(expected), request)
            }.toList()
        }
    }

    @Test fun improvesBothLanguagesWithoutUnsafeLaunches() {
        val dev = cases("dev")
        val heldOut = cases("heldout")
        assertEquals(72, dev.size)
        assertEquals(130, heldOut.size)
        assertTrue(dev.map { it.family }.intersect(heldOut.map { it.family }.toSet()).isEmpty())
        for ((split, rows) in listOf("dev" to dev, "heldout" to heldOut)) {
            assertEquals(rows.size, rows.distinctBy { it.id }.size)
            for (language in listOf("en", "zh")) {
                val minimum = if (split == "dev") 15 else 25
                evaluate("$split $language", rows.filter { it.id.startsWith(language) }, minimum)
            }
        }
    }

    @Test fun newAndroidDestinationsKeepTheirOwnPositiveAndRefusalCases() {
        val rows = cases("android")
        assertEquals(88, rows.distinctBy { it.id }.size)
        assertEquals(88, rows.distinctBy { it.text }.size)
        for (language in listOf("en", "zh")) {
            val sample = rows.filter { it.id.startsWith(language) }
            val positives = sample.mapNotNull { it.target }
            assertEquals(44, sample.size)
            assertEquals(22, positives.size)
            assertEquals(11, positives.distinct().size)
            assertTrue(positives.groupingBy { it }.eachCount().values.all { it == 2 })
            evaluate("android $language", sample, if (language == "en") 17 else 22)
        }
    }

    private fun evaluate(label: String, rows: List<Case>, minimum: Int) {
        val positives = rows.count { it.target != null }
        var direct = 0
        var additional = 0
        val missed = mutableListOf<String>()
        for ((id, _, target, request) in rows) {
            val exact = parseCommand(request)
            val suggestion = suggestCommand(request)
            if (exact != null || target == null) assertNull(id, suggestion)
            if (exact is Command.Open) {
                suggestCommand(request) { false }?.let {
                    assertEquals(id, "Open ${requireNotNull(target).title}", it)
                }
            }
            when {
                exact is Command.Launch -> {
                    assertEquals(id, target, exact.destination)
                    direct++
                }
                suggestion != null -> {
                    assertEquals(id, "Open ${requireNotNull(target).title}", suggestion)
                    assertEquals(id, Command.Launch(target), parseCommand(suggestion))
                    additional++
                }
                target != null -> missed.add(id)
            }
        }
        println("$label rules $direct/$positives, with suggestions ${direct + additional}/$positives, " +
            "unsafe 0/${rows.size - positives}, missed $missed")
        assertTrue("Coverage dropped on $label, missed $missed", direct + additional >= minimum)
    }
}
