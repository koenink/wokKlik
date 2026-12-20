package dev.freedive

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class ProviderLoginTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun browserRequestsUseIndependentChallengesAndFixedProviders() {
        val callback = "http://127.0.0.1:55555/auth/callback"
        fun start(provider: ModelProvider) = ProviderLogin(provider, context, newAccount = true).authorize(callback)
        val chat = start(ModelProvider.CHATGPT)
        val next = start(ModelProvider.CHATGPT)
        val router = start(ModelProvider.OPENROUTER)
        assertEquals("auth.openai.com", chat.host)
        assertEquals("dynamic_agent_client", chat.getQueryParameter("client_id"))
        assertEquals("Freedive", chat.getQueryParameter("agent_name_hint"))
        assertEquals(callback, chat.getQueryParameter("redirect_uri"))
        assertEquals("https://api.openai.com/v1", chat.getQueryParameter("resource"))
        assertEquals(chat.getQueryParameter("ext_agent_host_id"), next.getQueryParameter("ext_agent_host_id"))
        assertNotEquals(next.getQueryParameter("nonce"), chat.getQueryParameter("nonce"))
        assertEquals("openrouter.ai", router.host)
        assertEquals(callback, router.getQueryParameter("callback_url"))
        assertNull(router.getQueryParameter("client_id"))
        for (uri in listOf(chat, next, router)) {
            assertEquals("https", uri.scheme)
            assertEquals("S256", uri.getQueryParameter("code_challenge_method"))
            assertEquals(43, uri.getQueryParameter("code_challenge")?.length)
            assertNull(uri.getQueryParameter("code_verifier"))
        }
        for (name in listOf("state", "code_challenge")) {
            assertEquals(3, setOf(chat, next, router).map { it.getQueryParameter(name) }.toSet().size)
        }
    }

    @Test fun loopbackConsumesOneStateBoundCodeAndDoesNotReflectIt() {
        BrowserSignIn().use { server ->
            val task = FutureTask { server.await("proof", "Return to Freedive") }
            Thread(task).start()
            val response = URL(server.callback + "?state=proof&code=sample&client_id=signed").openConnection() as HttpURLConnection
            response.readTimeout = 3000
            assertEquals("Return to Freedive", response.inputStream.bufferedReader().use { it.readText() })
            val received = requireNotNull(task.get(5, TimeUnit.SECONDS))
            assertEquals("sample", received.code)
            assertEquals("signed", received.client)
        }
    }

    @Test fun openRouterCanCancelOnlyAtItsOneTimeReturnAddress() {
        BrowserSignIn(ModelProvider.OPENROUTER).use { server ->
            val path = URL(server.callback).path
            assertNotEquals("/auth/callback", path)
            BrowserSignIn(ModelProvider.OPENROUTER).use { other -> assertNotEquals(path, URL(other.callback).path) }
            for (query in listOf("code=x", "state=wrong&code=x", "error=access_denied&state=wrong",
                "error=access_denied&code=x", "state=proof&state=proof&code=x")) {
                assertThrows(IllegalArgumentException::class.java) {
                    loginCallback("GET $path?$query HTTP/1.1", "proof", path)
                }
            }
            assertThrows(IllegalArgumentException::class.java) {
                loginCallback("GET /auth/callback?error=access_denied HTTP/1.1", "proof")
            }
            val task = FutureTask { server.await("proof", "Return to Freedive") }
            Thread(task).start()
            val response = URL(server.callback + "?error=access_denied").openConnection() as HttpURLConnection
            response.readTimeout = 3000
            assertEquals("Return to Freedive", response.inputStream.bufferedReader().use { it.readText() })
            assertNull(task.get(5, TimeUnit.SECONDS))
        }
    }

    @Test fun aFailedCodeExchangeRetainsOnlyTheIssuedIdAndPreservesTheKnownAccount() {
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("test_$name", mode)
        }
        val store = isolated.getSharedPreferences("model_registration", 0)
        store.edit().clear().putString("client", "known").putString("subject_hash", "identity").apply()
        try {
            val route = "http://127.0.0.1:55555/auth/callback"
            val fresh = ProviderLogin(ModelProvider.CHATGPT, isolated, newAccount = true)
            assertEquals("dynamic_agent_client", fresh.authorize(route).getQueryParameter("client_id"))
            assertThrows(IllegalArgumentException::class.java) { fresh.issuedClient(LoginCode("sample", null)) }
            assertEquals("issued", fresh.issuedClient(LoginCode("sample", "issued")))
            val retry = ProviderLogin(ModelProvider.CHATGPT, isolated)
            assertEquals("issued", retry.authorize(route).getQueryParameter("client_id"))
            assertThrows(IllegalArgumentException::class.java) { retry.issuedClient(LoginCode("sample", "other")) }
            assertEquals("known", store.getString("client", null))
            assertEquals("identity", store.getString("subject_hash", null))
            assertFalse(store.all.values.contains("sample"))
        } finally {
            store.edit().clear().apply()
        }
    }

    @Test fun expiredSignInWithoutARefreshTokenCannotMakeARequest() {
        val grant = JSONObject().put("scope", "resource.invoke chatgpt.tokens.use.direct")
            .put("access_token", "example").put("token_type", "Bearer").put("expires_in", 1)
        val account = ProviderAccount.chatGpt("app", grant)
        repeat(2) {
            val failure = assertThrows(ProviderFailure::class.java) { account.bearer() }
            assertEquals(PlannerError.SIGN_IN, failure.reason)
        }
    }

    @Test fun verifyIdentityRequiresCurrentSignatureNonceAudienceAndIssuer() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val key = pair.public as RSAPublicKey
        fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val jwk = JSONObject().put("kid", "test").put("kty", "RSA")
            .put("n", b64(key.modulus.toByteArray())).put("e", b64(key.publicExponent.toByteArray()))
        val keys = JSONObject().put("keys", JSONArray().put(jwk))
        val claims = JSONObject().put("iss", "https://auth.openai.com").put("aud", "client")
            .put("exp", System.currentTimeMillis() / 1000 + 90).put("nonce", "start").put("sub", "example")
        fun signed(): String {
            val header = b64("""{"kid":"test","alg":"RS256"}""".toByteArray())
            val input = "$header.${b64(claims.toString().toByteArray())}"
            val signer = Signature.getInstance("SHA256withRSA")
            signer.initSign(pair.private)
            signer.update(input.toByteArray())
            return "$input.${b64(signer.sign())}"
        }
        val jwt = signed()
        assertTrue(verifyIdentity(jwt, keys, "client", "start").isNotBlank())
        assertThrows(Exception::class.java) { verifyIdentity(jwt.dropLast(4), keys, "client", "start") }
        assertThrows(IllegalArgumentException::class.java) { verifyIdentity(jwt, keys, "other", "start") }
        assertThrows(IllegalArgumentException::class.java) { verifyIdentity(jwt, keys, "client", "other") }
        claims.put("iss", "https://example.invalid")
        assertThrows(IllegalArgumentException::class.java) { verifyIdentity(signed(), keys, "client", "start") }
        claims.put("iss", "https://auth.openai.com").put("exp", 0)
        assertThrows(IllegalArgumentException::class.java) { verifyIdentity(signed(), keys, "client", "start") }
    }

    @Test fun identityAloneDoesNotEnableInferenceAndTokensStayWithTheirIssuer() {
        val response = JSONObject().put("scope", "openid profile email").put("expires_in", 3600)
            .put("token_type", "Bearer").put("access_token", "synthetic-token")
        assertThrows(PlanPermissionMissing::class.java) { ProviderAccount.chatGpt("app", response) }
        response.put("scope", "resource.invoke chatgpt.tokens.use.direct")
        val account = ProviderAccount.chatGpt("app", response)
        val chat = ModelProvider.CHATGPT
        fun config(provider: ModelProvider) = PlannerConfig(provider.url, "demo", provider = provider, account = account)
        assertEquals("https://api.openai.com/v1/responses", config(chat).endpoint.toString())
        assertFalse(PlannerConfig(chat.url, "demo", "synthetic", provider = chat).isValid)
        assertFalse(config(ModelProvider.OPENAI).isValid)
        assertFalse(config(ModelProvider.OPENROUTER).isValid)
        assertFalse(PlannerConfig("https://other.example/v1", "demo", account = account).isValid)
        assertFalse(account.toString().contains("synthetic"))
        account.signOut()
        assertThrows(IllegalStateException::class.java) { account.bearer() }
    }

    @Test fun planCatalogAndResponseStreamUseTheirOwnContract() {
        val models = """{"models":[{"slug":"x","visibility":"hide"},{"slug":"z","display_name":"First","visibility":"list"},{"slug":"a","visibility":"list"}]}"""
        assertEquals(listOf(ListedModel("z", "First"), ListedModel("a", "a")), chatGptCatalog(models.toByteArray()))
        val goal = "Open calendar"
        val body = JSONObject(plannerBody("z", goal, emptyList(), provider = ModelProvider.CHATGPT).decodeToString())
        assertTrue(body.getBoolean("stream"))
        assertFalse(body.getBoolean("store"))
        assertFalse(body.has("max_output_tokens") || body.has("messages"))
        assertEquals("user", body.getJSONArray("input").getJSONObject(0).getString("role"))
        val output = """{"type":"message","role":"assistant","status":"completed","content":[{"type":"output_text","text":"[{\"open\":\"CALENDAR\"}]"}]}"""
        val partial = """data: {"type":"response.output_text.delta","delta":"["}""" + "\n\n"
        val complete = """data: {"type":"response.completed","response":{"status":"completed","output":[$output],"usage":{"input_tokens":8,"output_tokens":4}}}"""
        fun parse(text: String) = chatGptReply(text.toByteArray(), goal, emptyList()).checkedFor(goal, emptyList())
        val result = parse(partial + complete)
        assertEquals(listOf(ControlStep.Open(Destination.CALENDAR)), result.steps)
        assertEquals(PlannerUsage(8, 4), result.usage)
        assertEquals(PlannerError.PROVIDER_REFUSED, parse(complete.replace("output_text", "refusal")).error)
        assertEquals(PlannerError.HTTP, parse("data: {\"type\":\"error\"}\n" + complete).error)
        for (bad in listOf(partial, complete + "\n" + complete, complete.replace("CALENDAR", "CAMERA"),
            complete.replace("message", "function_call"), complete.replace("[$output]", "[$output,$output]"),
            complete.replace("\"status\":", "\"status\":\"incomplete\",\"status\":"),
            complete + "{}", "data: [DONE]\n" + complete)) {
            assertEquals(PlannerError.INVALID_REPLY, parse(bad).error)
        }
    }

    @Test fun streamingFailuresDoNotRetryAsMalformedActions() {
        val events = mapOf(
            "subscription_sharing_usage_limit_exceeded" to PlannerError.LIMIT,
            "subscription_sharing_usage_unavailable" to PlannerError.TEMPORARY,
            "subscription_sharing_user_not_eligible" to PlannerError.RESTRICTED,
            "subscription_sharing_unsupported_capability" to PlannerError.RESTRICTED,
            "subscription_sharing_invalid_user" to PlannerError.SIGN_IN
        )
        fun check(event: String, reason: PlannerError) {
            val reply = chatGptReply("data: $event".toByteArray(), "Draw a flower", emptyList(), agent = true)
            assertEquals(reason, reply.error)
            assertNull(reply.action)
        }
        events.forEach { (code, reason) ->
            check("""{"type":"response.failed","response":{"error":{"code":"$code"}}}""", reason)
            check("""{"type":"error","code":"$code"}""", reason)
        }
        check("""{"type":"response.incomplete","response":{"incomplete_details":{"reason":"max_output_tokens"}}}""",
            PlannerError.OUTPUT_LIMIT)
        check("""{"type":"response.refusal.done"}""", PlannerError.PROVIDER_REFUSED)
    }

    @Test fun aLargeStreamCanFinishADrawingButAnOversizedEventStillFails() {
        val padding = "x".repeat(220)
        val drawing = """{"draw":[[1,3,0,1,2,3],[2,3,0,1,4,6]]}"""
        fun delta(text: String) =
            """data: {"type":"response.output_text.delta","delta":${JSONObject.quote(text)},"padding":"$padding"}""" + "\r\n\r\n"
        val part = """{"type":"output_text","text":${JSONObject.quote(" ".repeat(4096) + drawing)}}"""
        val output = """{"type":"message","role":"assistant","status":"completed","content":[$part]}"""
        val done = """data: {"type":"response.completed","response":{"status":"completed","output":[$output]}}"""
        fun parse(stream: String) = chatGptReply(stream.byteInputStream(), "Draw a flower", emptyList(), agent = true)
        val stream = delta(" ").repeat(4096) + delta(drawing) + done
        val response = parse(stream)
        assertEquals(2, (response.action as AgentAction.Draw).drawing.strokeCount)
        val oversized = stream.replaceFirst(padding, "x".repeat(262144))
        assertEquals(PlannerError.INVALID_REPLY, parse(oversized).error)
    }
}
