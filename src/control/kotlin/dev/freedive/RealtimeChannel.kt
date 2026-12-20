package dev.freedive

import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_EVENT = 768 * 1024
private const val MAX_QUEUED = 2L * 1024 * 1024
private val realtimeReasoning = Regex("""gpt-realtime-2(?:\.1)?(?:-\d{4}-\d{2}-\d{2})?""")

internal fun minimalRealtimeReasoning(provider: ModelProvider, model: String) =
    provider == ModelProvider.OPENAI && realtimeReasoning.matches(model)

private fun textOnly() = JSONArray().put("text")

private fun userMessage(text: String, image: String?): JSONObject {
    val content = JSONArray().put(JSONObject().put("type", "input_text").put("text", text))
    if (image != null) content.put(JSONObject().put("type", "input_image").put("image_url", image))
    return JSONObject().put("type", "message").put("role", "user").put("content", content)
}

// Keep at most one unsent screen and one unsent partial, even on a slow connection.
internal class RealtimeChannel(private val config: PlannerConfig) : WebSocketListener(), AutoCloseable {
    private class Item(val id: String, val text: String, val image: String? = null)

    private val writer = ScheduledThreadPoolExecutor(1)
    private var socket: WebSocket? = null
    private var queued = false
    private var screen: Item? = null
    private var speech: Item? = null
    private var serial = 0
    private val sent = mutableSetOf<String>()
    @Volatile private var stopped: PlannerError? = null
    val available get() = stopped == null
    @Volatile private var current: Exchange? = null

    init {
        if (!config.isValid || !config.isRealtime) stop(PlannerError.INVALID_INPUT)
        else {
            writer.schedule({ stop(PlannerError.TIMEOUT) }, 5, TimeUnit.MINUTES)
            writer.execute { connect() }
        }
    }

    private fun connect() {
        try {
            val base = requireNotNull(config.endpoint).toString().removeSuffix("/chat/completions")
            val url = base.toHttpUrl().newBuilder().addPathSegment("realtime")
                .addQueryParameter("model", config.model.removePrefix("realtime/")).build()
            val request = Request.Builder().url(url).apply {
                if (config.token.isNotEmpty()) header("Authorization", "Bearer " + config.token)
            }.build()
            val client = if (url.isHttps) http else http.newBuilder().proxy(Proxy.NO_PROXY).build()
            if (stopped != null) return
            val connection = client.newWebSocket(request, this)
            synchronized(this) {
                if (stopped != null) return connection.cancel()
                socket = connection
            }
            val audio = JSONObject().put("input", JSONObject().put("turn_detection", JSONObject.NULL))
            val session = JSONObject().put("type", "realtime").put("audio", audio)
                .put("output_modalities", textOnly()).put("tools", JSONArray()).put("tool_choice", "none")
            send(JSONObject().put("type", "session.update").put("session", session))
        } catch (_: Exception) {
            stop(PlannerError.NETWORK)
        }
    }

    private fun accepts(image: String?) = image == null || config.supportsVision &&
        image.length <= 656_000 && (image.startsWith("data:image/jpeg;base64,") || image.startsWith("data:image/png;base64,"))

    @Synchronized fun screen(text: String, image: String?) {
        if (stopped != null || screen?.text == text && screen?.image == image) return
        screen = if (text.length in 1..65_536 && accepts(image)) Item("screen_" + ++serial, text, image) else null
        queue()
    }

    @Synchronized fun speech(partial: String) {
        if (stopped != null || speech?.text == partial) return
        speech = if (validAgentGoal(partial) && !privateAnswer.containsMatchIn(partial) && !wantsEmailDraft(partial))
            Item("partial_" + ++serial, partial) else null
        queue()
    }

    fun next(turn: AgentTurn, delta: ((String) -> Unit)? = null): PlannerResult {
        if (!validAgentGoal(turn.goal) || !accepts(turn.image) || turn.image != null && turn.screen == null) {
            return PlannerResult(error = PlannerError.REFUSED)
        }
        val exchange = synchronized(this) {
            stopped?.let { return PlannerResult(error = it) }
            if (current != null) return PlannerResult(error = PlannerError.INVALID_INPUT)
            Exchange((++serial).toString(), turn, delta).also {
                current = it
                queue()
            }
        }
        return try {
            val result = exchange.result.get(120L, TimeUnit.SECONDS)
            stopped?.let { PlannerResult(error = it) } ?: result
        } catch (_: TimeoutException) {
            stop(PlannerError.TIMEOUT)
            PlannerResult(error = PlannerError.TIMEOUT)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            close()
            PlannerResult(error = PlannerError.CANCELLED)
        } finally {
            synchronized(this) {
                current = null
                speech = null
                queue()
            }
        }
    }

    // Callers hold the channel lock. Encoding and WebSocket writes stay on the worker.
    private fun queue() {
        if (queued || stopped != null) return
        queued = true
        writer.execute {
            try {
                flush()
            } catch (failure: ProviderFailure) {
                stop(failure.reason)
            } catch (_: Exception) {
                stop(PlannerError.INVALID_INPUT)
            }
        }
    }

    private fun flush() {
        val frame: Item?
        val partial: Item?
        val exchange: Exchange?
        synchronized(this) {
            if (stopped != null) return
            queued = false
            frame = screen
            partial = speech
            exchange = current
        }
        // Keep an item alive while the server is using it in a response.
        val keep = setOfNotNull(frame?.id, partial?.id) + exchange?.references.orEmpty()
        for (id in sent - keep) {
            send(JSONObject().put("type", "conversation.item.delete").put("item_id", id))
            sent.remove(id)
        }
        for (item in listOfNotNull(frame, partial)) {
            if (!sent.add(item.id)) continue
            val key = if (item === frame) "untrusted_screen" else "partial_speech"
            val message = userMessage(JSONObject().put(key, item.text).toString(), item.image).put("id", item.id)
            send(JSONObject().put("type", "conversation.item.create").put("item", message))
        }
        if (exchange != null && !exchange.submitted) {
            val request = exchange.request(frame, partial)
            exchange.submitted = true
            send(JSONObject().put("type", "response.create").put("response", request))
        }
    }

    private fun send(event: JSONObject) {
        val connection = socket ?: throw ProviderFailure(PlannerError.NETWORK)
        val json = event.toString()
        if (json.toByteArray().size > MAX_EVENT) throw ProviderFailure(PlannerError.INPUT_LIMIT)
        if (stopped != null) return
        if (connection.queueSize() > MAX_QUEUED || !connection.send(json)) stop(PlannerError.NETWORK)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (stopped != null) return
        try {
            require(text.length <= MAX_EVENT)
            val event = checkedObject(text)
            when (event.get("type") as String) {
                "error" -> stop(errorCode(event.getJSONObject("error")))
                "response.created", "response.output_text.delta", "response.output_text.done", "response.done" ->
                    current?.receive(event)
            }
        } catch (failure: ProviderFailure) {
            stop(failure.reason)
        } catch (_: Exception) {
            stop(PlannerError.INVALID_REPLY)
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = stop(PlannerError.INVALID_REPLY)
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = stop(PlannerError.NETWORK)
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        stop(when {
            response != null -> providerError(response.code, null, account = false)
            t is SocketTimeoutException -> PlannerError.TIMEOUT
            else -> PlannerError.NETWORK
        })
    }

    override fun close() = stop(PlannerError.CANCELLED)

    private fun stop(error: PlannerError) {
        synchronized(this) {
            if (stopped != null) return
            stopped = error
            current?.result?.complete(PlannerResult(error = error))
            screen = null
            speech = null
        }
        writer.shutdownNow()
        // Closing TLS can write to the network. Stop has already released the caller.
        socket?.let { http.dispatcher.executorService.execute(it::cancel) }
    }

    private inner class Exchange(
        val id: String, val turn: AgentTurn, val delta: ((String) -> Unit)?
    ) {
        val result = CompletableFuture<PlannerResult>()
        val references = mutableSetOf<String>()
        @Volatile var submitted = false
        private var responseId: String? = null
        private var itemId: String? = null
        private val text = StringBuilder()
        private var ended = false

        // Opt in to exact current observations only. Never inherit the conversation implicitly.
        fun request(frame: Item?, partial: Item?): JSONObject {
            val messages = turn.messages(config.provider)
            val content = messages.getJSONObject(1).get("content")
            val body = if (content is JSONArray) content.getJSONObject(0).getString("text") else content as String
            val image = if (content is JSONArray) turn.image else null
            val input = JSONArray()
            fun reference(item: Item) {
                references.add(item.id)
                input.put(JSONObject().put("type", "item_reference").put("id", item.id))
            }
            val payload = JSONObject(body)
            if (frame != null && payload.has("screen") && frame.image == image) {
                val snapshot = JSONObject().put("app", payload.get("app")).put("screen", payload.get("screen"))
                if (frame.text == snapshot.toString()) {
                    reference(frame)
                    // The referenced observation already contains this exact list.
                    payload.remove("screen")
                    payload.remove("app")
                }
            }
            if (turn.screen != null && partial != null && partial.text == turn.goal && !turn.progressed && !wantsEmailDraft(turn.goal)) {
                reference(partial)
            }
            input.put(userMessage(payload.toString(), image?.takeUnless { frame?.id in references }))
            val instructions = messages.getJSONObject(0).getString("content")
            val response = JSONObject().put("conversation", "none").put("output_modalities", textOnly())
                .put("metadata", JSONObject().put("turn", id)).put("max_output_tokens", outputBudget(turn))
                .put("instructions", instructions).put("input", input)
            if (minimalRealtimeReasoning(config.provider, config.model)) {
                response.put("reasoning", JSONObject().put("effort", "minimal"))
            }
            return response
        }

        fun receive(event: JSONObject) {
            if (!submitted || result.isDone || current !== this || stopped != null) return
            when (event.get("type")) {
                "response.created" -> {
                    val response = event.getJSONObject("response")
                    if (response.optJSONObject("metadata")?.opt("turn") != id) return
                    require(responseId == null)
                    responseId = (response.get("id") as String).also { require(it.isNotEmpty()) }
                }
                "response.output_text.delta", "response.output_text.done" -> {
                    if (responseId == null || event.get("response_id") != responseId) return
                    require(!ended && event.get("output_index") == 0 && event.get("content_index") == 0)
                    val item = event.get("item_id") as String
                    require(item.isNotEmpty() && (itemId == null || itemId == item))
                    itemId = item
                    if (event.get("type") == "response.output_text.done") {
                        require(event.get("text") == text.toString())
                        ended = true
                    } else {
                        val part = event.get("delta") as String
                        require(text.length + part.length <= AGENT_REPLY_LIMIT)
                        text.append(part)
                        if (part.isNotEmpty()) delta?.invoke(part)
                    }
                }
                "response.done" -> {
                    val response = event.getJSONObject("response")
                    if (responseId == null || response.get("id") != responseId) return
                    require(response.getJSONObject("metadata").get("turn") == id)
                    result.complete(complete(response))
                }
            }
        }

        private fun complete(response: JSONObject): PlannerResult {
            val details = response.optJSONObject("status_details")
            when (response.get("status")) {
                "cancelled" -> return PlannerResult(error = PlannerError.CANCELLED)
                "failed", "incomplete" -> return PlannerResult(error = errorCode(details?.optJSONObject("error") ?: details))
                "completed" -> require(response.isNull("status_details"))
                else -> throw ProviderFailure(PlannerError.INVALID_REPLY)
            }
            val output = response.getJSONArray("output")
            require(output.length() == 1)
            val item = output.getJSONObject(0)
            require(item.get("type") == "message" && item.get("role") == "assistant" && item.get("status") == "completed")
            require(itemId == null || item.get("id") == itemId)
            val parts = item.getJSONArray("content")
            require(parts.length() == 1)
            val part = parts.getJSONObject(0)
            require(part.get("type") == "output_text")
            val answer = part.get("text") as String
            require(itemId == null || ended && text.toString() == answer)
            val usage = response.optJSONObject("usage")?.usageCounts("input_tokens", "output_tokens")
            return try {
                PlannerResult(action = parseAgentAction(answer), usage = usage)
            } catch (_: Exception) {
                PlannerResult(error = PlannerError.INVALID_REPLY)
            }
        }
    }

    private companion object {
        val http by lazy {
            OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).pingInterval(15, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        }

        fun errorCode(error: JSONObject?): PlannerError {
            val code = error?.optString("code")?.takeIf { it.isNotEmpty() } ?: error?.optString("reason")
            return providerError(code?.toIntOrNull() ?: 200, code, account = false)
        }
    }
}
