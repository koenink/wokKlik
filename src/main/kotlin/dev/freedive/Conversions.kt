package dev.freedive

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

private enum class Dimension { LENGTH, AREA, DURATION, TEMPERATURE, VOLUME, MASS, SPEED, STORAGE }

private data class Measure(
    val dimension: Dimension,
    val symbol: String,
    val scale: BigDecimal,
    val offset: BigDecimal
)

private val measures by lazy(::buildMeasures)

private fun buildMeasures() = buildMap<String, Measure> {
    fun add(kind: Dimension, symbol: String, scale: String, aliases: String, offset: String = "0") {
        val measure = Measure(kind, symbol, scale.toBigDecimal(), offset.toBigDecimal())
        put(symbol, measure)
        for (alias in aliases.split('|')) put(alias, measure)
    }

    add(Dimension.LENGTH, "mm", "0.001", "millimeter|millimeters|millimetre|millimetres|毫米")
    add(Dimension.LENGTH, "cm", "0.01", "centimeter|centimeters|centimetre|centimetres|厘米|公分")
    add(Dimension.LENGTH, "m", "1", "meter|meters|metre|metres|米|公尺")
    add(Dimension.LENGTH, "km", "1000", "kilometer|kilometers|kilometre|kilometres|公里|千米")
    add(Dimension.LENGTH, "in", "0.0254", "inch|inches|英寸|\"|″")
    add(Dimension.LENGTH, "ft", "0.3048", "foot|feet|英尺|'|′")
    add(Dimension.LENGTH, "yd", "0.9144", "yard|yards|码")
    add(Dimension.LENGTH, "mi", "1609.344", "mile|miles|英里")

    fun square(length: String, aliases: String) {
        val scale = getValue(length).scale.pow(2)
        val symbols = "${length}2|$length^2|sq $length|sq$length|sq. $length|sq. $length."
        add(Dimension.AREA, "${length}²", scale.toPlainString(), "$symbols|$aliases")
    }

    square("mm", "square millimeter|square millimeters|square millimetre|square millimetres|平方毫米")
    square("cm", "square centimeter|square centimeters|square centimetre|square centimetres|平方厘米|平方公分")
    square("m", "square meter|square meters|square metre|square metres|平方米|平方公尺|平米|㎡")
    square("km", "square kilometer|square kilometers|square kilometre|square kilometres|平方公里|平方千米")
    square("in", "square inch|square inches|平方英寸")
    square("ft", "square foot|square feet|平方英尺")
    square("yd", "square yard|square yards|平方码")
    square("mi", "square mile|square miles|平方英里")
    add(Dimension.AREA, "acre", "4046.8564224", "ac|acres|英亩")
    add(Dimension.AREA, "ha", "10000", "hectare|hectares|公顷")

    add(Dimension.DURATION, "ms", "0.001", "millisecond|milliseconds|毫秒")
    add(Dimension.DURATION, "s", "1", "second|seconds|sec|secs|秒|秒钟")
    add(Dimension.DURATION, "min", "60", "minute|minutes|mins|分钟")
    add(Dimension.DURATION, "h", "3600", "hour|hours|hr|hrs|小时")
    add(Dimension.DURATION, "d", "86400", "day|days|天|日")
    add(Dimension.DURATION, "wk", "604800", "week|weeks|wks|周|星期|礼拜")

    // Nine times kelvin keeps all temperature scales exact until the final division.
    add(Dimension.TEMPERATURE, "K", "9", "k|kelvin|开尔文")
    add(Dimension.TEMPERATURE, "°C", "9", "c|C|°c|℃|celsius|degrees celsius|摄氏度", "273.15")
    add(Dimension.TEMPERATURE, "°F", "5", "f|F|°f|℉|fahrenheit|degrees fahrenheit|华氏度", "459.67")

    add(Dimension.VOLUME, "mL", "1", "ml|milliliter|milliliters|millilitre|millilitres|毫升")
    add(Dimension.VOLUME, "L", "1000", "l|liter|liters|litre|litres|升|公升")
    add(Dimension.VOLUME, "cm³", "1", "cm3|cc|cubic centimeter|cubic centimeters|立方厘米")
    add(Dimension.VOLUME, "m³", "1000000", "m3|cubic meter|cubic meters|cubic metre|cubic metres|立方米")
    add(Dimension.VOLUME, "US gal", "3785.411784", "us gal|us gallon|us gallons|美制加仑")
    add(Dimension.VOLUME, "US qt", "946.352946", "us qt|us quart|us quarts|美制夸脱")
    add(Dimension.VOLUME, "US pt", "473.176473", "us pt|us pint|us pints|美制品脱")
    add(Dimension.VOLUME, "US cup", "236.5882365", "us cup|us cups|美制杯")
    add(Dimension.VOLUME, "US fl oz", "29.5735295625", "us fl oz|us fluid ounce|us fluid ounces|美制液盎司")
    add(Dimension.VOLUME, "imp gal", "4546.09", "imperial gallon|imperial gallons|uk gallon|uk gallons|英制加仑")
    add(Dimension.VOLUME, "imp qt", "1136.5225", "imperial quart|imperial quarts|uk quart|uk quarts|英制夸脱")
    add(Dimension.VOLUME, "imp pt", "568.26125", "imperial pint|imperial pints|uk pint|uk pints|英制品脱")
    add(Dimension.VOLUME, "imp fl oz", "28.4130625", "imperial fluid ounce|imperial fluid ounces|英制液盎司")

    add(Dimension.MASS, "mg", "0.001", "milligram|milligrams|毫克")
    add(Dimension.MASS, "g", "1", "gram|grams|克")
    add(Dimension.MASS, "kg", "1000", "kilogram|kilograms|kilo|kilos|千克|公斤")
    add(Dimension.MASS, "t", "1000000", "tonne|tonnes|metric ton|metric tons|吨|公吨")
    add(Dimension.MASS, "st", "6350.29318", "stone|stones|英石")
    add(Dimension.MASS, "oz", "28.349523125", "ounce|ounces|盎司")
    add(Dimension.MASS, "lb", "453.59237", "pound|pounds|lbs|磅")

    add(Dimension.SPEED, "km/h", "1", "kmh|kph|kilometers per hour|kilometres per hour|公里每小时|公里/小时|千米每小时")
    add(Dimension.SPEED, "m/s", "3.6", "meters per second|metres per second|米每秒|米/秒")
    add(Dimension.SPEED, "mph", "1.609344", "mi/h|miles per hour|英里每小时|英里/小时")

    add(Dimension.STORAGE, "bit", "0.125", "bits|比特")
    add(Dimension.STORAGE, "B", "1", "byte|bytes|字节")
    add(Dimension.STORAGE, "kB", "1000", "KB|kilobyte|kilobytes|千字节")
    add(Dimension.STORAGE, "MB", "1000000", "megabyte|megabytes|兆字节")
    add(Dimension.STORAGE, "GB", "1000000000", "gigabyte|gigabytes|吉字节")
    add(Dimension.STORAGE, "TB", "1000000000000", "terabyte|terabytes|太字节")
    add(Dimension.STORAGE, "kbit", "125", "kilobit|kilobits|千比特")
    add(Dimension.STORAGE, "Mb", "125000", "Mbit|megabit|megabits|兆比特")
    add(Dimension.STORAGE, "Gb", "125000000", "Gbit|gigabit|gigabits|吉比特")
    add(Dimension.STORAGE, "Tb", "125000000000", "Tbit|terabit|terabits|太比特")
    add(Dimension.STORAGE, "KiB", "1024", "kibibyte|kibibytes")
    add(Dimension.STORAGE, "MiB", "1048576", "mebibyte|mebibytes")
    add(Dimension.STORAGE, "GiB", "1073741824", "gibibyte|gibibytes")
    add(Dimension.STORAGE, "TiB", "1099511627776", "tebibyte|tebibytes")
}

private const val AMOUNT = """[+-]?(?:[0-9]{1,15}(?:\.[0-9]{1,9})?|\.[0-9]{1,9})"""
private val singleMeasure = Regex("""$AMOUNT ?(.+)""")
private val conversion = Regex(
    """(?:(?:convert|what is) |请?(?:把|将) ?)?""" +
        """(?:([0-9]{1,8}) ?(?:ft|feet|foot|英尺|'|′) ?)?""" +
        """($AMOUNT) ?(sq\.? in\.?|.+?)""" +
        """(?: (?:to|in) | ?(?:换算成|换算为|转换成|转换为|换成|转为|转|等于多少|是多少) ?)(.+?)[?.。？]?""",
    RegexOption.IGNORE_CASE
)
private val spaces = Regex("""\p{Zs}+""")
private val fullWidthNumber = Regex("""[０-９＋－．]""")
private val twelve = BigDecimal("12")
private val metricAreaSymbol = Regex("""(?:sq\.? ?)?[cmk]?m(?:\^?2|\.)?""", RegexOption.IGNORE_CASE)

// Leave superscripts and case-sensitive units intact.
private fun normalizeConversion(text: String) = text.replace(spaces, " ").trim(' ').replace('−', '-')
    .replace(fullWidthNumber) { (it.value[0] - ('０' - '0')).toString() }

private fun unit(name: String): Measure? {
    measures[name]?.let { return it }
    // Keep prefixes case sensitive even in abbreviations like sq mm.
    if (name.length <= 2 || name.any { it.code >= 128 } || metricAreaSymbol.matches(name)) return null
    return measures[name.lowercase()]
}

// Android may select only the quantity, even in a longer conversion.
internal fun convertSelectedUnits(text: String): String? {
    convertUnits(text)?.let { return it }
    if (text.length !in 2..120 || text.any { it.isISOControl() }) return null
    val value = normalizeConversion(text)
    val name = singleMeasure.matchEntire(value)?.groupValues?.get(1) ?: return null
    val target = when (unit(name)?.symbol) {
        "°F" -> "°C"
        "°C" -> "°F"
        "mi" -> "km"
        "km" -> "mi"
        "ft" -> "m"
        "m" -> "ft"
        "in" -> "cm"
        "cm" -> "in"
        "lb" -> "kg"
        "kg" -> "lb"
        "mph" -> "km/h"
        "km/h" -> "mph"
        else -> return null
    }
    return convertUnits("$value to $target")
}

private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

private fun rounded(numerator: BigDecimal, denominator: BigDecimal): BigDecimal {
    val value = numerator.divide(denominator, MathContext.DECIMAL128).stripTrailingZeros()
    if (value.scale() <= 0 || value.precision() <= 12) return value
    return value.setScale(maxOf(2, 6 - value.precision() + value.scale()), RoundingMode.HALF_UP)
}

internal fun convertUnits(text: String): String? {
    if (text.length !in 3..120 || text.none { it.isDigit() } || text.any { it.isISOControl() }) return null
    val request = normalizeConversion(text)
    val (feet, number, source, target) = conversion.matchEntire(request)?.destructured ?: return null
    val from = unit(source) ?: return null
    val compound = target.lowercase() in listOf("ft in", "feet and inches", "英尺和英寸")
    val to = unit(if (compound) "in" else target) ?: return null
    if (from.dimension != to.dimension) return null

    var amount = number.toBigDecimal()
    var label = "${amount.plain()} ${from.symbol}"
    if (feet.isNotEmpty()) {
        if (from.symbol != "in" || !number.first().isDigit() || amount >= twelve) return null
        label = "${feet.toInt()} ft $label"
        amount += feet.toBigDecimal() * twelve
    }
    val base = (amount + from.offset) * from.scale
    if (base.signum() < 0) return null
    val numerator = base - to.offset * to.scale
    val result = if (compound && numerator >= to.scale) {
        numerator.divide(to.scale, 2, RoundingMode.HALF_UP)
    } else rounded(numerator, to.scale)
    val relation = if ((result * to.scale).compareTo(numerator) == 0) "=" else "≈"
    val answer = if (compound) {
        val (wholeFeet, inches) = result.divideAndRemainder(twelve)
        "${wholeFeet.plain()} ft ${inches.plain()} in"
    } else "${result.plain()} ${to.symbol}"
    return "$label $relation $answer"
}
