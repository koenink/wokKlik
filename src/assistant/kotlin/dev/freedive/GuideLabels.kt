package dev.freedive

private val fields = Regex(
    "edit_?text|text_?input|autocompletetext|text_?field|webview|numberpicker|password|passcode|passphrase|" +
        "credential|pin_?(entry|input|field|code|view)|otp|security_?code|card_?number|cvv|cvc|secret|token|" +
        "user_?name|e_?mail|phone_?number|message_?body|verifi(cation|er)_?code|one_?time|credit_?card|address|" +
        "recovery|security_?answer|seed_?phrase|backup_?code|private_?key",
    RegexOption.IGNORE_CASE
)

// Inspect field metadata before reading any text from this subtree.
internal fun isGuideField(className: String?, id: String?, inputType: Int): Boolean =
    inputType != 0 || fields.containsMatchIn(className.orEmpty()) ||
        fields.containsMatchIn(id.orEmpty()) || id.equals("pin", true)

private val shape = Regex("""[\p{L}][\p{L}\p{M}\p{N}\p{Pd} ’'&_]{0,79}""")
private val blocked = Regex(
    """\p{N}{4}|\b(password|passcode|pin|token|secret|credential|code|card number|""" +
        """ignore|open|launch|tap|delete|send|buy|pay|cancel|confirm|stop|speak|find|labels)\b""" +
        """|密码|口令|验证码|银行卡|身份证|密钥|忽略|打开|点击|删除|发送|支付|购买|取消|确认|停止|说话|查找""",
    RegexOption.IGNORE_CASE
)

internal fun guideLabel(value: CharSequence?): String? {
    if (value == null || value.length !in 1..80) return null
    return value.toString().trim().takeIf { shape.matches(it) && !blocked.containsMatchIn(it) }
}

internal data class GuideChoice(val label: String, val count: Int)

private const val PAGE_SIZE = 8

internal data class GuidePage(val choices: List<GuideChoice>, val offset: Int, val total: Int) {
    val end = offset + choices.size
    val previous = (offset - PAGE_SIZE).takeIf { it >= 0 }
    val next = end.takeIf { it < total }
}

internal fun guideChoices(labels: List<String>, filter: String, offset: Int = 0): GuidePage {
    if (filter.length > 80) return GuidePage(emptyList(), 0, 0)
    val query = filter.trim()
    val counts = sortedMapOf<String, Int>(String.CASE_INSENSITIVE_ORDER)
    val matches = mutableListOf<String>()
    for (label in labels) {
        if (!label.contains(query, ignoreCase = true)) continue
        val count = counts[label] ?: 0
        if (count == 0) matches += label
        counts[label] = count + 1
    }
    // Rank and count the entire snapshot before slicing it into pages.
    val start = offset.takeIf { it in matches.indices && it % PAGE_SIZE == 0 } ?: 0
    val choices = matches.sortedBy {
        when {
            it.equals(query, true) -> 0
            it.startsWith(query, true) -> 1
            else -> 2
        }
    }.drop(start).take(PAGE_SIZE).map { GuideChoice(it, counts.getValue(it)) }
    return GuidePage(choices, start, matches.size)
}
