package dev.freedive

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ClockCity(val zone: String, val english: String, val chinese: String)

private val clockCities = buildMap {
    fun city(zone: String, english: String, chinese: String, vararg aliases: String) {
        val city = ClockCity(zone, english, chinese)
        // List the zone's namesake first. Other cities retain their own display names.
        putIfAbsent(zone.lowercase(), city)
        put(english.lowercase(), city)
        put(chinese, city)
        for (alias in aliases) put(alias.lowercase(), city)
    }

    city("UTC", "UTC", "UTC", "Coordinated Universal Time", "协调世界时")
    city("America/Vancouver", "Vancouver", "温哥华")
    city("America/Edmonton", "Edmonton", "埃德蒙顿")
    city("America/Edmonton", "Calgary", "卡尔加里")
    city("America/Winnipeg", "Winnipeg", "温尼伯")
    city("America/Toronto", "Toronto", "多伦多")
    city("America/Toronto", "Montreal", "蒙特利尔", "Montréal")
    city("America/Toronto", "Ottawa", "渥太华")
    city("America/Halifax", "Halifax", "哈利法克斯")
    city("America/Los_Angeles", "Los Angeles", "洛杉矶")
    city("America/Los_Angeles", "San Francisco", "旧金山", "三藩市")
    city("America/Los_Angeles", "Seattle", "西雅图")
    city("America/Denver", "Denver", "丹佛")
    city("America/Phoenix", "Phoenix", "菲尼克斯")
    city("America/Chicago", "Chicago", "芝加哥")
    city("America/New_York", "New York", "纽约", "New York City", "纽约市")
    city("America/New_York", "Boston", "波士顿")
    city("America/Mexico_City", "Mexico City", "墨西哥城")
    city("America/Sao_Paulo", "São Paulo", "圣保罗", "Sao Paulo")
    city("America/Argentina/Buenos_Aires", "Buenos Aires", "布宜诺斯艾利斯")

    city("Europe/London", "London", "伦敦")
    city("Europe/Dublin", "Dublin", "都柏林")
    city("Europe/Paris", "Paris", "巴黎")
    city("Europe/Berlin", "Berlin", "柏林")
    city("Europe/Madrid", "Madrid", "马德里")
    city("Europe/Rome", "Rome", "罗马")
    city("Europe/Amsterdam", "Amsterdam", "阿姆斯特丹")
    city("Europe/Zurich", "Zurich", "苏黎世", "Zürich")
    city("Europe/Istanbul", "Istanbul", "伊斯坦布尔")
    city("Europe/Moscow", "Moscow", "莫斯科")
    city("Africa/Cairo", "Cairo", "开罗")
    city("Africa/Johannesburg", "Johannesburg", "约翰内斯堡")
    city("Africa/Nairobi", "Nairobi", "内罗毕")
    city("Africa/Lagos", "Lagos", "拉各斯")

    city("Asia/Dubai", "Dubai", "迪拜")
    city("Asia/Kolkata", "Kolkata", "加尔各答")
    city("Asia/Kolkata", "Mumbai", "孟买")
    city("Asia/Kolkata", "New Delhi", "新德里")
    city("Asia/Kathmandu", "Kathmandu", "加德满都")
    city("Asia/Bangkok", "Bangkok", "曼谷")
    city("Asia/Singapore", "Singapore", "新加坡")
    city("Asia/Manila", "Manila", "马尼拉")
    city("Asia/Shanghai", "Shanghai", "上海")
    city("Asia/Shanghai", "Beijing", "北京")
    city("Asia/Shanghai", "Guangzhou", "广州")
    city("Asia/Shanghai", "Shenzhen", "深圳")
    city("Asia/Hong_Kong", "Hong Kong", "香港")
    city("Asia/Taipei", "Taipei", "台北")
    city("Asia/Seoul", "Seoul", "首尔")
    city("Asia/Tokyo", "Tokyo", "东京")
    city("Australia/Perth", "Perth", "珀斯")
    city("Australia/Adelaide", "Adelaide", "阿德莱德")
    city("Australia/Sydney", "Sydney", "悉尼")
    city("Australia/Melbourne", "Melbourne", "墨尔本")
    city("Australia/Brisbane", "Brisbane", "布里斯班")
    city("Pacific/Auckland", "Auckland", "奥克兰")
    city("Pacific/Honolulu", "Honolulu", "檀香山", "火奴鲁鲁")
}

private val spaces = Regex("""\p{Zs}+""")
private val ending = Regex("[?.。？]$")
private val clockQuestions = listOf(
    Regex("""what time is it(?: now)? in (.+?)(?: (?:right )?now)?"""),
    Regex("""(?:what(?:'s| is) (?:the )?)?(?:current |local )?time in (.+?)(?: (?:right )?now)?"""),
    Regex("""(.+?) (?:local )?time(?: now)?"""),
    Regex("""(?:请问 *)?(?:现在 *)?(.+?) *(?:现在 *)?(?:是 *)?几点了?"""),
    Regex("""(?:请问 *)?(?:现在 *)?(.+?) *(?:当地 *)?时间""")
)
private val englishClock = DateTimeFormatter.ofPattern("HH:mm 'UTC'xxxxx\nEEEE, MMMM d, uuuu", Locale.ENGLISH)
private val chineseClock = DateTimeFormatter.ofPattern("HH:mm 'UTC'xxxxx\nuuuu年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)

private fun ClockCity.display(time: ZonedDateTime, locale: Locale) =
    if (locale.language == "zh") "$chinese · ${time.format(chineseClock)}"
    else "$english · ${time.format(englishClock)}"

private const val DATE = """(?:(?<date>[0-9]{4}-[0-9]{2}-[0-9]{2}) )?"""
private const val TIME = """(?<hour>[0-9]{1,2})(?:[:：](?<minute>[0-9]{2}))?(?: ?(?<period>am|pm))?""" +
    """(?: utc(?<offset>[+-][0-9]{2}:[0-9]{2}))?"""
private const val CHINESE_MEETING = """$DATE(?:请问 *)?(?<source>.+?) *(?:时间 *)?$TIME *"""
private val meetingQuestions = listOf(
    Regex("""$DATE$TIME (?:in )?(?<source>.+?) to (?<target>.+)"""),
    Regex("""${CHINESE_MEETING}是 *(?<target>.+?) *几点"""),
    Regex("""${CHINESE_MEETING}转 *(?<target>.+?) *时间""")
)

private fun meetingAnswer(question: String, instant: Instant, locale: Locale): String? {
    val match = meetingQuestions.firstNotNullOfOrNull { it.matchEntire(question) } ?: return null
    fun part(name: String) = match.groups[name]?.value
    val source = clockCities[part("source")] ?: return null
    val target = clockCities[part("target")] ?: return null
    val zone = ZoneId.of(source.zone)
    val date = part("date")?.let { LocalDate.parse(it) } ?: instant.atZone(zone).toLocalDate()
    if (date.year !in 1..9999) return null
    val hour = part("hour")?.toInt() ?: return null
    val minute = part("minute")?.toInt()
    val period = part("period")
    val time = when {
        period == null -> date.atTime(hour, minute ?: return null)
        hour !in 1..12 -> return null
        else -> date.atTime(hour % 12 + if (period == "pm") 12 else 0, minute ?: 0)
    }

    // Never shift a skipped hour or silently choose one occurrence of a repeated hour.
    val requested = part("offset")?.let { ZoneOffset.of(it) }
    val valid = zone.rules.getValidOffsets(time)
    if (valid.isEmpty()) {
        return if (locale.language == "zh") "${source.chinese}的时钟跳过了这个时间。\n请选择其他时间。"
            else "${source.english} skips this local time.\nChoose a different time."
    }
    if (valid.size > 1 && requested == null) {
        val choices = valid.map { "UTC" + it.id.replace("Z", "+00:00") }
        return if (locale.language == "zh")
            "${source.chinese}的这个时间出现两次。\n请在时间后加上 ${choices.joinToString(" 或 ")}。"
        else "This time occurs twice in ${source.english}.\nAdd ${choices.joinToString(" or ")} after the time."
    }
    val offset = valid.singleOrNull { requested == null || requested == it } ?: return null
    val from = ZonedDateTime.ofStrict(time, offset, zone)
    val to = from.withZoneSameInstant(ZoneId.of(target.zone))
    if (to.year !in 1..9999 || to.second != 0) return null
    return "${source.display(from, locale)}\n→ ${target.display(to, locale)}"
}

internal fun worldClockAnswer(text: String, instant: Instant, locale: Locale, meetingsOnly: Boolean = false): String? {
    if (text.length !in 1..96 || text.any { it.isISOControl() }) return null
    val question = text.replace(spaces, " ").trim(' ').replaceFirst(ending, "").trimEnd(' ')
        .replace('’', '\'').lowercase()
    val name = if (meetingsOnly) null else clockQuestions.firstNotNullOfOrNull {
        it.matchEntire(question)?.groupValues?.get(1)
    }
    val city = clockCities[name]
    return try {
        if (city == null) meetingAnswer(question, instant, locale)
        else city.display(instant.atZone(ZoneId.of(city.zone)), locale)
    } catch (_: DateTimeException) {
        null
    }
}
