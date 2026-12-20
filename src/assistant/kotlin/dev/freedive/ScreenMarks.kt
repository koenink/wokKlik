package dev.freedive

private val reference = setOf(
    "it", "this", "that", "them", "these", "those", "both", "all", "everything",
    "它", "它们", "这个", "那个", "这些", "那些", "全部", "所有"
)
private val extraRequest = Regex(
    """\b(and|or|also|then|next|after|before|while|except|without|not|no|never|don't|don’t|""" +
        """as +well +as|along +with|together +with|followed +by|plus|instead|rather +than|""" +
        """circle|point +to|underline|draw|click|press|start|set|install|grant|search +maps +for)\b""" +
        """|\btimer +(?:[0-9]|[a-z]+[- ])|在地图上搜索|地图搜索""" +
        """|&|和|与|跟|或|以及|还有|还要|然后|接着|另外|同时|顺便|再|并|不要|别|不|""" +
        """圈出|指向|画(?:一道|一颗)?(?:下划线|星星|爱心|波浪)|启动|倒计时|计时器|安装|授权"""
)

private fun markLabel(value: String): String? {
    val label = guideLabel(value) ?: return null
    if (label != value || isAppRequest(label) || isMapRequest(label) || guideCommand(label) != null) return null
    val key = label.lowercase()
    if (key in settingsLabels) return label
    if (key in reference || extraRequest.containsMatchIn(key) || suggestCommand(label) != null) return null
    return label
}

internal fun guideMark(text: String): GuideMark? = parseMark(text, ::markLabel)

internal data class GuideNote(val text: String, override val label: String? = null) : GuideAnnotation

// Only explicit screen notes, never an instruction to type into the app.
private const val literal = """(“[^”]{1,64}”|"[^"]{1,64}"|「[^」]{1,64}」)"""
private val nearbyNotes = listOf(
    """(?:write|show|put) +$literal +(?:near|beside|next +to) +(.+)""",
    """escribe +$literal +(?:junto +a|cerca +de) +(.+)""",
    """écris +$literal +(?:près +de|à +côté +de) +(.+)""",
    """schreibe? +$literal +neben +(.+)"""
).map { Regex(it, RegexOption.IGNORE_CASE) }
private val labelFirstNotes = listOf(
    """label +(.+?) +$literal""",
    """在 *(.+?) *旁(?:边)? *写 *$literal""",
    """(.+?) *の横に *$literal *と書いて"""
).map { Regex(it, RegexOption.IGNORE_CASE) }
private val screenNote = Regex("""(?:write +$literal +on +(?:the +)?screen|overlay +$literal)""",
    RegexOption.IGNORE_CASE)

internal fun screenAnnotation(text: String): GuideAnnotation? {
    if (text.length !in 1..180 || text.any { it.isISOControl() }) return null
    guideMark(text)?.let { return it }
    val request = text.trim(' ').trimEnd('.', '。', '!', '！', '?', '？')
    fun note(quoted: String, target: String? = null): GuideNote? {
        val name = target?.let { markLabel(it.trim(' ')) ?: return null }
        val body = quoted.drop(1).dropLast(1)
        // Use the same private-data and control-word exclusions as screen labels.
        val clean = body.trimEnd('.', '。', '!', '！', '?', '？')
        if (guideLabel(clean) != clean || body.length - clean.length > 1) return null
        return GuideNote(body, name)
    }
    for (form in nearbyNotes) {
        val (body, name) = form.matchEntire(request)?.destructured ?: continue
        return note(body, name)
    }
    for (form in labelFirstNotes) {
        val (name, body) = form.matchEntire(request)?.destructured ?: continue
        return note(body, name)
    }
    val match = screenNote.matchEntire(request) ?: return null
    return note(match.groupValues[1].ifEmpty { match.groupValues[2] })
}
