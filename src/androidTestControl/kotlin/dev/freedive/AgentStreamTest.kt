package dev.freedive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.SocketTimeoutException
import java.util.Collections
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentStreamTest {
    private val tap = """{"tap":3}"""
    private val turn = AgentTurn("Open Clock", null, emptyList(), emptyList())

    private fun event(json: String) = "data: $json\r\n\r\n"

    private fun chunk(delta: String, finish: String? = null): String {
        val reason = finish?.let(JSONObject::quote) ?: "null"
        return event("""{"choices":[{"index":0,"delta":$delta,"finish_reason":$reason}]}""")
    }

    private fun content(text: String, finish: String? = null) =
        chunk("""{"content":${JSONObject.quote(text)}}""", finish)

    private fun preview(text: String) =
        event("""{"type":"response.output_text.delta","delta":${JSONObject.quote(text)}}""")

    private fun completed(text: String): String {
        val part = """{"type":"output_text","text":${JSONObject.quote(text)}}"""
        val item = """{"type":"message","role":"assistant","status":"completed","content":[$part]}"""
        val usage = """{"input_tokens":12,"output_tokens":7}"""
        val reply = """{"status":"completed","output":[{"type":"reasoning"},$item],"usage":$usage}"""
        return event("""{"type":"response.completed","response":$reply}""")
    }

    private fun fragmented(text: String) = object : ByteArrayInputStream(text.toByteArray()) {
        override fun read(bytes: ByteArray, offset: Int, length: Int) = super.read(bytes, offset, minOf(1, length))
    }

    private fun decode(text: String, account: Boolean = false) = agentStream(text.byteInputStream(), account)

    private fun responses(text: String, delta: ((String) -> Unit)? = null) =
        chatGptReply(text.byteInputStream(), turn.goal, emptyList(), agent = true, delta = delta)

    private fun rejected(reply: PlannerResult, error: PlannerError = PlannerError.INVALID_REPLY) {
        assertEquals(error, reply.error)
        assertNull(reply.action)
        assertTrue(reply.steps.isEmpty())
        assertNull(reply.usage)
    }

    @Test fun utf8CanSplitAtAnyByteAndOnlyAssistantTextReachesThePreview() {
        val parts = listOf("""{"done":"Café """, "松林 🌳", "\"}")
        val source = fragmented(
            ": keep-alive\r\nevent: message\r\n" +
                chunk("""{"role":"assistant","content":null,"reasoning_content":"ignore","tool_calls":[]}""") +
                content("") + parts.joinToString("") { content(it) } + chunk("{}", "stop") +
                event("""{"choices":[],"usage":{"prompt_tokens":41,"completion_tokens":13}}""") + event("[DONE]")
        )
        val received = mutableListOf<String>()
        val reply = agentStream(source, account = false) {
            assertTrue(source.available() > 0)
            received.add(it)
        }
        assertNull(reply.error)
        assertEquals(parts, received)
        assertEquals(AgentAction.Done("Café 松林 🌳"), reply.action)
        assertEquals(PlannerUsage(41, 13), reply.usage)
    }

    @Test fun wrappedFieldsSurviveEveryLineEndingAndSplitCrLf() {
        val label = "松 } \"雪\""
        val text = """{"done":${JSONObject.quote(label)}}"""
        val choice = """{"index":0,"delta":{"content":${JSONObject.quote(text)}}"""
        for (ending in listOf("\n", "\r", "\r\n")) {
            val data = listOf(
                "\uFEFFdata: {\"choices\":[", ": keep-alive", "data:$choice",
                """data: ,"finish_reason":"stop"}]}""", "", "data: [DONE]", ""
            ).joinToString(ending)
            val deltas = mutableListOf<String>()
            val result = agentStream(fragmented(data), false) { deltas.add(it) }
            assertEquals(AgentAction.Done(label), result.action)
            assertEquals(listOf(text), deltas)
        }
    }

    @Test fun consecutiveSingleLinesFinishWithoutAnotherNetworkRead() {
        for (ending in listOf("\n", "\r", "\r\n")) {
            val data = content(tap).trimEnd() + ending + chunk("{}", "stop").trimEnd() + ending + "data: [DONE]" + ending
            val waiting = object : InputStream() {
                override fun read(): Int = throw SocketTimeoutException()
            }
            val source = SequenceInputStream(fragmented(data), waiting)
            assertEquals(AgentAction.Tap(3), agentStream(source, false).action)
        }
    }

    @Test fun incompleteFieldsCannotCrossEventsOrDisappearAfterStop() {
        val start = """data: {"choices":["""
        val refusal = """data: {"delta":{"refusal":"declined"}}]}"""
        rejected(decode(content(tap) + start + "\r" + refusal), PlannerError.PROVIDER_REFUSED)
        rejected(decode(content(tap) + start + "\r\r" + refusal))
        rejected(decode(content(tap, "stop") + start))
        rejected(responses(completed(tap) + """data: {"type":"""))
        rejected(responses("data: {\"type\":\"response.refusal.\ndata: done\"}\n\n" + completed(tap)))
    }

    @Test fun wrappedEventLimitCountsUtf8BytesAcrossAllDataFields() {
        fun padded(length: Int): String {
            val padding = "雪".repeat(length)
            return """data: {"a":"$padding",""" + "\n" + """data: "b":"$padding",""" + "\n" +
                content(tap, "stop").replaceFirst("data: {", "data: ")
        }
        assertEquals(AgentAction.Tap(3), decode(padded(40_000)).action)
        rejected(decode(padded(45_000)))
    }

    @Test fun inkStartsDuringThePaperEntranceBeforeTheNextDeltaArrives() {
        val first = """{"draw":[[0,8,10,50,90,50]"""
        val source = fragmented(content(first).trimEnd() + "\r" + content("]}", "stop"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val page = RectF(50f, 50f, 550f, 550f)
            val paper = RectF(15f, 15f, 585f, 585f)
            val view = PipInkView(instrumentation.targetContext, null, page, paper, RectF())
            view.layout(0, 0, 600, 600)
            val image = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
            try {
                val ink = InkStream {
                    assertTrue(source.available() > 0)
                    assertTrue(it.all(view::append))
                    view.seek(110L)
                    view.draw(Canvas(image))
                }
                assertTrue(agentStream(source, false, ink::feed).action is AgentAction.Draw)
                assertEquals(0xFF352737.toInt(), image.getPixel(118, 300))
            } finally {
                view.cancel()
                image.recycle()
            }
        }
    }

    @Test fun onlyOneStoppedChoiceCanAuthorizeAnAction() {
        val start = content(tap)
        val stop = chunk("{}", "stop")
        val done = event("[DONE]")
        assertEquals(AgentAction.Tap(3), decode(content(tap, "stop").trimEnd()).action)
        for (bad in listOf(
            start, start + done, done + start + stop, start + stop + stop, start + stop + content(" "),
            content(tap, "tool_calls"), content(tap + tap, "stop"), content("""{"tap":1,"tap":3}""", "stop"),
            start + event("""{"choices":[{"delta":{}},{"delta":{}}]}""") + stop,
            start + event("""{"choices":[{"delta":{},"delta":{}}]}""") + stop,
            start + event("""{"choices":[{"index":1,"delta":{}}]}""") + stop,
            start + event("""{"choices":[{"message":{},"delta":{}}]}""") + stop,
            start + chunk("""{"role":"user"}""", "stop"), start + chunk("""{"content":4}""", "stop"),
            start + chunk("""{"tool_calls":[{}]}""", "stop"), start + chunk("""{"function_call":{}}""", "stop")
        )) rejected(decode(bad))
    }

    @Test fun refusalLimitsAndAccountErrorsOverrideEvenACompleteAction() {
        val start = content(tap)
        rejected(decode(start + chunk("""{"refusal":"declined"}""", "stop")), PlannerError.PROVIDER_REFUSED)
        rejected(decode(content(tap, "content_filter")), PlannerError.PROVIDER_REFUSED)
        rejected(decode(content(tap, "length")), PlannerError.OUTPUT_LIMIT)
        val denied = start + event("""{"error":{"code":401}}""")
        rejected(decode(denied), PlannerError.KEY)
        rejected(decode(denied, account = true), PlannerError.SIGN_IN)
        val error = """{"code":402,"metadata":{"reason":"weight_exceeds_budget"}}"""
        rejected(decode(start + event("""{"choices":[{"error":$error}]}""")), PlannerError.INPUT_LIMIT)
    }

    @Test fun interruptedStreamsReportTransportErrorsAndRejectBrokenUtf8() {
        fun broken(failure: IOException) = object : InputStream() {
            override fun read(): Int = throw failure
        }
        val start = content(tap)
        rejected(agentStream(SequenceInputStream(start.byteInputStream(), broken(SocketTimeoutException())), false),
            PlannerError.TIMEOUT)
        rejected(agentStream(SequenceInputStream(start.byteInputStream(), broken(IOException())), false),
            PlannerError.NETWORK)
        val invalid = byteArrayOf(0xC3.toByte(), 10) + content(tap, "stop").toByteArray()
        rejected(agentStream(invalid.inputStream(), false))
    }

    @Test fun boundsIncludeEveryChunkAndEveryEventEvenWhenNoPreviewIsRequested() {
        val padding = " ".repeat(AGENT_REPLY_LIMIT - tap.length)
        assertEquals(AgentAction.Tap(3), decode(content(padding) + content(tap, "stop")).action)
        rejected(decode(content(padding) + content(" $tap", "stop")))
        val tooMuch = preview(padding) + preview(" $tap") + completed(tap)
        rejected(responses(tooMuch))
        rejected(responses(tooMuch) {})
        rejected(responses(completed(padding + " " + tap)))

        // Reuse one comment line to reach the stream limit without allocating a 16 MB string.
        val line = (":" + "x".repeat(8190) + "\n").toByteArray()
        val bytes = List(2048) { line.inputStream() } + content(tap, "stop").byteInputStream()
        rejected(agentStream(SequenceInputStream(Collections.enumeration(bytes)), false))
    }

    @Test fun chatGptCanPaintEachPreviewLineBeforeTheCompletedMessageArrives() {
        val first = """{"draw":[[0,3,22,14,67,80]"""
        val last = ",[4,2,26,56,77,41]]}"
        val source = fragmented(
            event("""{"type":"response.reasoning_summary_text.delta","delta":"ignored"}""") +
                preview(first) + preview(last) + completed(first + last) + event("[DONE]")
        )
        val lines = mutableListOf<InkStroke>()
        val ink = InkStream { lines.addAll(it) }
        val progress = mutableListOf<Int>()
        val reply = chatGptReply(source, "Draw two lines", emptyList(), agent = true) {
            assertTrue(source.available() > 0)
            ink.feed(it)
            progress.add(lines.size)
        }
        assertEquals(listOf(1, 2), progress)
        assertNull(reply.error)
        assertEquals(lines, (reply.action as AgentAction.Draw).drawing.strokes)
        assertEquals(PlannerUsage(12, 7), reply.usage)
    }

    @Test fun chatGptCompletionCannotReplaceAStreamedDrawingWithATap() {
        val first = """{"draw":[[0,3,22,14,67,80]"""
        val source = fragmented(preview(first) + preview("]}") + completed(tap) + event("[DONE]"))
        val strokes = mutableListOf<InkStroke>()
        val ink = InkStream { strokes.addAll(it) }
        val reply = chatGptReply(source, "Draw a line", emptyList(), agent = true, delta = ink::feed)
        assertEquals(1, strokes.size)
        rejected(reply)
    }

    @Test fun chatGptChecksDeltasWithoutAPreviewListener() {
        assertEquals(AgentAction.Tap(3), responses(completed(tap)).action)
        val split = preview(tap.dropLast(2)) + preview(tap.takeLast(2))
        assertEquals(AgentAction.Tap(3), responses(split + completed(tap)).action)
        rejected(responses(preview("""{"tap":2}""") + completed(tap)))
        rejected(responses(preview(tap.dropLast(1)) + completed(tap)))
    }

    @Test fun chatGptDeltaAloneNeverAuthorizesAnAction() {
        val start = preview(tap)
        val valid = completed(tap)
        val done = event("[DONE]")
        val wrongType = event("""{"type":"response.output_text.delta","delta":false}""")
        rejected(responses(wrongType + valid))
        for (bad in listOf(
            "", done, valid + valid, valid + start, wrongType + valid,
            valid.replace("assistant", "user"), valid.replace("output_text", "function_call"),
            valid.replace("\"status\":\"completed\"", "\"status\":\"incomplete\""),
            completed("""{"tap":2,"tap":3}"""), completed("""{"tap":4}{"tap":3}""")
        )) rejected(responses(start + bad) {})
        rejected(responses(start + event("""{"type":"response.refusal.delta"}""")), PlannerError.PROVIDER_REFUSED)
        rejected(responses(start + valid.replace("output_text", "refusal")), PlannerError.PROVIDER_REFUSED)
        val failed = event("""{"type":"response.failed","response":{"error":{"code":"rate_limit_exceeded"}}}""")
        rejected(responses(start + failed + valid), PlannerError.LIMIT)
        val plan = completed("""[{"open":"CALENDAR"}]""")
        val manual = chatGptReply((start + plan).byteInputStream(), "Open Calendar", emptyList()) {
            error("Manual plans must not paint agent deltas")
        }
        assertEquals(listOf(ControlStep.Open(Destination.CALENDAR)), manual.steps)
        assertNull(manual.action)
    }

    @Test fun usageCannotBeNegativeFractionalOrCoerced() {
        for (count in listOf("-1", "1.5", "2147483648", "\"2\"", "true", "null")) {
            val usage = event("""{"choices":[],"usage":{"prompt_tokens":1,"completion_tokens":$count}}""")
            rejected(decode(content(tap, "stop") + usage))
            rejected(responses(completed(tap).replace("\"input_tokens\":12", "\"input_tokens\":$count")))
        }
    }

    private fun body(
        provider: ModelProvider, model: String, agent: Boolean = true, effort: String? = null, local: Boolean = false
    ) = JSONObject(plannerBody(model, turn.goal, emptyList(), noThinking = local, provider = provider,
        turn = if (agent) turn else null, effort = effort).decodeToString())

    @Test fun onlySupportedOpenAiAgentModelsGetAnEffortOverride() {
        val efforts = mapOf(
            "gpt-5" to "minimal", "gpt-5-mini-2025-08-07" to "minimal", "gpt-5-nano" to "minimal",
            "gpt-5.1" to "none", "gpt-5.4-mini" to "none", "gpt-5.4-nano" to "none",
            "gpt-6.1-sol" to "low", "gpt-6.2-astra" to "low"
        )
        for ((model, effort) in efforts) {
            assertEquals(model, effort, fastEffort(model))
            val request = body(ModelProvider.OPENAI, model)
            assertEquals(effort, request.getString("reasoning_effort"))
            assertTrue(request.getBoolean("stream"))
            assertTrue(request.getJSONObject("stream_options").getBoolean("include_usage"))
            assertFalse(request.has("temperature"))
        }
        for (model in listOf("gpt-5-custom", "gpt-5-mini-2026", "openai/gpt-5", "gpt-4o")) {
            assertNull(fastEffort(model))
            assertFalse(body(ModelProvider.OPENAI, model).has("reasoning_effort"))
        }
        val manual = body(ModelProvider.OPENAI, "gpt-5", agent = false)
        assertFalse(manual.getBoolean("stream"))
        assertFalse(manual.has("reasoning_effort") || manual.has("stream_options"))
    }

    @Test fun hostedSpeedSettingsRespectTheProviderAndModel() {
        assertEquals("low", body(ModelProvider.OPENAI, "gpt-6.3-astra").getString("reasoning_effort"))
        for ((model, level) in listOf("models/gemini-2.5-flash" to "none", "gemini-2.5-pro" to "low",
            "gemini-3-flash-preview" to "minimal", "gemini-helium" to "minimal", "gemini-4-neon" to "low")) {
            assertEquals(level, body(ModelProvider.GEMINI, model).getString("reasoning_effort"))
            assertFalse(body(ModelProvider.CUSTOM, model).has("reasoning_effort"))
            assertFalse(body(ModelProvider.GEMINI, model, agent = false).has("reasoning_effort"))
        }
        assertFalse(body(ModelProvider.GEMINI, "gemini-future").has("reasoning_effort"))
        val flash = "deepseek-flash"
        assertEquals("disabled", body(ModelProvider.DEEPSEEK, flash).getJSONObject("thinking").getString("type"))
        assertFalse(body(ModelProvider.DEEPSEEK, "another-model").has("thinking"))
        assertFalse(body(ModelProvider.DEEPSEEK, flash, agent = false).has("thinking"))
        assertFalse(body(ModelProvider.OPENROUTER, flash).has("thinking"))
    }

    @Test fun chatGptUsesOnlyTheFastestAdvertisedLevelForTheSelectedModel() {
        val catalog = """{"models":[
            {"slug":"one","visibility":"list","supported_reasoning_efforts":["high","low","minimal","none"]},
            {"slug":"two","visibility":"list","supported_reasoning_efforts":[{"effort":"low"},{"effort":"minimal"}]},
            {"slug":"three","visibility":"list","supported_reasoning_efforts":["medium",{"effort":"low"}]},
            {"slug":"four","visibility":"list","supported_reasoning_efforts":["high"]},
            {"slug":"gpt-5","visibility":"list"}
        ]}"""
        val models = chatGptCatalog(catalog.toByteArray())
        assertEquals(listOf("none", "minimal", "low", null, null), models.map { it.effort })
        for (model in models) {
            val request = body(ModelProvider.CHATGPT, model.id, effort = model.effort)
            assertFalse(request.has("reasoning_effort") || request.has("stream_options"))
            if (model.effort == null) assertFalse(request.has("reasoning"))
            else assertEquals(model.effort, request.getJSONObject("reasoning").getString("effort"))
        }
        assertFalse(body(ModelProvider.CHATGPT, "one", effort = "high").has("reasoning"))
        assertFalse(body(ModelProvider.CHATGPT, "one", agent = false, effort = "none").has("reasoning"))
    }

    @Test fun localThinkingOptionsStayOffHostedModelRequests() {
        for (provider in listOf(ModelProvider.CUSTOM, ModelProvider.OLLAMA, ModelProvider.LM_STUDIO)) {
            val request = body(provider, "gpt-5", local = true)
            assertTrue(request.getBoolean("stream"))
            assertFalse(request.has("reasoning_effort") || request.has("stream_options"))
            assertFalse(request.getJSONObject("chat_template_kwargs").getBoolean("enable_thinking"))
            assertFalse(body(provider, "gpt-5").has("chat_template_kwargs"))
        }
        for (provider in ModelProvider.entries.filter { it.url.startsWith("https://") }) {
            val request = body(provider, "other", local = true)
            assertTrue(request.getBoolean("stream"))
            assertFalse(request.has("chat_template_kwargs") || request.has("temperature"))
        }
    }
}
