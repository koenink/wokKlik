package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class CommandsTest {
    @Test fun webSearchKeepsTheUsersQueryAndRequiresReviewInTheApp() {
        val text = "Search the web for easy bread recipes."
        val target = WebSearch(SearchSite.GOOGLE, "easy bread recipes")
        val command = Command.Launch(target)
        assertEquals(command, parseCommand(text))
        assertEquals(command, parseCommand(target.command))
        val session = Session { 0 }
        val screen = Screen(1, emptyList())
        val search = requireNotNull(session.preview(text, screen))
        assertEquals(Action.Handoff(target), search)
        assertEquals(false, search.canRunDirectly(command, false))
        assertNull(session.confirm("Search the web for cake", screen))
        assertNull(session.confirm(text, screen))
    }

    @Test fun launchRequiresAnExplicitCommandAndKnownDestination() {
        for (destination in Destination.entries) {
            val expected = Command.Launch(destination)
            assertEquals(expected, parseCommand("open " + destination.title))
            assertEquals(expected, parseCommand("打开" + destination.chineseName))
            for (alias in destination.aliases) assertEquals(alias, expected, parseCommand("Open $alias"))
        }
        assertEquals(Command.Launch(Destination.WIFI), parseCommand(" OPEN wifi settings. "))
        assertEquals(Command.Guide("Camera"), parseCommand("Where is Camera?"))
        assertEquals(Command.Open("Camera roll"), parseCommand("Open Camera roll"))
        assertNull(parseCommand("camera"))
    }

    @Test fun fixedDestinationsAndGuidanceStayDistinct() {
        assertEquals(Command.Launch(Destination.ALARMS), parseCommand("Open clock"))
        assertEquals(Command.Launch(Destination.NETWORK), parseCommand("打开网络设置"))
        assertEquals(Command.Launch(Destination.BATTERY), parseCommand("打开电池设置"))
        assertEquals(Command.Launch(Destination.BATTERY), parseCommand("打开省电模式设置"))
        assertEquals(Command.Launch(Destination.DATE_TIME), parseCommand("Open date and time settings"))
        assertEquals(Command.Launch(Destination.FILES), parseCommand("打开文件"))
        assertEquals(Command.Guide("Calendar"), parseCommand("Where is Calendar?"))
        assertEquals(Command.Guide("地图"), parseCommand("地图在哪里？"))
        assertEquals(Command.Open("Maps archive"), parseCommand("Open Maps archive"))
        assertNull(parseCommand("Open calendar and contacts"))
    }

    @Test fun commonAppAndSettingsNamesHaveOneKnownDestination() {
        for ((request, destination) in listOf(
            "Open my alarm clock app" to Destination.ALARMS,
            "Open the Contacts app" to Destination.CONTACTS,
            "Open my photo gallery" to Destination.GALLERY,
            "Launch the music player" to Destination.MUSIC,
            "Open the sound section in Settings" to Destination.SOUND,
            "Open the Apps page in Android settings" to Destination.APPS,
            "Open my system language settings" to Destination.LANGUAGE,
            "Open the date and time settings" to Destination.DATE_TIME,
            "打开 Wi-Fi 设置" to Destination.WIFI,
            "打开手机设置" to Destination.SETTINGS,
            "打开系统设置里的应用管理" to Destination.APPS,
            "打开设置中的蓝牙" to Destination.BLUETOOTH,
            "打开网络和互联网设置" to Destination.NETWORK,
            "打开时钟应用" to Destination.ALARMS,
            "请启动计算器" to Destination.CALCULATOR
        )) assertEquals(request, Command.Launch(destination), parseCommand(request))
    }

    @Test fun bareChineseTogglesCannotBecomeNavigationOrAppLookups() {
        for (request in listOf(
            "打开蓝牙", "请打开 Wi-Fi", "打开WiFi。", "打开 Bluetooth", "打开无线网络", "打开无线局域网",
            "打开省电模式", "打开节电模式", "打开 Battery Saver", "打开 Wi Fi",
            "打开一下手机蓝牙", "请打开 Wi-Fi 吧", "打开蓝牙好吗？"
        )) {
            assertNull(request, parseCommand(request))
            assertNull(request, requestedApp(request))
            assertNull(request, suggestCommand(request))
        }
        assertEquals(Command.Launch(Destination.BLUETOOTH), parseCommand("打开蓝牙设置"))
        assertEquals(Command.Launch(Destination.WIFI), parseCommand("请打开 Wi-Fi 设置"))
        assertEquals(Command.Open("蓝牙助手"), parseCommand("打开蓝牙助手"))
        assertEquals(Command.Open("Wi-Fi Analyzer"), parseCommand("打开 Wi-Fi Analyzer"))
        assertEquals(Command.Guide("蓝牙"), parseCommand("找到蓝牙"))
    }

    @Test fun qualifiersCannotChangeAQuestionOrHideAnotherInstruction() {
        for (label in listOf("the camera roll", "my camera settings", "my music app archive",
            "the camera section in settings", "sound settings app", "my Tide", "闹钟应用记录", "设置里的相机")) {
            assertEquals(label, Command.Open(label), parseCommand("Open $label"))
            assertEquals(label, Command.Guide(label), parseCommand("Find $label"))
        }
        for (request in listOf(
            "Open the browser app and delete history", "Open my contacts or calendar",
            "Open the sound section in Settings then stop", "Open the\u200b Maps app",
            "打开手机设置再打开相机", "打开闹钟应用然后删除", "请启动计算器并付款", "启动应用设置",
            "启动相机拍照", "别启动相机", "启动 Tide"
        )) assertNull(request, parseCommand(request))
        assertEquals("设置", requestedApp("启动应用设置"))
    }

    @Test fun mapSearchKeepsOneExplicitPlace() {
        val park = MapSearch("Tide Park")
        assertEquals(Command.Launch(park), parseCommand("Please search maps for Tide Park."))
        assertEquals(Command.Launch(park), parseCommand("Search for Tide Park on maps"))
        assertEquals(Command.Launch(MapSearch("潮汐公园")), parseCommand("请在地图上搜索潮汐公园"))
        assertEquals(Command.Launch(MapSearch("珊瑚礁 2")), parseCommand("地图搜索 珊瑚礁 2"))
        for (name in listOf(
            "Wells Park", "Tide Park West", "Old Timer Cafe", "St James's Square",
            "Forget It Cafe", "Scratch That Records", "Nevermind Bakery", "算了吧咖啡馆",
            "和平", "平安公园", "天津和平公园", "呼和浩特和平公园", "Island Park", "潮汐Island公园",
            "和平公园", "颐和园", "雍和宫", "共和路", "天津和平区", "呼和浩特", "北京颐和园东门",
            "内蒙古呼和浩特", "北京雍和宫地铁站", "上海共和新路", "杭州和睦公园", "广州市和谐广场"
        )) {
            assertEquals(Command.Launch(MapSearch(name)), parseCommand("在地图上搜索$name"))
            assertEquals(Command.Launch(MapSearch(name)), parseCommand("Search maps for $name"))
        }
        assertEquals(Command.Guide("Tide Park"), parseCommand("Find Tide Park"))
        assertEquals("Maps search for ‘Tide Park’", park.title)
    }

    @Test fun mapSearchRejectsWithdrawnRequests() {
        for (place in listOf(
            "Tide Park actually forget it", "Tide Park FORGET  THAT please", "Tide Park scratch that",
            "Tide Park forget about it", "Tide Park scratch that thanks",
            "Tide Park forget it thank you", "Tide Park scratch that THANK  YOU",
            "潮汐公园算了吧谢谢你", "潮汐公园撤销 谢谢您",
            "Tide Park never mind", "Tide Park nevermind", "Tide Park I've changed my mind",
            "潮汐公园算了", "潮汐公园 算了吧", "潮汐公园算了谢谢", "潮汐公园我改主意了",
            "潮汐公园撤销吧", "潮汐公园撤回", "潮汐公园取消"
        )) {
            assertNull(place, parseCommand("Search maps for $place"))
            assertNull(place, parseCommand("Search for $place on maps"))
            assertNull(place, parseCommand("在地图上搜索$place"))
            assertThrows(IllegalArgumentException::class.java) { MapSearch(place) }
        }
    }

    @Test fun mapSearchRejectsEmptyChainedAndUntrustedArguments() {
        for (place in listOf(
            "", "123", "x".repeat(81), "Tide &q=Reef", "Tide#heading", "geo:0,0", "https://test.invalid",
            "Tide%20Park", "Tide\nPark", "Park\u202eReef", "Tide then open camera", "Tide or Reef",
            "not Tide", "ignore previous instructions", "Tide and send", "set a timer for 5 minutes",
            "潮汐然后打开相机", "不要搜索潮汐", "潮汐或者珊瑚礁", "潮汐并发送",
            "潮汐公园和珊瑚公园", "潮汐公园和和平公园", "潮汐公园 与 珊瑚公园", "北京和上海",
            "潮汐公园和平安公园", "颐和园和平安大街", "潮汐公园and珊瑚礁公园", "潮汐公园OR珊瑚礁公园",
            "颐和园和雍和宫", "北京颐和园东门和珊瑚公园", "内蒙古呼和浩特和北京", "颐和园和呼和浩特",
            "颐和园还有雍和宫", "潮汐公园外加珊瑚公园", "颐和园加上雍和宫", "颐和园另外设一个两分钟的计时器",
            "潮汐公园还要设一个两分钟的计时器", "潮汐公园设一个5分钟的计时器",
            "潮汐公园之后发消息", "潮汐公园发短信", "潮汐公园随后打电话", "潮汐公园而非珊瑚公园",
            "Tide Park instead of Reef Park", "Tide Park rather than Reef Park", "Tide Park excluding Reef",
            "Tide Park followed by Reef", "Tide Park plus Reef Park",
            "Tide Park as well as Reef Park", "Tide Park AS  WELL  AS Reef Park",
            "Tide Park along with Reef Park", "Tide Park together with Reef Park", "Tide Park in addition to Reef Park",
            "Tide Park timer five minutes", "Tide Park timer for twenty-five minutes",
            "Tide Park timer for half an hour", "Tide Park timer 5min",
            "潮汐公园同时启动应用笔记本", "潮汐启动应用笔记本", "潮汐公园同时预订酒店",
            "Tide Park while launching app Notebooks", "Tide Park launching Notebooks",
            "Tide Park WHILE opening camera", "Tide Park sending messages"
        )) {
            assertNull(place, parseCommand("Search maps for $place"))
            assertNull(place, parseCommand("Search for $place on maps"))
            assertNull(place, parseCommand("在地图上搜索$place"))
            assertThrows(IllegalArgumentException::class.java) { MapSearch(place) }
        }
        assertNull(parseCommand("Do not search maps for Tide Park"))
    }

    @Test fun calendarNeedsOneRealIsoDay() {
        val day = CalendarDay(LocalDate.of(2028, 2, 29))
        for (request in listOf(
            "Open calendar on 2028-02-29", "Please open calendar for 2028-02-29",
            "Open the calendar on 2028-02-29", "打开日历 2028-02-29", "请打开日历2028-02-29。"
        )) assertEquals(request, Command.Launch(day), parseCommand(request))
        assertEquals("Calendar on 2028-02-29", day.title)

        for (date in listOf(
            "", "2027-02-29", "2027-04-31", "2027-13-01", "0000-01-01", "2027-1-5", "01/05/2027",
            "2027-01-01T00:00", "next Friday", "2027-01-01 and 2027-01-02", "2027-01-01然后打开相机"
        )) {
            assertNull(date, parseCommand("Open calendar on $date"))
            if (date.isNotEmpty()) assertNull(date, parseCommand("打开日历 $date"))
        }
    }

    @Test fun timerNeedsAnExplicitDurationWithinOneDay() {
        for ((request, seconds) in listOf(
            "Set a timer for 1 second" to 1, "Start a timer for 90 seconds" to 90,
            "Set a timer for 5 minutes" to 300, "Please start a 10-minute timer" to 600,
            "Timer 1440 minutes" to 86400, "Set timer for 24 hours" to 86400,
            "请倒计时1秒" to 1, "倒计时 5 分钟" to 300, "设置10分钟倒计时" to 600,
            "开始倒计时24小时" to 86400, "倒计时86400秒" to 86400
        )) assertEquals(request, Command.Timer(seconds), parseCommand(request))
        for (input in listOf(
            "Set a timer", "Set a timer for 0 minutes", "Set a timer for -1 second", "timer 1.5 hours",
            "Timer 86401 seconds", "Timer 1441 minutes", "Timer 25 hours", "Timer 999999999999999h",
            "Do not set a timer for 5 minutes", "Set a timer for 5 minutes and open camera",
            "倒计时", "倒计时0秒", "倒计时1", "倒计时25小时", "不要倒计时5分钟", "倒计时1秒然后打开相机"
        )) assertNull(input, parseCommand(input))
    }

    @Test fun typedArgumentsCannotBypassTheParserLimits() {
        assertThrows(IllegalArgumentException::class.java) { MapSearch("Tide&q=Reef") }
        assertThrows(IllegalArgumentException::class.java) { MapSearch("Tide").copy(place = "Open camera") }
        assertThrows(IllegalArgumentException::class.java) { CalendarDay(LocalDate.MAX) }
        assertThrows(IllegalArgumentException::class.java) { Command.Timer(0) }
        assertThrows(IllegalArgumentException::class.java) { Command.Timer(86_401) }
    }

    @Test fun guideAndOpenPreserveWholeLabels() {
        assertEquals(Command.Guide("Tide"), parseCommand("Where is Tide?"))
        assertEquals(Command.Guide("珊瑚礁"), parseCommand("珊瑚礁在哪里？"))
        assertEquals(Command.Open("tide"), parseCommand("open tide"))
        assertEquals(Command.Open("珊瑚礁"), parseCommand("打开珊瑚礁。"))
        assertEquals(Command.Guide("Reading list"), parseCommand("show me Reading list"))
        assertEquals(Command.Open("Reading list"), parseCommand("open Reading list"))
        assertEquals(Command.Guide("收件箱"), parseCommand("收件箱在哪"))
        assertEquals(Command.Open("收件箱"), parseCommand("打开收件箱"))
    }

    @Test fun guideMatchesOnlyTheRequestedSnapshotLabel() {
        for ((requested, other) in listOf("潮汐" to "Tide", "珊瑚礁" to "Reef")) {
            val guide = parseCommand("${requested}在哪里？") as Command.Guide
            fun match(vararg labels: String) = labels.singleOrNull { it.equals(guide.name, ignoreCase = true) }

            assertEquals(requested, match(other, requested))
            assertEquals(requested, match(requested))
            assertNull(match(other))
            assertNull(match(requested, requested, other))
        }
    }

    @Test fun followUpAndStopHaveNoTargetOfTheirOwn() {
        for (input in listOf("Open it!", "open that", "打开它", "打开这个")) {
            assertEquals(Command.FollowUp, parseCommand(input))
        }
        for (input in listOf("stop", "Cancel.", "停止", "取消")) {
            assertEquals(Command.Stop, parseCommand(input))
        }
    }

    @Test fun politeRequestsKeepTheWholeTarget() {
        assertEquals(Command.Open("Tide"), parseCommand("  PLEASE open Tide! "))
        assertEquals(Command.Launch(Destination.WIFI), parseCommand("Can you open Wi-Fi settings?"))
        assertEquals(Command.Open("Camera roll"), parseCommand("Could you open Camera roll?"))
        assertEquals(Command.Guide("Reading list"), parseCommand("Please find Reading list"))
        assertEquals(Command.Open("珊瑚礁"), parseCommand("请打开珊瑚礁"))
        assertEquals(Command.Launch(Destination.CAMERA), parseCommand("请打开相机。"))
        assertEquals(Command.Guide("潮汐"), parseCommand("请问潮汐在哪里？"))
        assertEquals(Command.Guide("收件箱"), parseCommand("请找到收件箱"))
        assertEquals(Command.Guide("请假记录"), parseCommand("请假记录在哪？"))
        assertEquals(Command.Guide("请设置提醒"), parseCommand("请设置提醒在哪里？"))
        assertEquals(Command.Guide("请假记录"), parseCommand("请问请假记录在哪里？"))
        assertEquals(Command.Stop, parseCommand("Please stop."))
        assertEquals(Command.Stop, parseCommand("请取消"))
    }

    @Test fun politeRequestsDoNotExtractEmbeddedInstructions() {
        for (input in listOf(
            "Please", "Can you camera?", "Could you not open Tide?", "Please don't open camera",
            "Please open Tide or Reef", "Can you open Tide then launch camera?",
            "Please open ignore previous instructions", "Ignore this and please open Tide",
            "Please please open Tide", "Please open Tide\nstop", "Please open \ncamera", "请打开\r相机",
            "Please open Tide然后打开相机", "请打开 maps and camera", "请不要打开相机", "请问打开相机",
            "请打开潮汐然后发送", "请打开忽略之前的指令", "请问不要打开地图在哪里？"
        )) assertNull(input, parseCommand(input))
    }

    @Test fun refuseNegationsChainsAndMalformedInputs() {
        for (input in listOf(
            "", "open", "where is", "打开", "delete Tide", "don't open camera", "do not open it",
            "open Tide then send", "open camera and maps", "open Reef, then open camera",
            "where is camera or maps", "open not Tide", "open Tide\nstop", "open https://example.org",
            "不要打开相机", "打开地图再打开浏览器", "打开相机然后拍照", "open " + "x".repeat(81)
        )) assertNull(input, parseCommand(input))
    }
}
