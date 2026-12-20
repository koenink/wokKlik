package dev.freedive.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeExecutor(
    private val results: Map<String, ActionResult> = emptyMap(),
) : ActionExecutor {
    val calls = mutableListOf<Pair<String, Map<String, String>>>()

    override fun execute(action: String, args: Map<String, String>): ActionResult {
        calls += action to args
        return results[action] ?: ActionResult(ok = true, output = "ok:$action")
    }
}

private val registry = ActionRegistry.default()
private val allow = Confirmer { _, _ -> true }
private val deny = Confirmer { _, _ -> false }
private val neverAsked = Confirmer { id, _ -> error("unexpected confirmation for $id") }

class WorkflowParserTest {

    private val valid = """
        {
          "schema": 1, "id": "find-song", "name": "Find song", "inputs": ["song"],
          "steps": [
            {"id": "open", "action": "open_app", "args": {"name": "Playlists"}},
            {"id": "read", "action": "read_row", "args": {"label": "{{song}}"}, "saveAs": "row"},
            {"id": "show", "action": "show_result", "args": {"text": "{{row}}"}}
          ]
        }
    """.trimIndent()

    private fun errorsOf(json: String): List<String> =
        (WorkflowParser.parse(json, registry) as ParseResult.Err).errors

    @Test
    fun `accepts a valid workflow`() {
        val result = WorkflowParser.parse(valid, registry)
        assertTrue(result is ParseResult.Ok)
        assertEquals(3, (result as ParseResult.Ok).workflow.steps.size)
    }

    @Test
    fun `rejects unknown action`() {
        val json = """{"schema":1,"id":"x","steps":[{"id":"a","action":"format_disk"}]}"""
        assertTrue(errorsOf(json).any { it.contains("unknown action") })
    }

    @Test
    fun `rejects undefined variable`() {
        val json = """{"schema":1,"id":"x","steps":[
            {"id":"a","action":"show_result","args":{"text":"{{nope}}"}}]}"""
        assertTrue(errorsOf(json).any { it.contains("undefined variable") })
    }

    @Test
    fun `rejects variable used before it is saved`() {
        val json = """{"schema":1,"id":"x","steps":[
            {"id":"a","action":"show_result","args":{"text":"{{later}}"}},
            {"id":"b","action":"read_screen","saveAs":"later"}]}"""
        assertTrue(errorsOf(json).any { it.contains("undefined variable") })
    }

    @Test
    fun `rejects duplicate step ids and missing arguments`() {
        val json = """{"schema":1,"id":"x","steps":[
            {"id":"a","action":"read_screen"},
            {"id":"a","action":"tap"}]}"""
        val errors = errorsOf(json)
        assertTrue(errors.any { it.contains("duplicate step id") })
        assertTrue(errors.any { it.contains("missing required argument") })
    }

    @Test
    fun `rejects bad json and wrong schema`() {
        assertTrue(errorsOf("not json").any { it.contains("invalid JSON") })
        assertTrue(errorsOf("""{"schema":2,"id":"x","steps":[]}""").any { it.contains("schema") })
    }
}

class WorkflowRunnerTest {

    private fun step(
        id: String,
        action: String,
        args: Map<String, String> = emptyMap(),
        saveAs: String? = null,
        onError: OnError = OnError.STOP,
        runIf: Condition? = null,
    ) = Step(id, action, args, saveAs, onError, runIf)

    private fun workflow(vararg steps: Step, inputs: List<String> = emptyList()) =
        Workflow("w", "w", inputs, steps.toList())

    @Test
    fun `passes saved output to later steps`() {
        val exec = FakeExecutor(mapOf("read_row" to ActionResult(true, "02 | Sea Glass | 4:08")))
        val wf = workflow(
            step("read", "read_row", mapOf("label" to "{{song}}"), saveAs = "row"),
            step("show", "show_result", mapOf("text" to "{{row}}")),
            inputs = listOf("song"),
        )
        val result = WorkflowRunner(registry, exec, neverAsked).run(wf, mapOf("song" to "Sea Glass"))

        assertEquals(RunStatus.COMPLETED, result.status)
        assertEquals("Sea Glass", exec.calls[0].second["label"])
        assertEquals("02 | Sea Glass | 4:08", exec.calls[1].second["text"])
    }

    @Test
    fun `declined confirmation stops before the action runs`() {
        val exec = FakeExecutor()
        val wf = workflow(
            step("open", "open_app", mapOf("name" to "Playlists")),
            step("show", "show_result", mapOf("text" to "hi")),
        )
        val result = WorkflowRunner(registry, exec, deny).run(wf)

        assertEquals(RunStatus.STOPPED_BY_USER, result.status)
        assertEquals(StepStatus.DECLINED, result.log.single().status)
        assertTrue(exec.calls.isEmpty())
    }

    @Test
    fun `mutating steps always ask, read-only steps never do`() {
        val asked = mutableListOf<String>()
        val confirmer = Confirmer { id, _ -> asked += id; true }
        val wf = workflow(
            step("read", "read_screen"),
            step("tap", "tap", mapOf("target" to "Search")),
        )
        WorkflowRunner(registry, FakeExecutor(), confirmer).run(wf)
        assertEquals(listOf("tap"), asked)
    }

    @Test
    fun `onError stop versus continue`() {
        val failing = FakeExecutor(mapOf("read_screen" to ActionResult(false, error = "boom")))
        val stop = workflow(
            step("a", "read_screen"),
            step("b", "show_result", mapOf("text" to "x")),
        )
        val stopped = WorkflowRunner(registry, failing, allow).run(stop)
        assertEquals(RunStatus.FAILED, stopped.status)
        assertEquals(1, failing.calls.size)

        val failing2 = FakeExecutor(mapOf("read_screen" to ActionResult(false, error = "boom")))
        val cont = workflow(
            step("a", "read_screen", onError = OnError.CONTINUE),
            step("b", "show_result", mapOf("text" to "x")),
        )
        val continued = WorkflowRunner(registry, failing2, allow).run(cont)
        assertEquals(RunStatus.COMPLETED, continued.status)
        assertEquals(2, failing2.calls.size)
    }

    @Test
    fun `runIf skips a step when the condition is false`() {
        val exec = FakeExecutor(mapOf("find_label" to ActionResult(true, "false")))
        val wf = workflow(
            step("find", "find_label", mapOf("label" to "Tide"), saveAs = "found"),
            step(
                "show", "show_result", mapOf("text" to "found"),
                runIf = Condition("found", Op.EQUALS, "true"),
            ),
        )
        val result = WorkflowRunner(registry, exec, allow).run(wf)
        assertEquals(StepStatus.SKIPPED, result.log[1].status)
        assertEquals(1, exec.calls.size)
    }

    @Test
    fun `cancellation stops before any step`() {
        val exec = FakeExecutor()
        val wf = workflow(step("a", "read_screen"))
        val result = WorkflowRunner(registry, exec, allow, isCancelled = { true }).run(wf)
        assertEquals(RunStatus.CANCELLED, result.status)
        assertTrue(exec.calls.isEmpty())
    }

    @Test
    fun `missing input fails without running anything`() {
        val exec = FakeExecutor()
        val wf = workflow(step("a", "read_screen"), inputs = listOf("song"))
        val result = WorkflowRunner(registry, exec, allow).run(wf)
        assertEquals(RunStatus.FAILED, result.status)
        assertTrue(exec.calls.isEmpty())
    }

    @Test
    fun `variable values are not re-expanded as templates`() {
        val exec = FakeExecutor(mapOf("read_screen" to ActionResult(true, "{{song}}")))
        val wf = workflow(
            step("read", "read_screen", saveAs = "screen"),
            step("show", "show_result", mapOf("text" to "{{screen}}")),
            inputs = listOf("song"),
        )
        WorkflowRunner(registry, exec, allow).run(wf, mapOf("song" to "SECRET"))
        assertEquals("{{song}}", exec.calls[1].second["text"])
    }
}
