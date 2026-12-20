package dev.freedive

import java.math.BigDecimal
import java.math.RoundingMode

private val numberShape = Regex("""(?:(?:0|[1-9][0-9]{0,8})(?:\.[0-9]{1,9})?|\.[0-9]{1,9})""")
private val sign = Regex("""^(?:negative |minus |positive |[+-]|负|正)""")
private val tensHyphen = Regex("""\b(twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)-(?=[a-z])""")

private fun numberOrWord(text: String) =
    if (text.firstOrNull()?.isLetter() == true) numberWords[text] ?: text else text

private fun number(raw: String): BigDecimal? {
    val prefix = sign.find(raw)?.value.orEmpty()
    val body = raw.drop(prefix.length).trimStart(' ')
    val point = if ('点' in body) "点" else " point "
    val value = if (point in body) {
        val whole = body.substringBefore(point)
        val fraction = body.substringAfter(point)
        val parts = if (point == "点") fraction.map { it.toString() } else fraction.split(' ')
        val digits = buildString {
            for (part in parts) {
                val digit = numberOrWord(part)
                if (digit.length != 1) return null
                append(digit)
            }
        }
        "${numberOrWord(whole)}.$digits"
    } else numberOrWord(body)
    if (!numberShape.matches(value)) return null
    val magnitude = value.toBigDecimal()
    return when (prefix) {
        "-", "负", "negative ", "minus " -> -magnitude
        else -> magnitude
    }
}

private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()
private fun BigDecimal.operand() = if (signum() < 0) "(${plain()})" else plain()

// Keep fractions exact through cancellation. Only the displayed result is rounded.
private val limit = BigDecimal.TEN.pow(15)

private data class Fraction(val top: BigDecimal, val bottom: BigDecimal = BigDecimal.ONE) {
    fun combine(operator: String, right: Fraction): Fraction? {
        val result = when (operator) {
            "+" -> Fraction(top * right.bottom + right.top * bottom, bottom * right.bottom)
            "-" -> Fraction(top * right.bottom - right.top * bottom, bottom * right.bottom)
            "×" -> Fraction(top * right.top, bottom * right.bottom)
            "÷" -> Fraction(top * right.bottom, bottom * right.top)
            else -> return null
        }
        return result.takeIf { it.bottom.signum() != 0 && it.top.abs() < limit * it.bottom.abs() }
    }

    fun answer(equation: String): String? {
        val value = top.divide(bottom, 12, RoundingMode.HALF_UP)
        if (value.abs() >= limit || value.signum() == 0 && top.signum() != 0) return null
        val relation = if ((value * bottom).compareTo(top) == 0) "=" else "≈"
        return "$equation $relation ${value.plain()}"
    }
}

private val percentOf = Regex("""(.+?) *(?:%| percent) of (.+)""")
private val percentChinese = Regex("""(.+?) *的 *(?:百分之 *(.+)|(.+?) *%)""")

private fun percentage(rate: String, base: String): String? {
    val percent = number(rate) ?: return null
    val amount = number(base) ?: return null
    return Fraction(percent * amount, BigDecimal("100")).answer("${percent.plain()}% × ${amount.operand()}")
}

private val operators = mapOf(
    " plus " to "+", " minus " to "-", " times " to "×", " multiplied by " to "×", " divided by " to "÷",
    " x " to "×", "*" to "×", "/" to "÷", "加上" to "+", "加" to "+", "减去" to "-", "减" to "-",
    "乘以" to "×", "乘" to "×", "除以" to "÷"
)
private val adjacentSigns = Regex("""[+-]{2}""")
private val tokens = Regex("""[()+×÷-]|[^()+×÷-]+""")

private fun arithmetic(request: String): String? {
    var expression = request
    for ((word, symbol) in operators) {
        if (word in expression) expression = expression.replace(word, symbol)
    }
    if (expression.none { it in "+-×÷" }) return null
    if (adjacentSigns.containsMatchIn(expression)) return null
    val parts = tokens.findAll(expression).map { it.value.trim(' ') }.filter { it.isNotEmpty() }.toList()
    var index = 0
    var operations = 0
    val equation = StringBuilder()

    // Only tighter operators belong to the right operand.
    fun read(minimum: Int, depth: Int): Fraction? {
        if (depth > 4) return null
        val token = parts.getOrNull(index++) ?: return null
        var left = if (token == "(") {
            equation.append("(")
            val inside = read(1, depth + 1) ?: return null
            if (parts.getOrNull(index++) != ")") return null
            equation.append(")")
            inside
        } else {
            val raw = if (token == "-" || token == "+") {
                if (token == "+" && parts.getOrNull(index - 2) in listOf("+", "-")) return null
                token + (parts.getOrNull(index++) ?: return null)
            } else token
            val value = number(raw) ?: return null
            equation.append(if (equation.lastOrNull() == ' ') value.operand() else value.plain())
            Fraction(value)
        }
        while (index < parts.size) {
            val operator = parts[index]
            val precedence = when (operator) {
                "+", "-" -> 1
                "×", "÷" -> 2
                else -> break
            }
            if (precedence < minimum) break
            if (++operations > 12) return null
            index++
            equation.append(" $operator ")
            val right = read(precedence + 1, depth) ?: return null
            left = left.combine(operator, right) ?: return null
        }
        return left
    }

    val result = read(1, 0) ?: return null
    if (index != parts.size || operations == 0) return null
    return result.answer(equation.toString())
}

private val question = Regex(
    """^(?:(?:(?:please|can you|could you) )?(?:calculate|compute|what is|what's|what’s|how much is) """ +
        """|(?:请问|请?计算|请?(?:帮我)?算一下|请?算算) *)"""
)
private val ending = Regex(""" *(?:等于多少|是多少|等于几|是几)$""")
private val spaces = Regex("""\p{Zs}+""")
private val punctuation = Regex("""[?。.]$""")
private val fullWidth = Regex("""[０-９＋－＊／．％（）？]""")
private val dateOrCode = Regex(
    """(?<![0-9.])(?:[0-9]{4} *[-/] *[0-9]{1,2} *[-/] *[0-9]{1,2}""" +
        """|[0-9]{1,2} *[-/] *[0-9]{1,2} *[-/] *[0-9]{2,4}|[0-9]{1,2}[-/][0-9]{1,2}[-/][0-9]""" +
        """|(?:19|20)[0-9]{2}[-/][0-9]{1,2}""" +
        """|[0-9]{1,2}[-/](?:19|20)[0-9]{2}|[0-9]{3,}-[0-9]{3,})(?![0-9.])"""
)
private val spacedDivision = Regex("""[0-9]+ / ([0-9]{2}) / [0-9]+""")
private val phone = Regex("""(?<![0-9.])\+?[0-9]+(?: *- *[0-9]+)+(?![0-9.])""")

private fun looksLikePhone(match: MatchResult): Boolean {
    val raw = match.value
    val groups = raw.removePrefix("+").split('-').map { it.trim(' ').length }
    return groups.sum() >= 7 && (raw.startsWith('+') || ' ' !in raw || groups.size > 2 || groups == listOf(3, 4))
}

internal fun calculate(text: String): String? {
    if (text.length !in 3..120 || text.any { it.isISOControl() }) return null
    val input = text.lowercase().replace(spaces, " ").trim(' ').replace('−', '-')
        .replace(fullWidth) { (it.value[0] - ('０' - '0')).toString() }
        .replace(tensHyphen) { it.groupValues[1] + " " }
    val request = input.replaceFirst(question, "").replaceFirst(punctuation, "")
        .replaceFirst(ending, "").trim(' ')
    if (dateOrCode.containsMatchIn(request)) {
        // Only a whole, spaced division can rule out both a path and a calendar date.
        val middle = spacedDivision.matchEntire(request)?.groupValues?.get(1) ?: return null
        if (middle.toInt() <= 31) return null
    }
    if (phone.findAll(request).any(::looksLikePhone)) return null
    percentOf.matchEntire(request)?.let { return percentage(it.groupValues[1], it.groupValues[2]) }
    percentChinese.matchEntire(request)?.let {
        return percentage(it.groupValues[2].ifEmpty { it.groupValues[3] }, it.groupValues[1])
    }
    return arithmetic(request)
}
