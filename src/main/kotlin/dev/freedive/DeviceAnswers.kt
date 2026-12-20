package dev.freedive

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateFormat
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

internal enum class DeviceQuestion { BATTERY, CHARGING, STORAGE, UPTIME, ANDROID, TIME, DATE }

internal fun mathAnswer(text: String): String? = convertUnits(text) ?: calculate(text)

internal fun builtInAnswer(context: Context, text: String): String? =
    mathAnswer(text) ?: deviceAnswer(context, text)

internal fun answerText(answer: String, color: Int) = SpannableString(answer).apply {
    fun emphasize(start: Int) {
        val end = answer.indexOf('\n', start).takeIf { it >= 0 } ?: answer.length
        setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (end - start <= 32) setSpan(RelativeSizeSpan(1.25f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    emphasize(0)
    val destination = answer.indexOf("\n→ ")
    if (destination >= 0) emphasize(destination + 1)
}

private val repeatedSpaces = Regex(" +")

internal fun deviceQuestion(text: String): DeviceQuestion? {
    if (text.length !in 1..96 || text.any { it.isISOControl() }) return null
    val question = text.trim(' ').trimEnd('?', '？', '.', '。').trimEnd(' ')
        .removePrefix("请问").trimStart(' ').lowercase().replace(repeatedSpaces, " ")
        .replace('’', '\'').replace("what's ", "what is ")
    return when (question) {
        "battery", "battery level", "battery percentage", "what is my battery level",
        "what is my battery percentage", "how much battery is left", "how much battery do i have",
        "how much battery do i have left", "how much battery is remaining",
        "电量", "剩余电量", "还剩多少电", "电量还剩多少", "手机还有多少电", "电量是多少",
        "还有多少电", "还剩多少电量", "电池电量" -> DeviceQuestion.BATTERY

        "charging status", "is my phone charging", "is it charging", "am i charging",
        "充电状态", "手机在充电吗", "正在充电吗", "在充电吗" -> DeviceQuestion.CHARGING

        "free space", "free storage", "available storage", "how much storage is free",
        "how much storage is left", "how much free space do i have", "how much space is left",
        "how much storage do i have left", "how much free storage do i have",
        "剩余空间", "可用存储空间", "还剩多少存储空间", "存储空间还剩多少",
        "还剩多少空间", "剩余存储空间" -> DeviceQuestion.STORAGE

        "uptime", "phone uptime", "time since boot", "how long since boot", "how long has my phone been on",
        "how long has my phone been running", "开机多久了", "手机开机多久了",
        "开机时长", "已开机多久" -> DeviceQuestion.UPTIME

        "android version", "what is my android version", "what android version am i running",
        "what version of android am i running", "what version of android do i have",
        "what android version do i have", "安卓版本", "安卓版本是多少", "安卓系统版本",
        "android版本", "android 版本", "android版本是多少" -> DeviceQuestion.ANDROID

        "time", "current time", "local time", "what time is it", "what time is it now", "what is the time",
        "现在几点", "现在几点了", "几点了", "当前时间" -> DeviceQuestion.TIME

        "date", "today's date", "what is today's date", "what is the date", "what day is it",
        "what day is it today", "what day of the week is it", "what date is it", "what is the date today",
        "今天几号", "今天是几号", "今天几月几号", "今天是几月几号",
        "今天星期几", "今天是星期几", "今天周几", "今天的日期" -> DeviceQuestion.DATE
        else -> null
    }
}

internal fun batteryPercent(level: Int, scale: Int): Int? {
    if (scale <= 0 || level !in 0..scale) return null
    return ((level * 100L + scale / 2) / scale).toInt()
}

internal fun chargingMessage(status: Int): Int? = when (status) {
    BatteryManager.BATTERY_STATUS_CHARGING -> R.string.device_charging
    BatteryManager.BATTERY_STATUS_FULL -> R.string.device_charged
    BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING ->
        R.string.device_not_charging
    else -> null
}

private fun Context.batteryAnswer(question: DeviceQuestion): String? {
    val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    if (!battery.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)) return null
    if (question == DeviceQuestion.CHARGING) {
        return chargingMessage(battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1))?.let { getString(it) }
    }
    val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    return batteryPercent(level, scale)?.let { getString(R.string.device_battery, it) }
}

private fun timeSinceBoot(locale: Locale): String {
    val seconds = SystemClock.elapsedRealtime() / 1000
    val days = seconds / 86_400
    val hours = seconds / 3600 % 24
    val minutes = seconds / 60 % 60
    val parts = buildList {
        if (days > 0) add(Measure(days, MeasureUnit.DAY))
        if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
        if (minutes > 0) add(Measure(minutes, MeasureUnit.MINUTE))
        if (isEmpty()) add(Measure(seconds, MeasureUnit.SECOND))
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
}

internal fun deviceAnswer(context: Context, text: String): String? {
    val locale = context.resources.configuration.locales[0]
    val question = deviceQuestion(text) ?: return worldClockAnswer(text, Instant.now(), locale)
    val answer = try {
        when (question) {
            DeviceQuestion.BATTERY, DeviceQuestion.CHARGING -> context.batteryAnswer(question)
            DeviceQuestion.STORAGE -> {
                val available = StatFs(Environment.getDataDirectory().path).availableBytes
                if (available < 0) null else context.getString(
                    R.string.device_storage, Formatter.formatFileSize(context, available)
                )
            }
            DeviceQuestion.UPTIME -> context.getString(R.string.device_uptime, timeSinceBoot(locale))
            DeviceQuestion.ANDROID -> Build.VERSION.RELEASE.takeUnless { it.isBlank() || it == Build.UNKNOWN }
                ?.let { context.getString(R.string.device_android, it) }
            DeviceQuestion.TIME -> DateFormat.getTimeFormat(context).format(Date())
            DeviceQuestion.DATE -> LocalDate.now().format(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
            )
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return answer ?: context.getString(R.string.device_unavailable)
}
