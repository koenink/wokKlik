package dev.freedive

internal enum class InkShape { CIRCLE, POINT, UNDERLINE, WAVE, STAR, HEART }

internal sealed interface GuideAnnotation {
    val label: String?
}

internal data class GuideMark(val shape: InkShape, override val label: String? = null) : GuideAnnotation

private val punctuation = Regex("[.!?。！？]$")
private val polite = Regex(
    """^(?:(?:please|can you|could you) +(?=circle |point |underline |draw )|请 *(?=圈出|指向|给|画))""",
    RegexOption.IGNORE_CASE
)
private val targetedMarks = listOf(
    InkShape.CIRCLE to Regex("""(?:circle +|圈出 *)(.+)""", RegexOption.IGNORE_CASE),
    InkShape.POINT to Regex("""(?:point +to +|指向 *)(.+)""", RegexOption.IGNORE_CASE),
    InkShape.UNDERLINE to Regex("""underline +(.+)""", RegexOption.IGNORE_CASE),
    InkShape.UNDERLINE to Regex("""给 *(.+?) *画下划线""")
)

internal fun practiceMark(text: String): GuideMark? = parseMark(text) { name ->
    when (demoLabel(name).lowercase()) {
        "tide" -> "Tide"
        "reef" -> "Reef"
        else -> null
    }
}

internal fun parseMark(text: String, markLabel: (String) -> String?): GuideMark? {
    if (text.length !in 1..120 || text.any { it.isISOControl() }) return null
    val request = text.trim(' ').replaceFirst(punctuation, "").trimEnd(' ').replaceFirst(polite, "")
    when (request.lowercase()) {
        "draw a wave", "画波浪", "画波浪线", "画一道波浪", "画一道波浪线" -> return GuideMark(InkShape.WAVE)
        "draw a star", "画星星", "画一颗星星" -> return GuideMark(InkShape.STAR)
        "draw a heart", "画爱心", "画一颗爱心" -> return GuideMark(InkShape.HEART)
    }
    for ((shape, form) in targetedMarks) {
        val match = form.matchEntire(request) ?: continue
        val label = markLabel(match.groupValues[1]) ?: return null
        return GuideMark(shape, label)
    }
    return null
}
