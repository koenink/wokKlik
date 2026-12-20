package dev.freedive

import android.app.UiAutomation
import android.content.Intent
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack

// Opt in on an empty emulator and choose the full screen in Android's share dialog.
// Both ends of the call run in the test process. No endpoint receives a request.
class LiveLoopbackTest {
    @Test fun liveScreenVoiceAndStop() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveLoopback") == "true")
        check(Build.FINGERPRINT.contains("emu") || Build.MODEL.contains("sdk", true))
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val previous = ModelSession.current
        val quick = context.quickNavigation
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(inst)
        val controls = device.awaitControl()
        val apps = AppDirectory(context).entries()
        val clock = apps.first { it.packageName in setOf("com.android.deskclock", "com.google.android.deskclock") }
        val contacts = apps.first { it.packageName in setOf("com.android.contacts", "com.google.android.contacts") }
        val server = SecondPeer()
        val transport = ModelTransport(OkHttpClient.Builder().addInterceptor(server).build())
        val model = ModelSession(PlannerConfig(ModelProvider.OPENAI.url, "example", "example-key",
            provider = ModelProvider.OPENAI), null, transport)
        try {
            inst.runOnMainSync {
                controls.hide()
                ModelSession.current = model
                context.agentScreenAccess = true
                context.quickNavigation = true
            }
            device.pressHome()
            val screen = inst.startActivitySync(Intent(context, LiveSettings::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            screen.awaitCommandFocus()
            checkNotNull(device.wait(Until.findObject(By.res(context.packageName, "live_action")), 4000)).click()
            assertTrue("No WebRTC offer or screen consent", server.connected.await(75, SECONDS))
            server.send("""{"type":"session.started","session":{"id":"live_test"}}""")
            assertTrue("No decoded screen video", server.video.await(10, SECONDS))
            assertTrue("No audio packets", server.heardAudio())
            // Launchers can stay locked in portrait.
            device.executeShellCommand("am start -W -a android.settings.SETTINGS")
            device.setOrientationLeft()
            assertTrue(device.displayWidth > device.displayHeight)
            assertTrue("Rotation ended the live session", LiveCallService.active)
            assertTrue("Missing landscape video after rotation", server.landscape.await(10, SECONDS))
            device.setOrientationNatural()
            assertTrue("Missing portrait video after rotation", server.portrait.await(10, SECONDS))
            assertTrue(LiveCallService.active)
            device.pressHome()
            device.waitForIdle()
            server.send("""{"type":"session.output_transcript.delta","delta":"Open Contacts","start_ms":0,"end_ms":100}""")
            server.send("""{"type":"session.delegation.created","offset_ms":200,"delegation":{"id":"no_input","type":"delegation","target":"client"}}""")
            val refused = JSONObject(checkNotNull(server.replies.poll(3, SECONDS)))
            assertEquals(context.getString(R.string.call_repeat), refused.getString("content"))
            assertTrue(server.requested.isEmpty())
            server.request("one", "Open Clock", 1000)
            assertEquals("Open Clock", server.requested.poll(8, SECONDS))
            assertTrue("Clock did not open", device.wait(Until.hasObject(By.pkg(clock.packageName)), 8000))
            val result = JSONObject(checkNotNull(server.replies.poll(10, SECONDS)))
            assertEquals("one", result.getString("delegation_id"))
            assertEquals("session.commentary.append", result.getString("type"))
            server.request("draw", "Sketch a paper plane", 3000)
            assertEquals("Sketch a paper plane", server.requested.poll(8, SECONDS))
            val drawing = JSONObject(checkNotNull(server.replies.poll(10, SECONDS)))
            assertEquals("draw", drawing.getString("delegation_id"))
            assertEquals(context.resources.getQuantityString(R.plurals.agent_drew, 2, 2), drawing.getString("content"))
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.agent_save))), 4000))
            assertTrue(device.hasObject(By.desc(context.getString(R.string.stop))))
            assertTrue(LiveCallService.active)
            server.request("two", "Open Contacts", 5000)
            assertEquals("Open Contacts", server.requested.poll(8, SECONDS))
            checkNotNull(device.wait(Until.findObject(By.res(context.packageName, "screen_cancel")), 4000)).click()
            assertTrue("No session close", server.stopped.await(4, SECONDS))
            server.release.countDown()
            assertFalse(LiveCallService.active)
            assertFalse(device.wait(Until.hasObject(By.pkg(contacts.packageName)), 1000))
        } finally {
            device.unfreezeRotation()
            server.release.countDown()
            inst.runOnMainSync {
                controls.hide()
                ModelSession.current = previous
                context.quickNavigation = quick
            }
            server.close()
            config.uiAutomationFlags = flags
        }
    }
}

private class SecondPeer : Interceptor, PeerConnection.Observer, SdpObserver, DataChannel.Observer {
    val connected = CountDownLatch(1)
    val video = CountDownLatch(2)
    val landscape = CountDownLatch(1)
    val portrait = CountDownLatch(1)
    val stopped = CountDownLatch(1)
    val requested = LinkedBlockingQueue<String>()
    val replies = LinkedBlockingQueue<String>()
    val release = CountDownLatch(1)
    private val gathered = CountDownLatch(1)
    private var factory: PeerConnectionFactory? = null
    private lateinit var peer: PeerConnection
    private lateinit var pipe: DataChannel

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
        val result = when (request.url.encodedPath) {
            "/v1/live/sessions" -> {
                val rtc = PeerConnectionFactory.builder().setVideoDecoderFactory(DefaultVideoDecoderFactory(null))
                    .createPeerConnectionFactory().also { factory = it }
                val settings = PeerConnection.RTCConfiguration(emptyList()).apply {
                    sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                }
                peer = checkNotNull(rtc.createPeerConnection(settings, this))
                peer.setAudioRecording(false)
                peer.setAudioPlayout(false)
                val sdp = body.getJSONObject("transport").getString("sdp")
                peer.setRemoteDescription(this, SessionDescription(SessionDescription.Type.OFFER, sdp))
                if (!gathered.await(10, SECONDS)) throw IOException("No local answer")
                JSONObject().put("session", JSONObject().put("id", "live_test"))
                    .put("transport", JSONObject().put("type", "webrtc").put("sdp", peer.localDescription.description))
            }
            "/v1/chat/completions" -> {
                val input = JSONObject(body.getJSONArray("messages").getJSONObject(1).getString("content"))
                val goal = input.getString("goal")
                requested.add(goal)
                val action = JSONObject.quote(when (goal) {
                    "Open Clock" -> """{"open":"Clock","only":true}"""
                    "Sketch a paper plane" -> """{"draw":[[0,3,9,31,89,9,58,85,43,57,9,31],[3,2,43,57,89,9]]}"""
                    "Open Contacts" -> {
                        release.await(12, SECONDS)
                        """{"open":"Contacts"}"""
                    }
                    else -> throw IOException("Unexpected voice goal")
                })
                JSONObject("""{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":$action}}]}""")
            }
            else -> throw IOException("Unexpected endpoint")
        }
        return Response.Builder().request(request).code(200).message("OK").protocol(Protocol.HTTP_1_1)
            .body(result.toString().toResponseBody()).build()
    }

    fun request(id: String, text: String, time: Int) {
        send("""{"type":"session.input_transcript.delta","delta":"$text","start_ms":$time,"end_ms":${time + 500}}""")
        send("""{"type":"session.delegation.created","offset_ms":${time + 600},"delegation":{"id":"$id","type":"delegation","target":"client"}}""")
    }

    fun send(json: String) {
        check(pipe.send(DataChannel.Buffer(ByteBuffer.wrap(json.toByteArray()), false)))
    }

    fun heardAudio(): Boolean {
        val packet = CountDownLatch(1)
        peer.getStats { report ->
            if (report.statsMap.values.any {
                it.type == "inbound-rtp" && it.members["kind"] == "audio" &&
                    (it.members["bytesReceived"] as? Number)?.toLong()?.let { bytes -> bytes > 0 } == true
            }) packet.countDown()
        }
        return packet.await(2, SECONDS)
    }

    override fun onDataChannel(channel: DataChannel) {
        pipe = channel
        channel.registerObserver(this)
        onStateChange()
    }

    override fun onStateChange() {
        if (pipe.state() == DataChannel.State.OPEN) connected.countDown()
    }
    override fun onBufferedAmountChange(amount: Long) = Unit
    override fun onMessage(buffer: DataChannel.Buffer) {
        val message = ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }.decodeToString()
        if (JSONObject(message).getString("type") == "session.close") stopped.countDown() else replies.add(message)
    }
    override fun onTrack(transceiver: RtpTransceiver) {
        (transceiver.receiver.track() as? VideoTrack)?.addSink { frame ->
            video.countDown()
            if (frame.rotatedWidth > frame.rotatedHeight) landscape.countDown()
            else if (landscape.count == 0L) portrait.countDown()
        }
    }

    override fun onCreateSuccess(answer: SessionDescription) = peer.setLocalDescription(this, answer)
    override fun onSetSuccess() {
        if (peer.signalingState() == PeerConnection.SignalingState.HAVE_REMOTE_OFFER) {
            peer.createAnswer(this, MediaConstraints())
        }
    }
    override fun onCreateFailure(message: String) = Unit
    override fun onSetFailure(message: String) = Unit
    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
        if (state == PeerConnection.IceGatheringState.COMPLETE) gathered.countDown()
    }
    override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
    override fun onIceCandidate(candidate: IceCandidate) = Unit
    override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) = Unit
    override fun onAddStream(stream: MediaStream) = Unit
    override fun onRemoveStream(stream: MediaStream) = Unit
    override fun onRenegotiationNeeded() = Unit

    fun close() {
        if (::pipe.isInitialized) pipe.dispose()
        if (::peer.isInitialized) peer.dispose()
        factory?.dispose()
    }
}
