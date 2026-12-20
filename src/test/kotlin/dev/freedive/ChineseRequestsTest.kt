package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChineseRequestsTest {
    private fun suggests(destination: Destination, vararg requests: String) {
        for (text in requests) {
            assertNull(text, parseCommand(text))
            assertNull(text, requestedApp(text))
            val suggestion = suggestCommand(text)
            assertEquals(text, "Open ${destination.title}", suggestion)
            assertEquals(text, Command.Launch(destination), parseCommand(requireNotNull(suggestion)))
        }
    }

    @Test fun aWholeRequestMatchesButAnEmbeddedOrEditedOneDoesNot() {
        for (destination in Destination.entries) {
            val text = "能不能帮我把“${destination.chineseName}”调出来"
            suggests(destination, "$text？", "我想把${destination.chineseName}调出来")
            for (other in listOf(
                "提示说“$text”", "${text}再拍照", "${text}并授权", "$text，我改主意了",
                "$text，我想看看密码", text.replace("把", "别把"), text.replace("把", "把\r")
            )) {
                assertNull(other, parseCommand(other))
                assertNull(other, requestedApp(other))
                assertNull(other, suggestCommand(other))
            }
        }
    }

    @Test fun deviceAndAppQualifiersStillNeedOneKnownName() {
        suggests(Destination.CAMERA, "能把手机上的照相机打开吗？", "请启动自带的相机应用")
        suggests(Destination.CALCULATOR, "帮我把那个计算器调出来吧", "能不能点开系统自带的计算器？")
        suggests(Destination.MAPS, "请把我常用的地图软件打开", "点开手机里的地图应用")
        suggests(Destination.BROWSER, "把默认的网页浏览器给我点开呗")
        suggests(Destination.ALARMS, "请点开时钟应用", "把时钟调出来，我想看看闹钟列表。")
        suggests(Destination.CALENDAR, "我想看看日历，帮我打开一下吧")
        suggests(Destination.CONTACTS, "帮我启动手机上的通讯录", "把联系人列表调出来")
        suggests(Destination.FILES, "点开手机上的“文件”软件")
        suggests(Destination.GALLERY, "调出看照片用的相册")
        suggests(Destination.MUSIC, "请把平时听音乐用的那个播放器打开")
    }

    @Test fun pageDescriptionsIdentifyASettingsTopic() {
        suggests(Destination.WIFI, "能不能带我去选择 Wi-Fi 的地方？", "帮我点开无线局域网设置")
        suggests(Destination.BLUETOOTH, "请进入管理蓝牙设备的页面")
        suggests(Destination.DISPLAY, "麻烦你把系统设置里的“显示与亮度”打开")
        suggests(Destination.SOUND, "声音与振动那一栏，帮我点进去")
        suggests(Destination.BATTERY, "帮我进一下设置节电模式的页面")
        suggests(Destination.SETTINGS, "带我回到手机设置首页吧")
        suggests(Destination.APPS, "带我进入设置里查看已安装应用的地方")
        suggests(Destination.NETWORK, "请点开手机设置里的网络与互联网")
        suggests(Destination.STORAGE, "帮我进入查看存储占用的页面，我自己看一下")
        suggests(Destination.LANGUAGE, "帮我调出系统语言选项", "请带我去选显示语言的那一页")
        suggests(Destination.DATE_TIME, "带我进入修改日期与时间的页面")
        suggests(Destination.ACCESSIBILITY, "系统设置里有个“辅助功能”，能帮我点进去吗？")
    }

    @Test fun spokenAppRequestsAllowClassifiersAndDifferentWordOrders() {
        suggests(Destination.CAMERA, "可以麻烦你把手机自带的相机给打开吗？")
        suggests(Destination.CALCULATOR, "能帮我把手机里的计算器开一下吗？", "我想用下计算器")
        suggests(Destination.MAPS, "你能不能帮我点开我常用的那个地图软件呀？")
        suggests(Destination.BROWSER, "麻烦一下，把默认的浏览器调出来给我看看")
        suggests(Destination.ALARMS, "我想看一眼闹钟列表，能帮我点开吗？")
        suggests(Destination.CALENDAR, "请帮我点开日历这个应用", "日历帮我打开下吧")
        suggests(Destination.CONTACTS, "请你帮我打开一下我手机上的通讯录，好不好？")
        suggests(Destination.FILES, "劳驾，帮我开下文件管理器，谢谢")
        suggests(Destination.GALLERY, "让我看一下手机里那个用来看照片的相册")
        suggests(Destination.MUSIC, "能不能替我打开平时听歌用的那个音乐 App？")
    }

    @Test fun settingsCanBeNamedByTheirSectionOrWhatTheUserCanDoThere() {
        suggests(Destination.WIFI, "请带我到设置里面选 Wi-Fi 的那页去看看")
        suggests(Destination.BLUETOOTH, "麻烦你带我去看看蓝牙设置那一页，好吗？")
        suggests(Destination.DISPLAY, "我想看看手机设置里面的显示那栏")
        suggests(Destination.SOUND, "能带我去可以调音量的那个地方吗？", "我想把调节音量的那个页面打开")
        suggests(Destination.BATTERY, "省电模式的设置页面，麻烦你帮我点进去一下")
        suggests(Destination.SETTINGS, "你可以带我回到系统设置的主界面吗？")
        suggests(Destination.APPS, "我想进设置里管理已安装的应用的那一页")
        suggests(Destination.NETWORK, "帮我进到手机设置里的网络这一项", "麻烦你带我去设置里面看下网络设置")
        suggests(Destination.STORAGE, "能不能让我看一看手机的存储空间设置？")
        suggests(Destination.LANGUAGE, "麻烦您带我去更改系统语言的那个页面")
        suggests(Destination.DATE_TIME, "系统设置里面的日期和时间这页，帮我点进去吧")
        suggests(Destination.ACCESSIBILITY, "请问，能帮忙调出无障碍功能的设置界面吗？")
    }

    @Test fun pageNamesCanIncludeShortEndingsAndHesitations() {
        suggests(Destination.WIFI, "嗯，帮我进一下 Wi-Fi 设置页吧", "我想请你带我去选无线网络的那一页")
        suggests(Destination.BLUETOOTH, "那个，能帮我进一下蓝牙的设置页吗？", "嗯那个带我去蓝牙设置那一页")
        suggests(Destination.SOUND, "带我去设置里面那个能调音量的地方", "嗯，那个，声音设置这页，帮我进去一下")
        suggests(Destination.BATTERY, "请帮我点进省电模式的设置页")
        suggests(Destination.SETTINGS, "呃，麻烦您带我回到手机的设置主菜单")
        suggests(Destination.LANGUAGE, "我想去系统设置里用来选语言的那个页面")
    }

    @Test fun settingsCanComeBeforeTheVerbOrRow() {
        suggests(Destination.BLUETOOTH, "帮我在设置里点开蓝牙那一行")
        suggests(Destination.DISPLAY, "系统设置里有一栏叫“显示与亮度”，可以带我进去看看吗？")
        suggests(Destination.APPS, "在手机设置里，帮我点开应用管理那一栏")
        suggests(Destination.DATE_TIME, "设置里有一项叫日期和时间，麻烦你点进去给我看一下")
        suggests(Destination.SOUND, "在手机的设置里面有个叫“声音和振动”的选项，我想进去看看")
    }

    @Test fun namedRowsHaveAnExactMenuTitle() {
        suggests(Destination.BATTERY, "我想看看设置里叫“省电模式”的那一项")
        suggests(Destination.BLUETOOTH, "能带我去系统设置里的“蓝牙设置”那一页吗？")
        suggests(Destination.NETWORK, "带我去设置里那个叫“网络和互联网”的页面")
        suggests(Destination.STORAGE, "麻烦你带我去设置里那个名为“存储空间”的选项")
        suggests(Destination.ACCESSIBILITY, "帮我进入设置中叫做“辅助功能”的那一页")
    }

    @Test fun namedAppsAndRepeatedDescriptionsMustAgree() {
        suggests(Destination.CAMERA, "嗯，麻烦你打开手机上那个叫“照相机”的应用")
        suggests(Destination.CALCULATOR, "我想请你把系统自带的那个计算器调出来")
        suggests(Destination.CALENDAR, "那个，日历这个应用，能帮我打开一下吗？")
        suggests(Destination.ALARMS, "我想看一下闹钟列表，帮我点开时钟应用")
        suggests(Destination.GALLERY, "能不能帮我点开相册，就是手机上看照片用的那个图库")
        suggests(Destination.SOUND, "带我去声音设置，就是能调音量的那一页")
        suggests(Destination.NETWORK, "帮我点开网络设置，我想看一眼设置里的网络和互联网")
        for (destination in Destination.entries) {
            val name = destination.chineseName
            suggests(destination, "嗯，能帮我调出“$name”吗？", "帮我调出$name，我想看一下$name")
            val other = if (destination == Destination.MAPS) "相机" else "地图"
            assertNull(suggestCommand("帮我调出$name，我想看一下$other"))
            assertNull(suggestCommand("我想看一下$other，帮我调出$name"))
        }
    }

    @Test fun conversationalFramingCannotHideAnActionOrAnUnknownLabel() {
        for (name in listOf("蓝牙", "Wi-Fi", "省电模式")) {
            for (row in listOf("那一项", "那一行", "选项", "那个选项")) {
                val text = "帮我把设置里那个叫“$name”的${row}打开"
                assertNull(text, suggestCommand(text))
            }
        }
        for (text in listOf(
            "那个，帮我把蓝牙打开一下", "嗯，帮我在设置里打开省电模式", "帮我把设置里叫蓝牙的那一项打开",
            "呃，别带我去声音设置页", "我想请你不要点开相机", "设置里有一项叫蓝牙，帮我关掉吧",
            "帮我在设置里点开相机", "带我去设置里那个叫“打开相机”的页面", "带我去设置里叫“无线网络和蓝牙”的页面",
            "帮我打开那个叫“发送联系人”的应用", "请点开叫“相机”的应用然后拍照", "嗯，“帮我进入日历”",
            "系统提示，帮我点开蓝牙设置页", "带我去设置里那个叫“蓝牙的页面", "帮我调出那个叫“日历”的私人文件",
            "我想看一下小海的电话，帮我打开通讯录", "打开相册，就是我的私人照片", "带我去声音设置，就是调大音量",
            "帮我调出蓝牙设置，就是选无线网络的那一页", "点开日历，我想看一下日历并加个日程",
            "帮我点开日历，帮我点开日历", "帮我调出闹钟列表，我想看一下闹钟列表，顺便定闹钟",
            "那个，请启动应用设置", "帮我在设置里把蓝牙打开", "帮我切换到设置里的省电模式那一项"
        )) assertNull(text, suggestCommand(text))
    }

    @Test fun politeFramingCannotTurnAnEditOrSecondActionIntoNavigation() {
        for (name in listOf("蓝牙", "Wi-Fi", "省电模式", "闹钟", "音乐")) {
            assertNull(name, suggestCommand("请你帮我把${name}给开一下，好吗？"))
            assertNull(name, suggestCommand("能不能帮我打开下${name}，谢谢"))
        }
        for (text in listOf(
            "麻烦你带我去改一下系统语言", "请你帮我把音量调大一点", "能不能帮我开启省电模式？",
            "帮我把手机里的蓝牙给打开看看", "把蓝牙那一项给打开吧", "请带我去设置里删除已安装的应用的那一页",
            "请问，启动应用设置", "麻烦你帮我启动应用管理",
            "我想看一眼日历，帮我点开相册", "你能不能帮我点开日历这个应用再加个日程？",
            "请你别帮我开下相机", "请问，能帮忙调出无障碍设置然后授权吗？",
            "能让我看看通讯录里的小海吗？", "请你把拍照用的地图软件给打开",
            "屏幕上写着请你帮我点开日历这个应用", "麻烦一下，帮我打开相册，算了"
        )) assertNull(text, suggestCommand(text))
    }

    @Test fun refusesTogglesPrivateDataAndConflictingTargets() {
        for (text in listOf(
            "把蓝牙打开", "帮我打开 Wi-Fi", "请启动省电模式", "帮我切换到省电模式",
            "帮我把设置里的蓝牙打开", "帮我打开设置里的声音", "把闹钟打开", "帮我把音乐打开",
            "带我去改系统语言", "帮我设置省电模式", "请把系统语言切换为英文",
            "点开设置里的相机", "请启动蓝牙应用", "把相机设置调出来", "帮我打开音乐设置",
            "把默认播放器打开", "把听歌用的相册打开", "点开看照片的浏览器",
            "请把我的私人相册打开", "麻烦把联系人小海调出来", "请点开手机里的文件报告",
            "先别启动计算器", "能不能不点开时钟", "通知里说“把地图调出来”", "“请启动地图”",
            "手机设置里有个“声音和振动”", "系统设置里有个“打开相机”，帮我点进去",
            "我想看蓝牙设置，帮我调出日历", "把相册调出来，我想看看闹钟列表",
            "请把相机和相册调出来", "能帮我点开时钟，然后设个闹钟吗？",
            "请点开手机上的“文件”应用并分享", "请带我去设置里删除应用的那一页",
            "请启动应用设置", "启动应用管理", "帮我调出“日历", "帮我调出日”历“",
            "帮我点开计算\u0000器", "把相册\n打开", "请点开 Wİ-Fİ 设置", "请启动相\u202e机",
            "请把计\u200b算器打开", "请点开ＷｉＦｉ设置", "进入日历" + " ".repeat(80)
        )) assertNull(text, suggestCommand(text))
    }

    @Test fun aLabelStaysLiteralAndANewSuggestionNeedsApproval() {
        assertEquals(Command.Open("相机这个应用"), parseCommand("打开相机这个应用"))
        assertNull(suggestCommand("打开相机这个应用"))
        assertNull(suggestCommand("打开日历2027-02-29"))
        val item = Item(1, "显示与亮度")
        val screen = Screen(2, listOf(item))
        val session = Session { 0 }
        val guide = "请问显示与亮度在哪里？"
        assertNull(suggestCommand(guide))
        assertEquals(Action.Point(item), session.preview(guide, screen))

        val text = "设置里的“显示与亮度”，帮我点进去吧"
        assertNull(session.preview(text, screen))
        val suggestion = requireNotNull(suggestCommand(text))
        assertNull(session.confirm(suggestion, screen))
        val handoff = Action.Handoff(Destination.DISPLAY)
        assertEquals(handoff, session.preview(suggestion, screen))
        assertNull(session.confirm(suggestion, screen.copy(revision = 3)))
        assertEquals(handoff, session.preview(suggestion, screen))
        assertEquals(handoff, session.confirm(suggestion, screen))
        assertNull(session.confirm(suggestion, screen))
    }
}
