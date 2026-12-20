package dev.freedive

private val ControlTarget.parentPath get() = node.path.substringBeforeLast('.', "")
private val durationCell = Regex("""[0-9]{1,2}:[0-5][0-9](?::[0-5][0-9])?""")
private val rowNumber = Regex("""[0-9]{2}""")

private val durationRoles = setOf("duration", "track duration", "runtime", "duración", "durée", "dauer", "时长", "時長", "演奏時間")
private fun String.isDurationRole() = trim().lowercase() in durationRoles

private fun String.labelledDuration(): String? {
    val colon = indexOfFirst { it == ':' || it == '：' }
    if (colon <= 0 || !substring(0, colon).isDurationRole()) return null
    return substring(colon + 1).trim()
}

internal fun ControlScreen.rowAnswer(step: ControlStep.ReadRow): String? {
    val row = readRow(step.label) ?: return null
    if (!step.durationOnly) return row.joinToString(" · ")

    // A clock-shaped value might be a preview, offset or schedule. Require the role in this row.
    // Keep the original row order: never pair a role and value across the requested title.
    val titleIndex = row.indexOfFirst { it.equals(step.label, ignoreCase = true) }
    if (titleIndex != 0 && (titleIndex != 1 || !rowNumber.matches(row.first()))) return null
    val fields = row.drop(titleIndex + 1)
    val firstField = fields.firstOrNull() ?: return null
    if (fields.count { it.isDurationRole() || it.labelledDuration() != null } != 1) return null
    firstField.labelledDuration()?.let { value ->
        if (fields.any(durationCell::matches)) return null
        return value.takeIf(durationCell::matches)
    }
    return fields.getOrNull(1)?.takeIf {
        fields.size == 2 && firstField.isDurationRole() && durationCell.matches(it)
    }
}

private fun ControlTarget.readableCell() =
    available && !editor && !actionable && checked == null && caption == null &&
        node.className == "android.widget.TextView" && left < right && top < bottom &&
        controlLabel(label) == label

internal fun ControlScreen.readRow(label: String): List<String>? {
    val anchor = resolve(ControlStep.Point(label)) ?: return null
    val parent = anchor.parentPath
    if (parent.isEmpty() || !anchor.readableCell()) return null

    // Android may expose several rows as children of one list.
    val cells = targets.filter { it.parentPath == parent && it.top < anchor.bottom && it.bottom > anchor.top }
    if (cells.size < 2 || cells.any { !it.readableCell() }) return null
    val first = cells.first().node.path.substringAfterLast('.').toIntOrNull() ?: return null
    if (cells.indices.any { cells[it].node.path != "$parent.${first + it}" }) return null

    val band = cells.maxOf { it.top } until cells.minOf { it.bottom }
    if (cells.any { (it.top + it.bottom) / 2 !in band }) return null
    val row = cells.sortedBy { it.left }
    for ((previous, next) in row.zipWithNext()) {
        val gap = next.left - previous.right
        if (gap !in 0..maxOf(previous.bottom - previous.top, next.bottom - next.top)) return null
    }

    // Separate cells can form a private number when read together.
    val values = row.map { it.label }
    return values.takeIf { controlLabel(it.joinToString(" ")) != null }
}
