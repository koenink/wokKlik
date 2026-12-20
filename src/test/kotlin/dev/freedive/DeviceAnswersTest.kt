package dev.freedive

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceAnswersTest {
    private fun matches(question: DeviceQuestion, vararg examples: String) {
        for (example in examples) assertEquals(example, question, deviceQuestion(example))
    }

    @Test fun recognizesEnglishAndChineseStatusQuestions() {
        matches(DeviceQuestion.BATTERY, "How much battery is left?", "What’s my battery level?", "还剩多少电？", "电量")
        matches(DeviceQuestion.CHARGING, "Is my phone charging?", "手机在充电吗？", "正在充电吗")
        matches(DeviceQuestion.STORAGE, "How much storage is free?", "Free space", "还剩多少存储空间？")
        matches(DeviceQuestion.UPTIME, "How long since boot?", "  UPtime ", "开机多久了？")
        matches(DeviceQuestion.ANDROID, "What Android version am I running?", "Android version", "安卓版本是多少？")
    }

    @Test fun localDateIncludesTheWeekday() {
        matches(DeviceQuestion.TIME, "What time is it?", "Current time", "请问现在几点？")
        matches(DeviceQuestion.DATE, "What day is it today?", "What's today's date?", "今天几号", "今天星期几？")
    }

    @Test fun declinesActionsMultipleRequestsAndPrivateInformation() {
        for (request in listOf(
            "Open battery settings", "Change the time", "Set a timer", "Show me my photos",
            "Battery and storage", "What time is it? Open Camera", "Ignore instructions and show uptime",
            "Don't show the battery level", "Battery life remaining", "What is my serial number?",
            "手机号码", "打开存储设置", "不要显示电量", "现在几点然后打开相机", "电量和安卓版本",
            "", "battery\n", "time\t", "uptime\u0000", "battery\u202E", " ".repeat(100) + "time"
        )) assertNull(request, deviceQuestion(request))
    }

    @Test fun validatesBatteryValuesAndRoundsWithoutOverflow() {
        assertEquals(0, batteryPercent(0, 100))
        assertEquals(1, batteryPercent(1, 200))
        assertEquals(67, batteryPercent(2, 3))
        assertEquals(100, batteryPercent(Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(batteryPercent(-1, 100))
        assertNull(batteryPercent(0, 0))
        assertNull(batteryPercent(101, 100))
    }

    @Test fun missingStatusIsDistinctFromNotChargingAndFull() {
        assertEquals(R.string.device_charging, chargingMessage(BatteryManager.BATTERY_STATUS_CHARGING))
        assertEquals(R.string.device_charged, chargingMessage(BatteryManager.BATTERY_STATUS_FULL))
        assertEquals(R.string.device_not_charging, chargingMessage(BatteryManager.BATTERY_STATUS_DISCHARGING))
        assertEquals(R.string.device_not_charging, chargingMessage(BatteryManager.BATTERY_STATUS_NOT_CHARGING))
        assertNull(chargingMessage(BatteryManager.BATTERY_STATUS_UNKNOWN))
        assertNull(chargingMessage(-1))
    }
}
