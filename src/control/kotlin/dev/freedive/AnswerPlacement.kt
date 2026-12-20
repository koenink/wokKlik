package dev.freedive

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal val InkBox.centerX get() = left + width / 2
internal val InkBox.centerY get() = top + height / 2

internal fun InkBox.fit(x: Int, y: Int, width: Int, height: Int): InkBox {
    val x0 = x.coerceIn(left, right - width)
    val y0 = y.coerceIn(top, bottom - height)
    return InkBox(x0, y0, x0 + width, y0 + height)
}

internal fun InkBox.overlap(other: InkBox): Int {
    val w = min(right, other.right) - max(left, other.left)
    val h = min(bottom, other.bottom) - max(top, other.top)
    return if (w > 0 && h > 0) w * h else 0
}

internal fun InkBox.clearOfKeyboard(keyboard: InkBox, minWidth: Int, minHeight: Int): InkBox? {
    if (overlap(keyboard) == 0) return this
    return listOf(
        copy(bottom = keyboard.top), copy(top = keyboard.bottom),
        copy(right = keyboard.left), copy(left = keyboard.right)
    ).filter { it.width >= minWidth && it.height >= minHeight }.maxByOrNull { it.width * it.height }
}

// Keep geometry only. All coordinates stay on the phone.
internal class AnswerPlacement(screen: AgentScreen?, anchorId: Int?) {
    private data class Region(val box: InkBox, val weight: Int)
    private fun ControlTarget.box() = InkBox(left, top, right, bottom)
    private val anchor = anchorId?.let { screen?.item(it)?.target?.box() }
    private val images = screen?.source?.targets.orEmpty()
        .filter { it.node.className == "android.widget.ImageView" }
        .map { it.box() }
    private val regions = screen?.source?.targets.orEmpty().mapNotNull { target ->
        val box = target.box()
        if (box.width <= 0 || box.height <= 0 || box == anchor) return@mapNotNull null
        val weight = when {
            target.selected || target.editor -> 6
            target.clickable || target.checked != null -> 3
            target.scrollable -> return@mapNotNull null
            else -> 2
        }
        Region(box, weight)
    }

    // Photo viewers often report the entire window as the picture, including letterboxing.
    private fun focus(area: InkBox): InkBox? {
        val photo = images.firstOrNull { it.overlap(area) >= 0.8 * area.width * area.height }
        if (photo == null || anchor != null && anchor != photo) return anchor
        return if (area.height > area.width) area.copy(top = area.top + area.height / 3, bottom = area.bottom - area.height / 3)
        else area.copy(left = area.left + area.width / 3, right = area.right - area.width / 3)
    }

    // Let a long reply scroll before covering the label being explained.
    fun maxWidth(area: InkBox, minimum: Int, minHeight: Int, gap: Int): Int {
        val row = focus(area) ?: return area.width
        if (row.top - area.top >= minHeight + gap || area.bottom - row.bottom >= minHeight + gap) return area.width
        val side = max(row.left - area.left, area.right - row.right) - gap
        return if (side in minimum..area.width) side else area.width
    }

    fun maxHeight(area: InkBox, width: Int, minimum: Int, gap: Int): Int {
        val row = focus(area) ?: return area.height
        if (row.left - area.left >= width + gap || area.right - row.right >= width + gap) return area.height
        return (max(row.top - area.top, area.bottom - row.bottom) - gap).coerceIn(minimum, area.height)
    }

    fun place(area: InkBox, width: Int, height: Int, gap: Int): InkBox {
        val anchor = focus(area)
        inkPlacement(area, width, height, anchor, regions.map { it.box }, gap)?.let { return it }

        // On a dense screen prefer covering plain text over an input or selected control.
        val x = (anchor?.centerX ?: area.centerX) - width / 2
        val y = anchor?.bottom?.plus(gap) ?: (area.top + (area.height - height) * 3 / 5)
        var best = area.fit(x, y, width, height)
        var leastCovered = Int.MAX_VALUE
        var cost = Double.POSITIVE_INFINITY
        val size = width.toDouble() * height
        fun tryAt(left: Int, top: Int) {
            val card = area.fit(left, top, width, height)
            val covered = anchor?.overlap(card) ?: 0
            if (covered > leastCovered) return
            var score = (abs(card.left - x) + abs(card.top - y)) * 0.04 / (area.width + area.height)
            for (region in regions) {
                if (covered == leastCovered && score >= cost) return
                val overlap = card.overlap(region.box)
                if (overlap > 0) {
                    val regionSize = region.box.width.toDouble() * region.box.height
                    score += region.weight * overlap.toDouble() / min(size, regionSize)
                }
            }
            if (covered < leastCovered || score < cost) {
                leastCovered = covered
                best = card
                cost = score
            }
        }

        if (anchor != null) {
            tryAt(x, y)
            tryAt(x, anchor.top - gap - height)
            tryAt(anchor.left - gap - width, anchor.centerY - height / 2)
            tryAt(anchor.right + gap, anchor.centerY - height / 2)
        }
        // Bound work even with a dense tree or a tablet-sized window.
        for (col in 0..6) for (row in 0..10) {
            tryAt(area.left + (area.width - width) * col / 6, area.top + (area.height - height) * row / 10)
        }
        return best
    }
}
