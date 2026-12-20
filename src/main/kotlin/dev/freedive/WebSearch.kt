package dev.freedive

enum class SearchSite(val label: String) { GOOGLE("Google"), YOUTUBE("YouTube") }

data class WebSearch(val site: SearchSite, val query: String) : PhoneTask {
    override val title get() = "${site.label} search for ‘$query’"
    internal val command get() = "Search ${site.label} for $query"
}

private val namedSearch = Regex(
    """(?:search (google|youtube) for|(?:open|go to) (google|youtube) and search(?: for)?) +(.+)""",
    RegexOption.IGNORE_CASE
)
private val siteSuffix = Regex(
    """(?:search(?: for)?|look (?:up|for)|find|show me) +(.+?) +on +(google|youtube)""", RegexOption.IGNORE_CASE
)
private val googleSearch = Regex(
    """(?:google|search(?: the web)?(?: for)?|look up) +(.+)""", RegexOption.IGNORE_CASE
)
private val chineseSearch = Regex("""请?(?:在 *(Google|YouTube|谷歌) *上?)?搜索 *(.+)""", RegexOption.IGNORE_CASE)

// Never send an app-scoped request or a second instruction to web search.
private val otherScope = Regex(
    """^(?:for|the web|here|this|my|in|on|maps|google|youtube|contacts|settings|files|messages|photos|emails?)\b""" +
        """|\b(?:here|in this app|in my|on my|on|instead|actually|tap|click|scroll|type|press|forget|scratch|""" +
        """never mind|password|passcode|otp|pin|token|secret|api key)\b|\b\d(?:[ -]*\d){5}""" +
        """|本应用|当前应用|此应用|这里|密码|验证码|算了|改成|点击|输入|滚动|撤销|をタップ|しない|やめて""",
    RegexOption.IGNORE_CASE
)

internal fun validWebQuery(query: String) = requestedLabel(query) != null &&
    query.any(Char::isLetter) && !otherScope.containsMatchIn(query)

internal fun webSearch(phrase: String, requireSite: Boolean = false): WebSearch? {
    fun request(site: String, text: String): WebSearch? {
        val query = text.trim().removeSurrounding("\"").removeSurrounding("“", "”")
        if (!validWebQuery(query)) return null
        val target = if (site.equals("youtube", true)) SearchSite.YOUTUBE else SearchSite.GOOGLE
        return WebSearch(target, query)
    }
    namedSearch.matchEntire(phrase)?.destructured?.let { (site, opened, query) ->
        return request(site.ifEmpty { opened }, query)
    }
    siteSuffix.matchEntire(phrase)?.destructured?.let { (query, site) -> return request(site, query) }
    chineseSearch.matchEntire(phrase)?.destructured?.let { (site, query) ->
        if (requireSite && site.isEmpty()) return null
        return request(site, query)
    }
    if (requireSite && !phrase.startsWith("google ", ignoreCase = true)) return null
    val query = googleSearch.matchEntire(phrase)?.groupValues?.get(1) ?: return null
    return request("Google", query)
}
