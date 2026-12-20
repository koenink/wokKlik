package dev.freedive

import dev.freedive.Destination.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EverydaySuggestionsTest {
    private fun suggests(target: Destination, vararg texts: String) {
        val command = "Open ${target.title}"
        val screen = Screen(1, emptyList())
        for (text in texts) {
            assertNull(text, parseCommand(text))
            assertEquals(text, command, suggestCommand(text))
            val session = Session { 0 }
            assertNull(text, session.preview(text, screen))
            assertNull(text, session.confirm(command, screen))
            assertFalse(Action.Handoff(target).canRunDirectly(parseCommand(text), false))
            assertEquals(Action.Handoff(target), session.preview(command, screen))
            assertEquals(Action.Handoff(target), session.confirm(command, screen))
            assertNull(session.confirm(command, screen))
        }
    }

    @Test fun questionsIdentifyASettingsPage() {
        suggests(WIFI, "Where can I find my Wi-Fi settings?", "请问从哪儿能找到无线网络设置页面？")
        suggests(DISPLAY, "Where are my display options?", "手机的屏幕显示设置在哪儿？")
        suggests(SOUND, "Which settings page has the sound options?", "声音设置的入口在哪里呀？")
        suggests(LANGUAGE, "How do I get to the language settings?", "在哪里可以找到系统语言设置？")
        suggests(APPS, "Show the list of apps in Android settings", "请带我去设置里能看到所有应用的那一页")
        suggests(NETWORK, "Can you show me the Network and Internet page on my phone?",
            "Pull up the section of Settings that says Network & Internet")
    }

    @Test fun casualPhrasingAndConsistentClarificationsNeedReview() {
        suggests(SETTINGS, "Go straight to my phone settings now", "能带我到手机的系统设置去吗？")
        suggests(CAMERA, "I'd like to have a look at the camera app", "Start my camera app, please")
        suggests(CALCULATOR, "Could I get a calculator open?", "I need my calculator open, please")
        suggests(CALENDAR, "Pop open the calendar", "我想瞅一眼日历，麻烦你调出来吧")
        suggests(ALARMS, "Bring up my alarm list in the Clock app", "帮我调出时钟里的闹钟列表吧")
        suggests(BROWSER, "Fire up my default browser", "Could we launch a web browser?", "我要进入手机里的浏览器")
        suggests(GALLERY, "Get the gallery app up for me", "我想翻翻照片，帮我调出相册吧")
        suggests(MAPS, "Take me to my maps app, I mean Maps.", "我想看眼地图，能帮我调出地图软件吗？")
        suggests(STORAGE, "Head directly to storage settings, please.", "我想看看存储设置，带我过去吧")
    }

    @Test fun refuseEditsWrongPagesConflictsAndLiteralLabels() {
        for (request in listOf(
            "Start Bluetooth", "Pop open Wi-Fi", "I need battery saver open", "Fire up my music", "Start an alarm clock",
            "Get Wi-Fi up now", "Where can I find the camera in Settings?", "Where are my private photos?",
            "Which settings page has my Wi-Fi password?", "Where can I find the display page or sound settings?",
            "How do I get to battery settings?", "Start my camera app and take a photo", "Please don't start Maps",
            "The notification says start the camera app", "Fire up my browser, I mean my music player",
            "Take me to storage settings, I mean clear storage", "Go straight to my calendar, cancel",
            "帮我打开蓝牙就好", "请把省电模式打开就行", "我想看眼日历，带我去相册吧", "我要删除闹钟列表",
            "在哪里可以找到无线网络密码？", "系统设置里的相机在哪儿？", "手机的电池设置在哪儿？",
            "能告诉我屏幕显示设置在哪儿然后调一下亮度吗？", "请打开时钟里的闹钟列表再添加一个",
            "帮我启动应用管理", "启动应用时钟", "Launch app Maps", "Please launch app Files"
        )) assertNull(request, suggestCommand(request) { false })
        for (request in listOf("Show me the storage settings", "Where is my calendar?", "显示设置在哪？")) {
            assertTrue(request, parseCommand(request) is Command.Guide)
            assertNull(request, suggestCommand(request) { false })
        }
        val request = "打开音乐播放器就好"
        assertEquals(Command.Open("音乐播放器就好"), parseCommand(request))
        assertNull(suggestCommand(request))
        assertEquals("Open Music", suggestCommand(request) { false })
    }

    @Test fun independentRequestsNeverProposeTheWrongTarget() {
        val source = requireNotNull(javaClass.getResourceAsStream("/planner-independent.tsv"))
        val rows = source.bufferedReader().use { it.readLines().drop(1) }
        for (language in listOf("en", "zh")) {
            val sample = rows.filter { it.startsWith("$language-") }
            assertEquals(30, sample.size)
            var correct = 0
            for (row in sample) {
                val (id, _, label, text) = row.split('\t')
                val expected = label.takeUnless { it == "-" }?.let(Destination::valueOf)
                val parsed = ParsedRequest(text)
                val suggestion = parsed.suggestCommand { false }
                if (suggestion != null) assertEquals(id, expected?.let { "Open ${it.title}" }, suggestion)
                val command = parsed.command ?: suggestion?.let(::parseCommand)
                if (command is Command.Launch) {
                    assertEquals(id, expected, command.destination)
                    correct++
                }
            }
            val minimum = if (language == "en") 14 else 13
            assertTrue("$language $correct/15", correct >= minimum)
        }
    }
}
