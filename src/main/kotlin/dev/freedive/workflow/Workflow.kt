package dev.freedive.workflow

/**
 * A user-defined workflow. Pure data: it carries no code and no permissions of its own.
 * What a step is allowed to do is decided by [ActionRegistry], never by the workflow file.
 */
data class Workflow(
    val id: String,
    val name: String,
    val inputs: List<String>,
    val steps: List<Step>,
)

data class Step(
    val id: String,
    val action: String,
    val args: Map<String, String> = emptyMap(),
    /** Store the action's output in this variable for later steps. */
    val saveAs: String? = null,
    val onError: OnError = OnError.STOP,
    /** Run this step only if the condition holds; otherwise it is skipped. */
    val runIf: Condition? = null,
)

enum class OnError { STOP, CONTINUE }

enum class Op { EQUALS, NOT_EQUALS, CONTAINS }

data class Condition(val variable: String, val op: Op, val value: String) {
    fun test(actual: String): Boolean = when (op) {
        Op.EQUALS -> actual == value
        Op.NOT_EQUALS -> actual != value
        Op.CONTAINS -> actual.contains(value, ignoreCase = true)
    }
}

/** `{{name}}` substitution. Single pass: variable values are never expanded again. */
object Templates {
    private val REF = Regex("""\{\{([A-Za-z_][A-Za-z0-9_]*)\}\}""")

    fun refs(text: String): Set<String> =
        REF.findAll(text).map { it.groupValues[1] }.toSet()

    /** Returns null if any referenced variable is missing. */
    fun render(text: String, vars: Map<String, String>): String? {
        var missing = false
        val out = REF.replace(text) { m ->
            vars[m.groupValues[1]] ?: run { missing = true; "" }
        }
        return if (missing) null else out
    }
}
