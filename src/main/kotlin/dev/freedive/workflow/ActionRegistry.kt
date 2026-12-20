package dev.freedive.workflow

/**
 * Describes one action a workflow may use.
 *
 * [mutating] actions change something (open, tap, type, start a timer). The runner ALWAYS asks
 * for confirmation before running them. Workflow files cannot turn that off.
 */
data class ActionSpec(
    val name: String,
    val required: Set<String> = emptySet(),
    val optional: Set<String> = emptySet(),
    val mutating: Boolean,
)

class ActionRegistry(specs: Collection<ActionSpec>) {
    private val byName: Map<String, ActionSpec> = specs.associateBy { it.name }

    init {
        require(byName.size == specs.size) { "duplicate action names in registry" }
    }

    operator fun get(name: String): ActionSpec? = byName[name]

    companion object {
        /**
         * Starter set. NOTE: names are placeholders chosen from the README's feature list.
         * Align them with the real Control actions when wiring the adapter.
         */
        fun default() = ActionRegistry(
            listOf(
                ActionSpec("open_app", required = setOf("name"), mutating = true),
                ActionSpec("tap", required = setOf("target"), mutating = true),
                ActionSpec("type_text", required = setOf("target", "text"), mutating = true),
                ActionSpec("start_timer", required = setOf("seconds"), optional = setOf("label"), mutating = true),
                ActionSpec("scroll", required = setOf("direction"), mutating = false),
                ActionSpec("find_label", required = setOf("label"), mutating = false),
                ActionSpec("read_row", required = setOf("label"), mutating = false),
                ActionSpec("read_screen", mutating = false),
                ActionSpec("calc", required = setOf("expression"), mutating = false),
                ActionSpec("show_result", required = setOf("text"), mutating = false),
            ),
        )
    }
}
