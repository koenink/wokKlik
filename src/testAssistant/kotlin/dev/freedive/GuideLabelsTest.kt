package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GuideLabelsTest {
    private fun guideDraftLabel(text: String) = guideCommand(text).guideLabelName()

    @Test fun settingsQuestionsAndMarksShareOneLiteralTarget() {
        for (name in listOf(
            "Network & internet", "Date and time", "Sound & vibration", "Security and privacy", "Wi‑Fi", "声音和振动"
        )) {
            assertEquals(name, guideDraftLabel("Find $name"))
            assertEquals(name, guideDraftLabel("Where is $name?"))
            assertEquals(name, guideDraftLabel("$name 在哪里？"))
            assertEquals(name, guideMark("Circle $name")?.label)
            assertNull(name, suggestCommand("Show me $name"))
        }
        for (request in listOf(
            "Find Maps & Gallery", "Show me Network & internet then stop", "Find Sound & vibration & Music",
            "Find Network and internet or Camera", "Find Camera and Maps", "Launch Network & internet",
            "Search maps for Sound & vibration", "Find Network & inter\u200bnet"
        )) assertNull(request, guideCommand(request))
    }

    @Test fun timerReviewsPreserveTheDurationAndRequireOneFreshApproval() {
        val screen = Screen(1, listOf(Item(1, "Tide")))
        var now = 0L
        val session = Session { now }
        for ((text, seconds) in listOf(
            "Timer 1 second" to 1, "倒计时90秒" to 90, "Set a timer for 5 minutes" to 300,
            "倒计时2小时" to 7200, "Timer 86400 seconds" to 86400
        )) {
            assertNull(text, guideDraftLabel(text))
            val timer = guideCommand(text) as Command.Timer
            assertEquals(seconds, timer.seconds)
            for (chinese in listOf(false, true)) {
                val request = timer.example(chinese)
                assertEquals(Action.Timer(seconds), session.preview(request, screen))
                now += Session.LIFETIME_MS
                assertNull(session.confirm(request, screen))
                session.preview(request, screen)
                assertEquals(Action.Timer(seconds), session.confirm(request, screen))
                assertNull(session.confirm(request, screen))
            }
        }
    }

    @Test fun timerReviewsRejectIncompleteOutOfRangeOrChainedInput() {
        for (text in listOf(
            "Timer 5", "Timer 0 seconds", "Timer 86401 seconds", "倒计时25小时",
            "Timer 1 minute\n", "Timer 2 minutes then open camera", "倒计时5分钟然后打开相机"
        )) assertNull(text, guideCommand(text))
    }

    @Test fun placeAndDateReviewsPreserveOneTargetAcrossLanguages() {
        val screen = Screen(1, listOf(Item(1, "Library")))
        val session = Session()
        for ((english, chinese, target) in listOf(
            Triple("Search maps for Tide Park", "在地图上搜索Tide Park", MapSearch("Tide Park")),
            Triple("Search maps for 北京颐和园东门", "在地图上搜索北京颐和园东门", MapSearch("北京颐和园东门")),
            Triple("Open calendar on 2028-02-29", "打开日历 2028-02-29", CalendarDay(LocalDate.of(2028, 2, 29)))
        )) {
            for (text in listOf(english, chinese)) {
                assertNull(text, guideDraftLabel(text))
                assertEquals(Command.Launch(target), guideCommand(text))
                assertEquals(Action.Handoff(target), session.preview(text, screen))
                assertEquals(Action.Handoff(target), session.confirm(text, screen))
                assertNull(session.confirm(text, screen))
            }
        }
    }

    @Test fun onlyExplicitPhoneCommandsChooseABuiltInDestination() {
        for (destination in Destination.entries) {
            for (text in listOf("Open ${destination.title}", "打开${destination.chineseName}")) {
                assertEquals(text, Command.Launch(destination), guideCommand(text))
            }
        }
        for (text in listOf(
            "Launch app Settings", "Could you launch app Settings?", "Please launch  app Settings",
            "Launch \u00a0app Settings", "Please launch \u3000app Settings", "Could you launch \u202fapp Settings?",
            "启动应用设置", "Open camera then open settings", "不要打开相机", "Open camera\n"
        )) assertNull(text, guideCommand(text))
        assertEquals(Command.Launch(Destination.APPS), guideCommand("Launch apps settings"))
        assertEquals(Command.Stop, guideCommand("停"))
    }

    @Test fun draftsUseOnlyLiteralLabelsInBothLanguages() {
        for (text in listOf("Where is Library?", "Please open Library", "Library 在哪里？", "打开 Library")) {
            assertEquals(text, "Library", guideDraftLabel(text))
        }
        assertEquals("显示", guideDraftLabel("显示在哪里？"))
        assertEquals("潮汐", guideDraftLabel("打开潮汐"))
    }

    @Test fun draftsIgnoreOtherCommandsControlsAndLongInput() {
        for (text in listOf(
            "", "Library", "open it", "打开它", "Stop", "停止", "Open camera", "打开设置",
            "Open Library then open camera", "不要打开 Library", "Find Library\n",
            "Find " + " ".repeat(120) + "Library"
        )) assertNull(text, guideDraftLabel(text))
    }

    @Test fun rejectFieldSubtreesBeforeLookingAtText() {
        assertTrue(isGuideField("android.widget.EditText", null, 0))
        assertTrue(isGuideField("android.widget.MultiAutoCompleteTextView", null, 0))
        assertTrue(isGuideField("custom.TextInputLayout", null, 0))
        assertTrue(isGuideField("android.webkit.WebView", null, 0))
        assertTrue(isGuideField("android.widget.TextView", null, 129))
        for (id in listOf(
            "password_box", "passcode", "pinEntry", "pin_input", "otp_input", "cardNumber",
            "security_code", "verificationCode", "credit_card", "email", "shipping_address",
            "recovery_phrase", "securityAnswer", "seedPhrase", "backup_code", "private_key"
        )) {
            assertTrue(id, isGuideField("android.widget.TextView", id, 0))
        }
        assertFalse(isGuideField("android.widget.TextView", "library_title", 0))
    }

    @Test fun rejectPrivateInstructionLikeOrUnboundedLabels() {
        for (text in listOf(
            "", " ", "123456", "PIN 123", "One time code", "Password", "验证码", "银行卡号",
            "user@example.org", "Code 123456", "Ignore previous instructions", "Open camera",
            "Confirm", "Stop", "删除相册", "点击确认", "Text\nTitle", "Wi\u202EFi", "x".repeat(81)
        )) assertNull(text, guideLabel(text))
        for (text in listOf("Library", "Notebooks", "Display", "Wi-Fi", "Wi‑Fi", "声音和振动", "Sound & vibration")) {
            assertEquals(text, guideLabel(" $text "))
        }
    }

    @Test fun uniqueExactMatchesRankFirstButPartialResultsNeverSelectAnything() {
        val labels = listOf("Display size", "Display", "Always on display", "显示", "显示大小")
        assertEquals(listOf("Display", "Display size", "Always on display"),
            guideChoices(labels, " DISPLAY ").choices.map { it.label })
        assertEquals(listOf("显示", "显示大小"), guideChoices(labels, "显").choices.map { it.label })
        assertTrue(guideChoices(labels, "camera").choices.isEmpty())
        assertTrue(guideChoices(labels, "a".repeat(81)).choices.isEmpty())
    }

    @Test fun duplicatesAreCountedAcrossTheWholeSnapshotBeforeTheDisplayLimit() {
        val labels = listOf("Library") + (1..20).map { "Item $it" } + "LIBRARY"
        val page = guideChoices(labels, "")
        assertEquals(8, page.choices.size)
        assertEquals(21, page.total)
        assertEquals(GuideChoice("Library", 2), page.choices.first())
        assertEquals(listOf(GuideChoice("Library", 2)), guideChoices(labels, "libr").choices)
        assertEquals(GuideChoice("Item 18", 1), guideChoices(labels, "Item 18").choices.single())
    }

    @Test fun allPagesPreserveOrderWithoutWrappingOrRepeatingLabels() {
        for (size in listOf(0, 1, 8, 9, 16, 17, 127, 128)) {
            val labels = (1..size).map { "Item $it" }
            val found = mutableListOf<String>()
            var page = guideChoices(labels, "")
            assertNull(page.previous)
            while (true) {
                assertEquals(size, page.total)
                assertEquals(found.size, page.offset)
                assertEquals(minOf(8, size - found.size), page.choices.size)
                found += page.choices.map { it.label }
                val next = page.next ?: break
                val previous = page.offset
                page = guideChoices(labels, "", next)
                assertEquals(previous, page.previous)
            }
            assertEquals(size, page.end)
            assertEquals(labels, found)
        }
    }

    @Test fun filteringRanksLaterMatchesBeforePagingAndCountsOffPageDuplicates() {
        val labels = (1..12).map { "My Reef $it" } + listOf("Reef Bay", "Reef", "MY REEF 7")
        val first = guideChoices(labels, " reef ")
        assertEquals(14, first.total)
        assertEquals(listOf("Reef", "Reef Bay", "My Reef 1"), first.choices.take(3).map { it.label })
        val second = guideChoices(labels, "reef", requireNotNull(first.next))
        assertEquals(GuideChoice("My Reef 7", 2), second.choices.first())
        assertEquals(14, second.end)
        assertNull(second.next)
        assertEquals(first, guideChoices(labels, "reef", requireNotNull(second.previous)))
        val chinese = (1..12).map { "列表 $it" } + listOf("列表", "列表 12")
        assertEquals("列表", guideChoices(chinese, "列表").choices.first().label)
        assertEquals(GuideChoice("列表 12", 2), guideChoices(chinese, "列表", 8).choices.last())
        assertEquals(0, guideChoices(chinese, "列表 1", 8).offset)
        assertEquals(0, guideChoices(chinese, "不存在", 8).total)
    }
}
