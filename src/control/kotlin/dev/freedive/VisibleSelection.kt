package dev.freedive

internal data class SelectionSource(val windowId: Int, val packageName: String)

internal data class SelectionCollection(val node: ControlNode, val rows: Int, val columns: Int)

internal data class SelectionEvidence(
    val node: ControlNode,
    val collection: SelectionCollection,
    val row: Int,
    val column: Int,
    val bounds: List<Int>,
    val selected: Boolean
)

internal fun selectableLabel(label: String) = controlLabel(label) == label &&
    label.any(Char::isLetter) && !consequentialControl(label)

internal data class SelectionAnswer(val target: SelectionEvidence, val peers: List<SelectionEvidence>)

internal fun SelectionCollection.complete(members: List<SelectionEvidence?>): List<SelectionEvidence>? {
    val peers = members.filterNotNull()
    if (peers.size != members.size || peers.size.toLong() != rows.toLong() * columns ||
        peers.map { it.row to it.column }.toSet().size != peers.size || peers.count { it.selected } != 1) return null
    return peers.sortedWith(compareBy(SelectionEvidence::row, SelectionEvidence::column))
}

// Retain peer metadata, but no names other than the user's exact query.
internal class SelectionProbe(label: String) {
    private val key = label.lowercase()
    private val groups = mutableMapOf<SelectionCollection, MutableList<SelectionEvidence?>>()
    private var seen = false
    private var match: SelectionEvidence? = null

    fun record(names: List<CharSequence?>, group: SelectionCollection?, evidence: SelectionEvidence?) {
        if (group != null) groups.getOrPut(group) { mutableListOf() }.add(evidence)
        val named = names.filterNotNull().filterNot { it.isBlank() }
        if (named.none { controlLabel(it)?.lowercase() == key }) return
        match = evidence?.takeUnless { seen || named.any { controlLabel(it)?.lowercase() != key } }
        seen = true
    }

    fun answer(): SelectionAnswer? {
        val target = match ?: return null
        val members = groups[target.collection] ?: return null
        return SelectionAnswer(target, target.collection.complete(members) ?: return null)
    }
}
