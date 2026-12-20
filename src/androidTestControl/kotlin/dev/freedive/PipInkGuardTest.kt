package dev.freedive

import android.app.UiAutomation
import android.graphics.Rect
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PipInkGuardTest {
    @Test fun stopRetiresThePendingCanvasCheck() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("controlVoice") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val config = Configurator.getInstance()
        val flags = config.uiAutomationFlags
        val checking = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val rejected = CountDownLatch(1)
        var ink: PipInkOverlay? = null
        var verifier: Thread? = null
        var retiredReply = false
        var accepted = true
        try {
            config.uiAutomationFlags = flags or UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
            val device = UiDevice.getInstance(inst)
            val service = device.awaitControl()
            val worker = service.reads.submit<Thread> { Thread.currentThread() }.get(5, SECONDS)
            device.pressHome()
            device.waitForIdle()
            val drawing = requireNotNull(InkDrawing.from(listOf(listOf(0, 2, 10, 20, 90, 80))))
            inst.runOnMainSync {
                assertTrue(service.showHandle())
                service.hide()
                ink = PipInkOverlay(service)
            }
            val area = Rect(service.area)
            val stop = Rect(area.left, area.top, area.left + service.size, area.top + service.size)
            // Both checks refuse the drawing, so the test never injects a gesture.
            inst.runOnMainSync {
                assertTrue(checkNotNull(ink).write(drawing, area, stop, {
                    verifier = Thread.currentThread()
                    checking.countDown()
                    resume.await(5, SECONDS)
                    false
                }) { retiredReply = true })
            }
            assertTrue(checking.await(5, SECONDS))
            assertSame(worker, verifier)
            inst.runOnMainSync {
                val overlay = checkNotNull(ink)
                overlay.clear()
                assertTrue(overlay.write(drawing, area, stop, { false }) {
                    accepted = it
                    rejected.countDown()
                })
            }
            resume.countDown()
            assertTrue(rejected.await(5, SECONDS))
            assertFalse(accepted)
            assertFalse(retiredReply)
        } finally {
            resume.countDown()
            inst.runOnMainSync { ink?.close() }
            config.uiAutomationFlags = flags
        }
    }
}
