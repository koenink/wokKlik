package dev.freedive

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerTransportTest {
    private val body = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"[{\"open\":\"CAMERA\"}]"}}]}"""

    private fun exchange(
        goal: String = "打开相机",
        labels: List<String> = emptyList(),
        expectedLabels: List<String> = labels,
        agent: Boolean = false,
        reply: (Socket, PlannerClient) -> Unit
    ): PlannerResult {
        val worker = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val client = PlannerClient(PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "tiny"))
                val result = worker.submit<PlannerResult> {
                    if (agent) client.next(AgentTurn(goal, null, emptyList(), emptyList()))
                    else client.plan(goal, labels)
                }
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    assertEquals("POST /v1/chat/completions HTTP/1.1", input.readLine())
                    val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    assertFalse(headers.any { it.startsWith("Authorization:", ignoreCase = true) })
                    val length = headers.single { it.startsWith("Content-Length:", ignoreCase = true) }
                        .substringAfter(':').trim().toInt()
                    val json = JSONObject(ByteArray(length) { input.read().toByte() }.decodeToString())
                    assertEquals("tiny", json.getString("model"))
                    val inputData = JSONObject(json.getJSONArray("messages").getJSONObject(1).getString("content"))
                    assertEquals(goal, inputData.getString("goal"))
                    if (agent) assertTrue(json.getBoolean("stream"))
                    else {
                        val sent = inputData.getJSONArray("labels")
                        assertEquals(expectedLabels, List(sent.length()) { sent.getString(it) })
                    }
                    reply(socket, client)
                }
                return result.get(5, TimeUnit.SECONDS)
            }
        } finally {
            worker.shutdownNow()
        }
    }

    private fun fallback(choice: JSONObject) = exchange("Open Clock", agent = true) { socket, _ ->
        val message = JSONObject().put("role", "assistant").put("content", """{"open":"Clock"}""")
        choice.put("message", message).put("finish_reason", "stop")
        val reply = """{"choices":[$choice]}"""
        val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().write((headers + reply).toByteArray())
    }

    @Test fun agentJsonFallbackAcceptsOnlyAnOptionalZeroChoiceIndex() {
        assertEquals(AgentAction.Open("Clock"), fallback(JSONObject()).action)
        assertEquals(AgentAction.Open("Clock"), fallback(JSONObject().put("index", 0)).action)
        for (index in listOf(1, -1, "0", 0.5, JSONObject.NULL)) {
            val result = fallback(JSONObject().put("index", index))
            assertEquals(index.toString(), PlannerError.INVALID_REPLY, result.error)
            assertNull(result.action)
        }
    }

    @Test fun agentJsonFallbackCannotMixAMessageAndADelta() {
        val delta = JSONObject().put("refusal", "declined")
        val result = fallback(JSONObject().put("index", 0).put("delta", delta))
        assertEquals(PlannerError.INVALID_REPLY, result.error)
        assertNull(result.action)
    }

    @Test fun loopbackReceivesOneRequestWithNoCredentials() {
        val result = exchange { socket, _ ->
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body".toByteArray())
        }
        assertNull(result.error)
        assertNull(result.usage)
        assertEquals(listOf(ControlStep.Open(Destination.CAMERA)), result.steps)
    }

    @Test fun modelCanChooseAnExactLabelButCannotChangeTheRequestedAction() {
        val labels = listOf("Browse", "Filter", "Search")
        val question = "哪个按钮能筛选结果？"
        val request = "Tap the control that lets me narrow results"
        fun propose(goal: String, action: String, label: String): PlannerResult {
            val expected = if (goal == request) listOf("Filter", "Search") else labels
            return exchange(goal, labels, expected) { socket, _ ->
                val content = JSONObject.quote("""[{"$action":"$label"}]""")
                val response = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":$content}}]}"""
                socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$response".toByteArray())
            }
        }
        assertEquals(listOf(ControlStep.Point("Filter")), propose(question, "point", "Filter").steps)
        assertEquals(listOf(ControlStep.Tap("Filter")), propose(request, "tap", "Filter").steps)
        assertEquals(PlannerError.INVALID_REPLY, propose(question, "tap", "Filter").error)
        assertEquals(PlannerError.INVALID_REPLY, propose(request, "tap", "Browse").error)
        assertEquals(PlannerError.INVALID_REPLY, propose(request, "tap", "Find").error)
    }

    @Test fun catalogAndTurnsShareOneConnectionAndRetiringTheSessionCancelsOnlyItsOwnWork() {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            val url = "http://127.0.0.1:${server.localPort}/v1"
            val transport = ModelTransport()
            val turn = AgentTurn("Open Calendar", null, emptyList(), emptyList())
            try {
                val catalog = FutureTask { PlannerClient(PlannerConfig(url, ""), transport).listModels() }
                Thread(catalog).start()
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    assertEquals("GET /v1/models HTTP/1.1", input.readLine())
                    val catalogHeaders = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }
                    assertFalse(catalogHeaders.any { it.startsWith("Authorization:", ignoreCase = true) })
                    val models = """{"data":[{"id":"tiny"}]}"""
                    val ok = "HTTP/1.1 200 OK\r\nContent-Length: ${models.length}\r\n\r\n"
                    socket.getOutputStream().write((ok + models).toByteArray())
                    val selected = catalog.get(5, TimeUnit.SECONDS).models.single()
                    val session = ModelSession(PlannerConfig(url, selected.id), null, transport)
                    fun send() = FutureTask { session.newRequest().next(turn) }.also { Thread(it).start() }
                    fun readRequest() {
                        assertEquals("POST /v1/chat/completions HTTP/1.1", input.readLine())
                        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }
                        val length = headers.single { it.startsWith("Content-Length:", true) }
                            .substringAfter(':').trim().toInt()
                        val bytes = ByteArray(length) { input.read().toByte() }
                        assertTrue(JSONObject(bytes.decodeToString()).getBoolean("stream"))
                    }
                    val first = send()
                    readRequest()
                    val content = JSONObject.quote("""{"open":"Calendar"}""")
                    val chunk = """{"choices":[{"delta":{"content":$content},"finish_reason":"stop"}]}"""
                    val events = "data: $chunk\n\ndata: [DONE]\n\n"
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${events.length}\r\n\r\n"
                    socket.getOutputStream().write((headers + events).toByteArray())
                    assertEquals(AgentAction.Open("Calendar"), first.get(5, TimeUnit.SECONDS).action)
                    val second = send()
                    // A second connection would leave this read waiting for the wrong socket.
                    readRequest()
                    transport.close()
                    val cancelled = second.get(5, TimeUnit.SECONDS)
                    assertEquals(PlannerError.CANCELLED, cancelled.error)
                    assertNull(cancelled.action)
                    assertEquals(PlannerError.CANCELLED, session.newRequest().next(turn).error)
                }
            } finally {
                transport.close()
            }
            val fresh = exchange { socket, _ ->
                socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body".toByteArray())
            }
            assertEquals(listOf(ControlStep.Open(Destination.CAMERA)), fresh.steps)
        }
    }

    @Test fun cancelDiscardsAReplyInFlight() {
        val result = exchange { _, client -> client.cancel() }
        assertEquals(PlannerError.CANCELLED, result.error)
        assertTrue(result.steps.isEmpty())
    }

    @Test fun redirectsAndServerErrorsNeverReturnProposals() {
        for ((status, reason) in listOf(
            "307 Temporary Redirect" to PlannerError.HTTP,
            "401 Unauthorized" to PlannerError.KEY,
            "403 Forbidden" to PlannerError.RESTRICTED,
            "429 Too Many Requests" to PlannerError.LIMIT,
            "503 Service Unavailable" to PlannerError.TEMPORARY
        )) {
            val result = exchange { socket, _ ->
                val target = "http://127.0.0.1:${socket.localPort}/v1/redirected"
                val headers = "HTTP/1.1 $status\r\nLocation: $target\r\nConnection: close\r\n\r\n"
                socket.getOutputStream().write((headers + body).toByteArray())
            }
            assertEquals(reason, result.error)
            assertTrue(result.steps.isEmpty())
        }
    }

    @Test fun creditLimitsAreDistinctFromTemporaryOrOversizedRequests() {
        for ((reason, expected) in listOf(
            "key_limit" to PlannerError.LIMIT,
            "in_flight_budget_exhausted" to PlannerError.TEMPORARY,
            "weight_exceeds_budget" to PlannerError.INPUT_LIMIT
        )) {
            val result = exchange { socket, _ ->
                val headers = "HTTP/1.1 402 Payment Required\r\nConnection: close\r\n\r\n"
                val error = """{"error":{"code":402,"metadata":{"reason":"$reason"}}}"""
                socket.getOutputStream().write((headers + error).toByteArray())
            }
            assertEquals(expected, result.error)
            assertTrue(result.steps.isEmpty())
        }
    }

    @Test fun rateLimitedCatalogReportsAProblemInsteadOfAnEmptySuccess() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val client = PlannerClient(PlannerConfig("http://127.0.0.1:${server.localPort}/v1", ""))
            val task = FutureTask { client.listModels() }
            Thread(task).start()
            server.accept().use { socket ->
                socket.soTimeout = 5000
                val input = socket.getInputStream().bufferedReader()
                assertEquals("GET /v1/models HTTP/1.1", input.readLine())
                val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                assertFalse(headers.any { it.startsWith("Authorization:", ignoreCase = true) })
                socket.getOutputStream().write("HTTP/1.1 429 Limited\r\nConnection: close\r\n\r\n{}".toByteArray())
            }
            val catalog = task.get(5, TimeUnit.SECONDS)
            assertTrue(catalog.models.isEmpty())
            assertEquals(PlannerError.LIMIT, catalog.error)
        }
    }

    @Test fun rejectOversizedRepliesWithOrWithoutContentLength() {
        for (length in listOf("Content-Length: 65537\r\n", "")) {
            val result = exchange { socket, _ ->
                val headers = "HTTP/1.1 200 OK\r\n${length}Connection: close\r\n\r\n"
                val payload = if (length.isEmpty()) body.padEnd(65537) else ""
                socket.getOutputStream().write((headers + payload).toByteArray())
            }
            assertEquals(PlannerError.INVALID_REPLY, result.error)
            assertTrue(result.steps.isEmpty())
        }
    }
}
