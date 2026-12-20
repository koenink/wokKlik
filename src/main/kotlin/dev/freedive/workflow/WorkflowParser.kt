package dev.freedive.workflow

import org.json.JSONException
import org.json.JSONObject

sealed class ParseResult {
    data class Ok(val workflow: Workflow) : ParseResult()
    data class Err(val errors: List<String>) : ParseResult()
}

/**
 * Parses and validates workflow JSON (schema 1). Collects every problem instead of stopping
 * at the first, so a user editing a file sees all errors at once.
 */
object WorkflowParser {
    const val SCHEMA = 1
    const val MAX_STEPS = 50

    private val IDENT = Regex("[A-Za-z_][A-Za-z0-9_]*")
    private val ID = Regex("[A-Za-z0-9_-]+")

    fun parse(json: String, registry: ActionRegistry): ParseResult {
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            return ParseResult.Err(listOf("invalid JSON: ${e.message}"))
        }

        val errors = mutableListOf<String>()
        if (root.optInt("schema", -1) != SCHEMA) errors += "schema must be $SCHEMA"

        val id = root.optString("id", "").trim()
        if (!ID.matches(id)) errors += "id must use letters, digits, '_' or '-'"

        val inputs = mutableListOf<String>()
        root.optJSONArray("inputs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val name = arr.optString(i, "")
                if (!IDENT.matches(name)) errors += "inputs[$i] is not a valid name"
                else if (name in inputs) errors += "duplicate input '$name'"
                else inputs += name
            }
        }

        val defined = inputs.toMutableSet()
        val steps = mutableListOf<Step>()
        val stepsJson = root.optJSONArray("steps")

        if (stepsJson == null || stepsJson.length() == 0) {
            errors += "steps must be a non-empty array"
        } else if (stepsJson.length() > MAX_STEPS) {
            errors += "too many steps (max $MAX_STEPS)"
        } else {
            val seen = mutableSetOf<String>()
            for (i in 0 until stepsJson.length()) {
                val where = "steps[$i]"
                val o = stepsJson.optJSONObject(i)
                if (o == null) {
                    errors += "$where must be an object"
                    continue
                }

                val stepId = o.optString("id", "").trim()
                if (!ID.matches(stepId)) errors += "$where: invalid id"
                else if (!seen.add(stepId)) errors += "$where: duplicate step id '$stepId'"

                val action = o.optString("action", "")
                val spec = registry[action]
                if (spec == null) errors += "$where: unknown action '$action'"

                val args = linkedMapOf<String, String>()
                o.optJSONObject("args")?.let { a ->
                    for (key in a.keys()) args[key] = a.optString(key, "")
                }

                if (spec != null) {
                    for (r in spec.required) {
                        if (r !in args) errors += "$where: missing required argument '$r'"
                    }
                    for (k in args.keys) {
                        if (k !in spec.required && k !in spec.optional) {
                            errors += "$where: unknown argument '$k'"
                        }
                    }
                }

                for ((k, v) in args) {
                    for (ref in Templates.refs(v)) {
                        if (ref !in defined) errors += "$where: undefined variable '$ref' in '$k'"
                    }
                }

                var runIf: Condition? = null
                o.optJSONObject("runIf")?.let { c ->
                    val variable = c.optString("var", "")
                    val op = when (c.optString("op", "")) {
                        "equals" -> Op.EQUALS
                        "not_equals" -> Op.NOT_EQUALS
                        "contains" -> Op.CONTAINS
                        else -> null
                    }
                    if (variable !in defined) errors += "$where: runIf uses undefined variable '$variable'"
                    if (op == null) {
                        errors += "$where: runIf op must be equals, not_equals or contains"
                    } else {
                        runIf = Condition(variable, op, c.optString("value", ""))
                    }
                }

                val onError = when (o.optString("onError", "stop")) {
                    "stop" -> OnError.STOP
                    "continue" -> OnError.CONTINUE
                    else -> {
                        errors += "$where: onError must be stop or continue"
                        OnError.STOP
                    }
                }

                val saveAs = if (o.has("saveAs")) o.optString("saveAs", "") else null
                if (saveAs != null) {
                    if (IDENT.matches(saveAs)) defined += saveAs
                    else errors += "$where: invalid saveAs name"
                }

                steps += Step(stepId, action, args, saveAs, onError, runIf)
            }
        }

        if (errors.isNotEmpty()) return ParseResult.Err(errors)
        val name = root.optString("name", "").ifBlank { id }
        return ParseResult.Ok(Workflow(id, name, inputs, steps))
    }
}
