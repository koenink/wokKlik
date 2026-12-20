package dev.freedive

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.IOException
import java.net.SocketTimeoutException

internal data class ListedModel(val id: String, val name: String, val effort: String? = null) {
    override fun toString() = name
}

internal fun chatGptCatalog(bytes: ByteArray): List<ListedModel> {
    val models = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true)).getJSONArray("models")
    require(models.length() <= 4096)
    return (0 until models.length()).mapNotNull { index ->
        val model = models.getJSONObject(index)
        if (model.optString("visibility") != "list") return@mapNotNull null
        val slug = model.get("slug") as String
        if (!slug.validModelId()) return@mapNotNull null
        val levels = model.optJSONArray("supported_reasoning_efforts")
        val efforts = if (levels == null) emptyList() else (0 until levels.length()).map {
            levels.optJSONObject(it)?.optString("effort") ?: levels.optString(it)
        }
        ListedModel(slug, model.optString("display_name").takeIf { it.validModelId() } ?: slug,
            listOf("none", "minimal", "low").firstOrNull { it in efforts })
    }.distinctBy { it.id }
}

private const val EVENT_LIMIT = 256 * 1024

// A proxy may wrap one JSON object over several data fields. Ignore braces inside strings.
private fun String.objectBalance(): Int {
    var depth = 0
    var quoted = false
    var index = 0
    while (index < length) {
        when (this[index++]) {
            '"' -> quoted = !quoted
            '\\' -> if (quoted) index++
            '{' -> if (!quoted) depth++
            '}' -> if (!quoted) depth--
        }
    }
    require(!quoted)
    return depth
}

// Dispatch a complete object immediately, including from servers that omit blank lines.
internal fun InputStream.events(readEvent: (String) -> Unit) {
    val line = ByteArrayOutputStream()
    val pending = StringBuilder()
    val chunk = ByteArray(8192)
    var total = 0
    var eventBytes = 0
    var depth = 0
    var skipLF = false
    var first = true
    fun finishLine(): Boolean {
        val bytes = line.size()
        val decoded = line.toByteArray().decodeToString(throwOnInvalidSequence = true)
        val text = if (first) decoded.removePrefix("\uFEFF") else decoded
        first = false
        line.reset()
        if (text.isEmpty()) require(pending.isEmpty())
        if (text != "data" && !text.startsWith("data:")) return false
        eventBytes += bytes
        require(eventBytes <= EVENT_LIMIT)
        val field = text.substringAfter(':', "").trim(' ', '\t')
        depth += field.objectBalance()
        require(depth >= 0)
        if (depth > 0 || field.isEmpty()) {
            pending.append(field).append('\n')
            return false
        }
        val data = if (pending.isEmpty()) field else pending.append(field).toString().trimStart()
        pending.setLength(0)
        eventBytes = 0
        readEvent(data)
        return data == "[DONE]"
    }
    while (true) {
        val count = try {
            read(chunk)
        } catch (_: SocketTimeoutException) {
            throw ProviderFailure(PlannerError.TIMEOUT)
        } catch (_: IOException) {
            throw ProviderFailure(PlannerError.NETWORK)
        }
        if (count < 0) break
        total += count
        require(total <= 16 * 1024 * 1024)
        var start = 0
        for (index in 0 until count) {
            val byte = chunk[index].toInt()
            if (skipLF) {
                skipLF = false
                if (byte == '\n'.code) {
                    start = index + 1
                    continue
                }
            }
            if (byte != '\n'.code && byte != '\r'.code) continue
            skipLF = byte == '\r'.code
            line.write(chunk, start, index - start)
            require(line.size() <= EVENT_LIMIT)
            if (finishLine()) return
            start = index + 1
        }
        line.write(chunk, start, count - start)
        require(line.size() <= EVENT_LIMIT)
    }
    if (line.size() > 0) finishLine()
    require(pending.isEmpty())
}

private fun JSONObject.error(): PlannerError {
    val response = optJSONObject("response") ?: this
    val detail = response.optJSONObject("error") ?: optJSONObject("error") ?:
        response.optJSONObject("incomplete_details") ?: response
    val code = detail.optString("code").ifEmpty { detail.optString("reason") }
    return providerError(200, code, account = true)
}

internal fun chatGptReply(
    bytes: ByteArray, goal: String, labels: List<String>, agent: Boolean = false
): PlannerResult = chatGptReply(bytes.inputStream(), goal, labels, agent)

// Deltas can paint a temporary sketch. Only a complete message can authorize an action.
internal fun chatGptReply(
    stream: InputStream, goal: String, labels: List<String>, agent: Boolean = false,
    delta: ((String) -> Unit)? = null
): PlannerResult = try {
    var completed: JSONObject? = null
    var streamed: StringBuilder? = null
    stream.events { data ->
        if (data == "[DONE]") {
            require(completed != null)
            return@events
        }
        require(completed == null)
        val event = checkedObject(data)
        when (event.getString("type")) {
            "response.failed", "response.incomplete", "error" -> throw ProviderFailure(event.error())
            "response.refusal.delta", "response.refusal.done" -> throw ProviderFailure(PlannerError.PROVIDER_REFUSED)
            "response.output_text.delta" -> if (agent) {
                val part = event.get("delta") as String
                val text = streamed ?: StringBuilder().also { streamed = it }
                require(text.length + part.length <= AGENT_REPLY_LIMIT)
                text.append(part)
                if (part.isNotEmpty()) delta?.invoke(part)
            }
            "response.completed" -> completed = event.getJSONObject("response")
        }
    }
    val response = requireNotNull(completed)
    if (!response.isNull("error")) throw ProviderFailure(response.error())
    require(response.getString("status") == "completed" && response.isNull("incomplete_details"))
    val output = response.getJSONArray("output")
    var answer: String? = null
    for (index in 0 until output.length()) {
        val item = output.getJSONObject(index)
        if (item.getString("type") == "reasoning") continue
        require(item.getString("type") == "message" && item.getString("role") == "assistant")
        require(item.getString("status") == "completed" && answer == null)
        val parts = item.getJSONArray("content")
        require(parts.length() == 1)
        val type = parts.getJSONObject(0).getString("type")
        if (type == "refusal") throw ProviderFailure(PlannerError.PROVIDER_REFUSED)
        require(type == "output_text")
        answer = parts.getJSONObject(0).get("text") as String
    }
    val text = requireNotNull(answer)
    streamed?.let { require(text.contentEquals(it)) }
    val usage = if (response.isNull("usage")) null
        else response.getJSONObject("usage").usageCounts("input_tokens", "output_tokens")
    if (agent) PlannerResult(usage = usage, action = parseAgentAction(text))
    else PlannerResult(parseSteps(text, goal, labels), usage)
} catch (failure: ProviderFailure) {
    PlannerResult(error = failure.reason)
} catch (_: Exception) {
    PlannerResult(error = PlannerError.INVALID_REPLY)
}
