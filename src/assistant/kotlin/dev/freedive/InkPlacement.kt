package dev.freedive

internal data class InkBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

// Find the nearest free rectangle, not just the first matching corner. Between
// two obstacle edges the same vertical gaps are available, so only the ideal x
// and the edges can be optimal. Screen and obstacle coordinates are in px.
internal fun inkPlacement(
    safe: InkBox, width: Int, height: Int, anchor: InkBox?, occupied: List<InkBox>, gap: Int
): InkBox? {
    if (width !in 1..safe.width || height !in 1..safe.height || gap < 0) return null
    val focus = anchor ?: safe
    if (focus.width <= 0 || focus.height <= 0 || focus.left < safe.left || focus.top < safe.top ||
        focus.right > safe.right || focus.bottom > safe.bottom) return null
    val idealX = focus.left + (focus.width - width) / 2
    val idealY = focus.top + (focus.height - height) / 2
    val blocks = (occupied + listOfNotNull(anchor))
        .filter { it.right > it.left && it.bottom > it.top }.distinct().sortedBy { it.top }
    val columns = mutableSetOf(idealX.coerceIn(safe.left, safe.right - width))
    for (block in blocks) {
        columns += block.left - gap - width
        columns += block.right + gap
    }
    var closest: InkBox? = null
    var score = Long.MAX_VALUE
    for (x in columns) {
        if (x !in safe.left..safe.right - width) continue
        var floor = safe.top
        fun consider(ceiling: Int) {
            if (ceiling - floor < height) return
            val y = idealY.coerceIn(floor, ceiling - height)
            val dx = x.toLong() - idealX
            val dy = y.toLong() - idealY
            val distance = dx * dx + dy * dy
            if (distance < score) {
                score = distance
                closest = InkBox(x, y, x + width, y + height)
            }
        }
        for (block in blocks) {
            if (x >= block.right + gap || x + width <= block.left - gap) continue
            consider(minOf(safe.bottom, block.top - gap))
            floor = maxOf(floor, block.bottom + gap)
            if (floor > safe.bottom - height) break
        }
        consider(safe.bottom)
    }
    return closest
}
