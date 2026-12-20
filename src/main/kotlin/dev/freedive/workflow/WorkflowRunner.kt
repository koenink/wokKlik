package dev.freedive.workflow

/** Bridge to the app's real actions (Accessibility taps, app launch, ...). Implement in the app. */
interface ActionExecutor {
    fun execute(action: String, args: Map<String, String>): ActionResult
}

data class ActionResult(val ok: Boolean, val output: String = "", val error: String? = null)

/** Asks the user to approve a state-changing step. Return false to stop the workflow. */
fun interface Confirmer {
    fun confirm(stepId: String, description: String): Boolean
}

enum class RunStatus { COMPLETED, STOPPED_BY_USER, FAILED, CANCELLED }
enum class StepStatus { OK, SKIPPED, DECLINED, FAILED }

data class StepLog(val stepId: String, val status: StepStatus, val message: String? = null)

data class RunResult(
    val status: RunStatus,
    val log: List<StepLog>,
    val variables: Map<String, String>,
    val error: String? = null,
)

/**
 * Runs a validated [Workflow] step by step.
 *
 * Safety rules enforced here, regardless of what the workflow file says:
 *  - unknown actions and missing arguments fail the run;
 *  - every [ActionSpec.mutating] step needs a fresh confirmation;
 *  - cancellation is checked before each step and again after confirmation;
 *  - variable values are substituted once and never re-interpreted as templates.
 *
 * Blocking by design. Call it off the main thread; the [Confirmer] may block on UI.
 */
class WorkflowRunner(
    private val registry: ActionRegistry,
    private val executor: ActionExecutor,
    private val confirmer: Confirmer,
    private val isCancelled: () -> Boolean = { false },
) {
    fun run(workflow: Workflow, inputs: Map<String, String> = emptyMap()): RunResult {
        val log = mutableListOf<StepLog>()
        val vars = mutableMapOf<String, String>()

        for (name in workflow.inputs) {
            val value = inputs[name] ?: return RunResult(
                RunStatus.FAILED, log, vars, "missing input '$name'",
            )
            vars[name] = value
        }

        for (step in workflow.steps) {
            if (isCancelled()) return RunResult(RunStatus.CANCELLED, log, vars)

            val cond = step.runIf
            if (cond != null) {
                val actual = vars[cond.variable]
                if (actual == null || !cond.test(actual)) {
                    log += StepLog(step.id, StepStatus.SKIPPED)
                    continue
                }
            }

            val spec = registry[step.action]
                ?: return failed(log, vars, step, "unknown action '${step.action}'")

            val args = LinkedHashMap<String, String>()
            for ((key, template) in step.args) {
                args[key] = Templates.render(template, vars)
                    ?: return failed(log, vars, step, "unresolved variable in '$key'")
            }
            for (required in spec.required) {
                if (required !in args) {
                    return failed(log, vars, step, "missing required argument '$required'")
                }
            }

            if (spec.mutating && !confirmer.confirm(step.id, describe(step.action, args))) {
                log += StepLog(step.id, StepStatus.DECLINED)
                return RunResult(RunStatus.STOPPED_BY_USER, log, vars)
            }
            if (isCancelled()) return RunResult(RunStatus.CANCELLED, log, vars)

            val result = try {
                executor.execute(step.action, args)
            } catch (e: Exception) {
                ActionResult(ok = false, error = e.message ?: e.javaClass.simpleName)
            }

            if (result.ok) {
                log += StepLog(step.id, StepStatus.OK, result.output)
                step.saveAs?.let { vars[it] = result.output }
            } else {
                log += StepLog(step.id, StepStatus.FAILED, result.error)
                if (step.onError == OnError.STOP) {
                    return RunResult(RunStatus.FAILED, log, vars, result.error)
                }
            }
        }
        return RunResult(RunStatus.COMPLETED, log, vars)
    }

    private fun failed(
        log: MutableList<StepLog>,
        vars: Map<String, String>,
        step: Step,
        message: String,
    ): RunResult {
        log += StepLog(step.id, StepStatus.FAILED, message)
        return RunResult(RunStatus.FAILED, log, vars, message)
    }

    private fun describe(action: String, args: Map<String, String>): String =
        if (args.isEmpty()) action
        else action + " " + args.entries.joinToString(", ") { "${it.key}=${it.value}" }
}
