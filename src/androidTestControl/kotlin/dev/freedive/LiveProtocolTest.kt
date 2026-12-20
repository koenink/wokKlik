package dev.freedive

import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveProtocolTest {
    private val openai = ModelProvider.OPENAI
    private fun config(model: String) = PlannerConfig(openai.url, model, "example-key", provider = openai)

    @Test fun offerUsesOnlyTheSelectedOpenAiKeyAndNegotiatesClientDelegation() {
        val request = config("example-chat").liveOffer("example-offer")
        assertEquals("https://api.openai.com/v1/live/sessions", request.url.toString())
        assertEquals("Bearer example-key", request.header("Authorization"))
        val text = Buffer().apply { request.body!!.writeTo(this) }.readUtf8()
        assertFalse(text.contains("example-key"))
        val body = JSONObject(text)
        val session = body.getJSONObject("session")
        assertEquals("gpt-live-1.2", session.getString("model"))
        assertFalse(session.getBoolean("store"))
        assertEquals("client", session.getJSONObject("delegation").getString("type"))
        assertEquals("webrtc", body.getJSONObject("transport").getString("type"))
        assertEquals("example-offer", body.getJSONObject("transport").getString("sdp"))
    }

    @Test fun accountKeysCustomServersAndVoiceModelsNeverBecomeVideoPlanners() {
        val account = ProviderAccount.chatGpt("example", JSONObject()
            .put("scope", "chatgpt.tokens.use.direct").put("token_type", "Bearer")
            .put("access_token", "synthetic").put("expires_in", 3600))
        listOf(PlannerConfig("https://example.test/v1", "test", "example-key"),
            PlannerConfig(openai.url, "test", "example-key"),
            PlannerConfig(openai.url, "test", provider = ModelProvider.CHATGPT, account = account),
            PlannerConfig.phone(), config("gpt-live-1.2"), config("gpt-realtime-2.1")
        ).forEach {
            assertFalse(it.supportsLiveVideo)
            assertTrue(runCatching { it.liveOffer("offer") }.isFailure)
        }
        val catalog = """{"data":[{"id":"example"},{"id":"gpt-live-1.2"},{"id":"gpt-realtime"}]}""".toByteArray()
        assertEquals(listOf("example", "gpt-realtime"), parseModelIds(catalog, openai))
    }

    @Test fun answerMustBeABoundedWebRtcSessionWithAudioAndVideo() {
        val answer = """{"session":{"id":"test"},"transport":{"type":"webrtc","sdp":"v=0\r\nm=audio 1\r\nm=video 2\r\n"}}"""
        assertEquals("test", LiveAnswer.parse(answer).id)
        for (bad in listOf(answer.replace("webrtc", "http"), answer.replace("m=video", "other"),
            answer.replace("test", ""), answer.replace("test", "a".repeat(257)), answer.replace("m=audio", "other"),
            answer.replace("\"id\":", "\"id\":null,\"id\":"))) {
            assertTrue(runCatching { LiveAnswer.parse(bad) }.isFailure)
        }
    }

    @Test fun onlyFreshUnconsumedInputCanSupplyAnAction() {
        val transcript = LiveTranscript()
        assertNull(transcript.delegate("empty", 300))
        transcript.append("Find", 360, 420)
        transcript.append(" dandelions", 500, 790)
        assertEquals("Find dandelions", transcript.delegate("first", 800))
        assertNull(transcript.delegate("new-id", 900))
        assertTrue(runCatching { transcript.delegate("first", 990) }.isFailure)
        transcript.append("Open Clock", 1010, 1390)
        assertNull(transcript.delegate("stale", 5000))
        transcript.append("Open Calculator", 5100, 5200)
        assertTrue(transcript.answered(5300))
        assertNull(transcript.delegate("answered", 5400))
    }

    @Test fun correctionLateSpeechAndOversizeInputsCannotAuthorizeAnEarlierAction() {
        val speech = LiveTranscript()
        speech.append("Open Clock", 10, 80)
        speech.append(" please", 90, 400)
        assertNull(speech.delegate("early", 210))
        speech.append("Open Clock", 240, 390)
        assertNull(speech.delegate("late", 500))
        speech.append("Open Clock", 510, 560)
        speech.append("x".repeat(MAX_GOAL), 561, 570)
        assertNull(speech.delegate("oversize", 600))
        speech.append("stop", 700, 720)
        assertNull(speech.delegate("stop", 730))
        speech.append("Open Clock", 800, 850)
        assertFalse(speech.answered(820))
        assertEquals("Open Clock", speech.delegate("fresh", 920))
    }
}
