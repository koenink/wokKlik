package dev.freedive

private fun ControlTarget.isIcon() = available && clickable && (longClickable || draggable) &&
    !editor && checked == null && !scrollable && right > left && bottom > top

// Require an icon group in All Apps. A lone shortcut can have any name.
internal fun ControlScreen.launcherIcon(label: String, labels: Set<String>): ControlTarget? {
    if (requiresPerson() || editorSizes.any { it > 0 }) return null
    val icon = targets.singleOrNull { it.clickable && it.label.equals(label, true) } ?: return null
    if (!icon.isIcon() || icon.label !in labels) return null
    val parent = icon.node.path.substringBeforeLast('.', "")
    return icon.takeIf {
        parent.isNotEmpty() && targets.any { other ->
            other !== icon && other.isIcon() && other.label in labels &&
                other.node.path.substringBeforeLast('.', "") == parent
        }
    }
}

// A launcher can contain widgets with their own lists. Only page through a list of app icons.
internal fun ControlScreen.launcherList(labels: Set<String>): ControlTarget? {
    if (requiresPerson() || editorSizes.any { it > 0 }) return null
    return targets.singleOrNull { row ->
        row.available && !row.editor && ScrollDirection.DOWN in row.scrollActions &&
            targets.asSequence().filter {
                it.node.path.startsWith(row.node.path + ".") && it.isIcon() && it.label in labels
            }.map { it.label }.distinct().take(2).count() == 2
    }
}
