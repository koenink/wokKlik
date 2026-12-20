package dev.freedive

import android.app.UiAutomation
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

class FollowUpTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val config = Configurator.getInstance()
    private val flags = config.uiAutomationFlags
    private val delay = config.waitForIdleTimeout
    private val original = ModelSession.current
    private lateinit var device: UiDevice
    private lateinit var service: ControlService
    private lateinit var server: ServerSocket
    private fun model() = ModelSession(PlannerConfig("http://127.0.0.1:${server.localPort}/v1", "test"), null)
    private fun view(id: String) = By.res(inst.targetContext.packageName, id)
    private fun visible(id: String) = checkNotNull(device.wait(Until.findObject(view(id)), 6_000)) {
        "Missing $id. Pip status ${device.findObject(view("screen_progress"))?.text}"
    }

    @Before fun connect() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        config.waitForIdleTimeout = 140
        device = UiDevice.getInstance(inst)
        service = device.awaitControl()
        server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 8_000 }
        inst.runOnMainSync {
            service.hide()
            ModelSession.current = model()
        }
        device.pressHome()
        device.waitForIdle()
    }

    @After fun restore() {
        if (::server.isInitialized) {
            server.close()
            inst.runOnMainSync {
                service.hide()
                ModelSession.current = original
            }
        }
        config.uiAutomationFlags = flags
        config.waitForIdleTimeout = delay
    }

    private fun respond(goal: String, action: String, previous: Pair<String, String>?) {
        if (previous == null) inst.runOnMainSync { check(service.startGoal(goal)) }
        server.accept().use { socket ->
            socket.soTimeout = 5_000
            val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }
            val size = headers.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
            val json = JSONObject(ByteArray(size) { input.read().toByte() }.decodeToString())
            val user = JSONObject(json.getJSONArray("messages").getJSONObject(1).getString("content"))
            assertEquals(goal, user.getString("goal"))
            assertFalse(user.has("screen"))
            if (previous == null) assertFalse(user.has("previous"))
            else with(user.getJSONObject("previous")) {
                assertEquals(2, length())
                assertEquals(previous.first, getString("goal"))
                assertEquals(previous.second, getString("answer"))
            }
            val reply = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":${JSONObject.quote(action)}}}]}"""
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$reply".toByteArray())
        }
    }

    private fun answer(goal: String, text: String, previous: Pair<String, String>? = null) {
        respond(goal, JSONObject().put("answer", text).toString(), previous)
        assertTrue(device.wait(Until.hasObject(view("pip_answer_text").text(text)), 6_000))
        assertFalse(visible("pip_follow_up_send").isEnabled)
    }

    private fun type(text: String) {
        visible("pip_follow_up").click()
        visible("pip_follow_up").text = text
        assertTrue(device.wait(Until.hasObject(view("pip_follow_up_send").enabled(true)), 3_000))
    }

    @Test fun aFollowUpCanContinueAClarificationWithoutReopeningPip() {
        val first = "How far is one lap?"
        val clarification = "Of which track?"
        answer(first, clarification)
        type("A standard running track")
        visible("pip_follow_up_send").click()
        answer("A standard running track", "400 meters.", first to clarification)
        type("And two?")
        device.pressEnter()
        answer("And two?", "800 meters.", "A standard running track" to "400 meters.")
        visible("pip_answer_close").click()
        visible("control_handle")
        answer("Hi", "Hello!")
    }

    @Test fun aClarifiedDestinationPreviewsThePreviousUserTopic() {
        val first = "Search for puffins"
        val reply = "Where would you like to look for them?"
        answer(first, reply)
        type("YouTube")
        visible("pip_follow_up_send").click()
        respond("YouTube", """{"search":"YOUTUBE","query":"puffins"}""", first to reply)
        visible("screen_approve")
        val preview = visible("screen_progress").text
        assertTrue("puffins" in preview && "YouTube" in preview)
        visible("screen_cancel").click()
        assertEquals(device.launcherPackageName, device.currentPackageName)
    }

    @Test fun stopAndChangedModelsEndTheConversationLocally() {
        answer("Hi", "Hello!")
        type("Stop")
        visible("pip_follow_up_send").click()
        visible("control_handle")
        answer("How many eggs in a dozen?", "Twelve.")
        type("How about a half dozen?")
        inst.runOnMainSync { ModelSession.current = model() }
        visible("pip_follow_up_send").click()
        visible("control_handle")
        answer("Hello", "Hi!")
    }

    @Test fun anInvalidReplyStaysLocalAndLeavingTheAppClearsIt() {
        answer("Hi", "Hello!")
        type("person@example.org")
        visible("pip_follow_up_send").click()
        assertEquals("person@example.org", visible("pip_follow_up").text)
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        visible("control_handle")
        assertFalse(device.hasObject(view("pip_follow_up")))
        device.pressHome()
        device.waitForIdle()
        answer("Hello", "Hi!")
    }
}
