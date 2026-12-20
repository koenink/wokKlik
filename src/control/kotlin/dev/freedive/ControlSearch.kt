package dev.freedive

import dev.freedive.ControlStep.Search
import dev.freedive.ControlStep.Tap
import dev.freedive.ControlStep.Type

private val openSearch = setOf("search", "搜索", "buscar", "rechercher", "suchen", "検索")
private val submitSearch = openSearch + setOf("find", "查找")

internal fun ControlScreen.searchButton(opening: Boolean): ControlTarget? {
    val labels = if (opening) openSearch else submitSearch
    val button = targets.singleOrNull { it.clickable && it.label.lowercase() in labels } ?: return null
    return button.takeIf { it.checked == null && it.caption == null && resolve(Tap(it.label)) == it }
}

// Resolve the form only after it appears. Never choose among multiple editors.
internal fun ControlScreen.searchSteps(request: Search, canOpen: Boolean): List<ControlStep>? {
    if (controlLabel(request.text) != request.text || request.text.length > MAX_ENTRY) return null
    val fields = targets.filter { it.editor }
    val button = searchButton(opening = fields.isEmpty()) ?: return null
    val tap = Tap(button.label)
    if (fields.isEmpty()) return if (canOpen) listOf(tap, request) else null
    val field = fields.singleOrNull() ?: return null
    if (controlLabel(field.label) == null || field.checked != null) return null
    val entry = Type(field.label, request.text)
    return if (resolve(entry) == field) listOf(entry, tap) else null
}
