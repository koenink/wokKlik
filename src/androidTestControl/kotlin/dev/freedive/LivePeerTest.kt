package dev.freedive

import android.content.Intent
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePeerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun offerNegotiatesVoiceScreenAndCommandsBeforeMediaStarts() {
        val ready = CountDownLatch(1)
        val failed = CountDownLatch(1)
        var offer = ""
        var unexpected = false
        var mainThread = true
        lateinit var peer: LivePeer
        instrumentation.runOnMainSync {
            // An empty grant cannot open the screen. The offer needs no media or server.
            peer = LivePeer(instrumentation.targetContext, Intent(), onOffer = {
                mainThread = Looper.myLooper() == Looper.getMainLooper()
                offer = it
                ready.countDown()
            }, onEvent = { unexpected = true }, onFailure = {
                mainThread = mainThread && Looper.myLooper() == Looper.getMainLooper()
                ready.countDown()
                failed.countDown()
            }, onVideoStopped = { unexpected = true })
            assertFalse(peer.send("{}"))
            peer.start()
        }
        try {
            assertTrue(ready.await(15, TimeUnit.SECONDS))
            assertTrue("WebRTC could not negotiate audio", "m=audio " in offer)
            assertTrue("No data channel", "m=application " in offer)
            val video = offer.substringAfter("m=video ", "").substringBefore("\nm=")
            assertTrue("Expected send-only H.264", "a=sendonly" in video && "H264/" in video)
            instrumentation.runOnMainSync { peer.answer("invalid answer") }
            assertTrue(failed.await(5, TimeUnit.SECONDS))
            assertTrue(mainThread)
            assertFalse(unexpected)
        } finally {
            instrumentation.runOnMainSync {
                peer.close()
                assertFalse(peer.send("{}"))
            }
        }
    }

    @Test fun stoppingDuringNegotiationDropsQueuedCallbacks() {
        val callback = CountDownLatch(1)
        instrumentation.runOnMainSync {
            val peer = LivePeer(instrumentation.targetContext, Intent(), { callback.countDown() },
                { callback.countDown() }, { callback.countDown() }, { callback.countDown() })
            peer.start()
            peer.close()
            peer.enableMedia()
            peer.close()
            assertFalse(peer.send("{}"))
        }
        assertFalse(callback.await(250, TimeUnit.MILLISECONDS))
    }

    @Test fun captureFitsEncoderWithoutStretchingAcrossRotations() {
        assertEquals(576 to 1280, captureDimensions(1080, 2400))
        assertEquals(1280 to 576, captureDimensions(2400, 1080))
        assertEquals(720 to 720, captureDimensions(1600, 1600))
        assertEquals(446 to 612, captureDimensions(445, 611))
    }
}
