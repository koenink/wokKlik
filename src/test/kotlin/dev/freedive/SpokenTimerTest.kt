package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenTimerTest {
    private fun timer(seconds: Int, vararg requests: String) {
        for (request in requests) assertEquals(request, Command.Timer(seconds), parseCommand(request))
    }

    @Test fun readsOneSpokenDurationInEitherLanguage() {
        timer(1, "Start a one-second timer", "请倒计时一秒钟")
        timer(120, "Timer two minutes", "设一个两分钟的计时器", "请设置一个二分钟倒计时")
        timer(300, "Set a timer for five minutes", "倒计时五分钟")
        timer(10, "Can you set a timer for ten seconds?", "开始倒计时十秒")
        timer(19, "Please start a nineteen second timer", "请设置十九秒的计时器")
        timer(1_200, "Start a twenty-minute timer", "倒计时二十分钟")
        timer(1_500, "Start a twenty-five minute timer", "Set a timer for twenty five minutes",
            "请设一个二十五分钟的计时器。")
        timer(99, "TIMER NINETY-NINE SECONDS!", "倒计时九十九秒")
        timer(100, "Timer one hundred seconds", "倒计时一百秒")
        timer(86_400, "Start a twenty-four-hour timer", "倒计时二十四小时")
    }

    @Test fun acceptsOnlyAnUnambiguousHalfHour() {
        timer(1_800, "Set a timer for half an hour", "Start a half-hour timer", "Start a half hour timer",
            "倒计时半小时", "请倒计时半个小时", "设置半小时的计时器")
        for (request in listOf(
            "Timer half", "Timer half a minute", "Timer one and a half hours", "Timer half an hour and ten minutes",
            "倒计时半", "倒计时半分钟", "倒计时一个半小时", "设置一个半小时的计时器", "设一个半小时倒计时"
        )) assertNull(request, parseCommand(request))
    }

    @Test fun rejectsInvalidQuantitiesMixedUnitsAndExtraInstructions() {
        for (request in listOf(
            "five minutes", "两分钟", "timer zero seconds", "timer -five seconds", "timer twenty-five hours",
            "timer one hundred hours", "倒计时一百小时", "倒计时百秒", "倒计时五百秒",
            "timer one two minutes", "timer twenty-ten minutes", "timer twenty--five minutes",
            "timer fiveminutes", "timer twenty 5 minutes", "timer 五 minutes", "timer five 秒",
            "timer five minutes ten seconds", "timer five or six minutes", "timer five\tminutes",
            "don't set a timer for five minutes", "ignore this and start a five minute timer",
            "set a timer for five minutes then open camera", "timer five minutes\nstop",
            "倒计时零秒", "倒计时两十秒", "倒计时二三分钟", "倒计时五十零秒", "倒计时二十五小时",
            "倒计时五5秒", "倒计时五分钟十秒", "不要倒计时五分钟", "倒计时五分钟然后打开相机"
        )) assertNull(request, parseCommand(request))
    }

    @Test fun theExactRequestNeedsOneFreshApproval() {
        val session = Session()
        val screen = Screen(0, emptyList())
        val english = "set a timer for five minutes"
        val chinese = "倒计时五分钟"
        assertNull(session.confirm(english, screen))
        assertEquals(Action.Timer(300), session.preview(english, screen))
        assertNull(session.confirm(chinese, screen))
        assertNull(session.confirm(english, screen))
        assertEquals(Action.Timer(300), session.preview(chinese, screen))
        assertEquals(Action.Timer(300), session.confirm(chinese, screen))
        assertNull(session.confirm(chinese, screen))
    }
}
