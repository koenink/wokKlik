package dev.freedive

// Only complete rows may reach Pip's paper. The final action still needs a full parse.
internal class InkStream(private val emit: (List<InkStroke>) -> Unit) {
    private val drawing = InkDrawing.Builder()
    private val pending = StringBuilder()
    private var prefix = FIRST
    private var remaining = AGENT_REPLY_LIMIT

    fun feed(delta: String) {
        var rows: MutableList<InkStroke>? = null
        for (c in delta) {
            if (remaining == 0) break
            remaining--
            if (c != ']') {
                pending.append(c)
                continue
            }
            val stroke = readStroke()
            pending.setLength(0)
            // An outer closing bracket or a malformed row ends the preview stream.
            if (stroke == null) {
                remaining = 0
                break
            }
            prefix = NEXT
            if (rows == null) rows = mutableListOf()
            rows.add(stroke)
        }
        // One UI update even when a provider sends the whole page at once.
        rows?.let(emit)
    }

    private fun readStroke(): InkStroke? {
        val start = prefix.find(pending)?.range?.last ?: return null
        val values = pending.substring(start + 1).split(',', limit = InkDrawing.MAX_ROW + 1)
        if (values.size > InkDrawing.MAX_ROW) return null
        return drawing.add(values.map {
            val token = it.trim(' ', '\t', '\r', '\n')
            if (!INTEGER.matches(token)) return null
            token.toInt()
        })
    }

    private companion object {
        const val WS = """[ \t\r\n]*"""
        val FIRST = Regex("""^$WS\{$WS"draw"$WS:$WS\[$WS\[""")
        val NEXT = Regex("""^$WS,$WS\[""")
        val INTEGER = Regex("""0|[1-9][0-9]{0,2}""")
    }
}
