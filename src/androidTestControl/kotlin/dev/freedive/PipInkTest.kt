package dev.freedive

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.util.JsonReader
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipInkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun read(rows: String) = JsonReader(StringReader(rows)).use { InkDrawing.read(it) }

    @Test fun acceptsOnlyBoundedIntegerRows() {
        assertEquals(2, read("[[1,3,0,0,12,14,100,100],[7,2,8,70,3,61]]")?.strokeCount)
        for (rows in listOf("[]", "[null]", "[[1,2,1,0,20,30]", "[[1,2,1,0,20,30],{}]",
            "[[false,1,1,0,2,2]]", "[[1,1,1,0,2.1,2]]", "[[1,1,1,0,1e2,2]]",
            "[[1,1,\"1\",0,2,2]]", "[[1,1,1,0,2,2147483648]]")) {
            assertNull(rows, read(rows))
        }
    }

    @Test fun inkAdvancesWithTheNibAndRejectsNativeTaps() {
        val drawing = requireNotNull(read("[[0,7,10,50,90,50],[1,8,40,60,40,60],[4,5,2,2,3,2]]"))
        val page = RectF(0f, 0f, 500f, 500f)
        val (line, dot, tiny) = drawing.strokes.map { InkLine(it, page) }
        val image = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val tip = FloatArray(2)
        line.point(0.5f, tip)
        assertEquals(250f, tip[0], 0.5f)
        assertEquals(250f, tip[1], 0.5f)
        line.paint(canvas, paint, 0.5f)
        assertEquals(255, Color.alpha(image.getPixel(185, 250)))
        assertEquals(Color.TRANSPARENT, image.getPixel(370, 250))
        line.paint(canvas, paint, 1f)
        assertEquals(255, Color.alpha(image.getPixel(370, 250)))
        dot.paint(canvas, paint, 1f)
        assertEquals(255, Color.alpha(image.getPixel(200, 300)))
        assertTrue(line.movesPast(16f))
        assertFalse(dot.movesPast(16f))
        assertFalse(tiny.movesPast(16f))
        image.recycle()
    }

    @Test fun liftsBetweenStrokesAndLeavesStopUncovered() {
        val drawing = requireNotNull(read("[[1,7,10,20,90,20],[4,7,10,80,90,80]]"))
        instrumentation.runOnMainSync {
            val page = RectF(50f, 50f, 550f, 550f)
            val sheet = RectF(15f, 15f, 585f, 585f)
            val stop = RectF(450f, 390f, 570f, 520f)
            val view = PipInkView(instrumentation.targetContext, drawing, page, sheet, stop)
            view.layout(0, 0, 600, 600)
            val image = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
            view.seek(view.duration)
            view.draw(Canvas(image))
            val first = image.getPixel(300, 150)
            val second = image.getPixel(300, 450)
            assertTrue(Color.red(first) > Color.blue(first))
            assertTrue(Color.red(second) < Color.blue(second))
            assertTrue(Color.green(image.getPixel(300, 300)) >= 234)
            assertEquals(Color.TRANSPARENT, image.getPixel(470, 450))
            image.recycle()
        }
    }

    @Test fun newlyWrappedControlsMoveTheWholeSheetWithoutLosingTheFirstLine() {
        val drawing = requireNotNull(read("[[0,6,0,0,100,0],[6,6,0,100,100,100]]"))
        instrumentation.runOnMainSync {
            val sheet = RectF(20f, 100f, 580f, 660f)
            val view = PipInkView(instrumentation.targetContext, drawing, sheet.inkPage(), sheet, RectF())
            view.layout(0, 0, 600, 700)
            view.seek(view.duration)
            val resized = RectF(100f, 275f, 500f, 675f)
            view.avoid(RectF(0f, 0f, 600f, 255f)) { resized }
            val image = Bitmap.createBitmap(600, 700, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            assertEquals(Color.TRANSPARENT, image.getPixel(300, 140))
            assertEquals(0xFF352737.toInt(), image.getPixel(300, 305))
            assertEquals(0xFFEA5684.toInt(), image.getPixel(300, 645))
            image.recycle()
        }
    }

    @Test fun aGestureNeedsTheWholePageInOneUnobscuredWindow() {
        val page = Rect(150, 200, 450, 500)
        val window = Region(0, 100, 600, 600)
        val beside = Region(450, 200, 590, 550)
        val partial = Region(449, 320, 560, 340)
        val floating = Region(210, 290, 260, 340)
        val cutout = Region(window).apply { op(floating, Region.Op.DIFFERENCE) }
        val border = Region(window).apply { op(page, Region.Op.DIFFERENCE) }
        assertTrue(clearInkPage(page, window, listOf(beside, border)))
        assertFalse(clearInkPage(page, cutout, emptyList()))
        assertFalse(clearInkPage(page, window, listOf(beside, partial)))
        assertFalse(clearInkPage(page, window, listOf(floating)))
        assertFalse(clearInkPage(Rect(), window, emptyList()))
    }

    @Test fun gestureBoundsIncludeBothEndPointsAndDisplayInsets() {
        val drawing = requireNotNull(read("[[0,4,0,0,100,100]]"))
        instrumentation.runOnMainSync {
            val display = Rect(60, 96, 900, 1600)
            val page = RectF(20f, 40f, 520f, 540f)
            val view = PipInkView(instrumentation.targetContext, drawing, page, null, RectF())
            val bounds = view.gestureBounds(display)
            assertEquals(Rect(80, 136, 581, 637), bounds)
            assertFalse(clearInkPage(bounds, Region(display), listOf(Region(580, 636, 600, 680))))
        }
    }

    @Test fun paintsBeforeTheLastChunkAndKeepsTheFirstLineThroughValidation() = withHost { host ->
        val paper = RectF(10f, 10f, 190f, 190f)
        val page = RectF(20f, 20f, 180f, 180f)
        val image = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val painted = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val first = """{"draw":[[0,8,10,20,90,20]"""
        val last = ",[4,8,10,80,90,80]]}"
        lateinit var view: PipInkView
        lateinit var stream: InkStream
        instrumentation.runOnMainSync {
            view = PipInkView(host.context, null, page, paper, RectF())
            host.addView(view, 200, 200)
            stream = InkStream { assertTrue(it.all(view::append)) }
            stream.feed(first)
            view.postOnAnimation(object : Runnable {
                override fun run() {
                    if (!view.isAttachedToWindow) return
                    view.draw(canvas)
                    if (image.getPixel(80, 52) == 0xFF352737.toInt()) painted.countDown()
                    else view.postOnAnimation(this)
                }
            })
        }
        assertTrue(painted.await(10, TimeUnit.SECONDS))
        instrumentation.runOnMainSync {
            val line = view.lines.single()
            stream.feed(last)
            val final = (parseAgentAction(first + last) as AgentAction.Draw).drawing
            assertTrue(view.complete(final) { finished.countDown() })
            assertTrue(view.lines.first() === line)
            assertFalse(view.append(final.strokes.first()))
        }
        assertTrue(finished.await(10, TimeUnit.SECONDS))
        instrumentation.runOnMainSync {
            view.draw(canvas)
            assertEquals(0xFF352737.toInt(), image.getPixel(115, 52))
            assertEquals(0xFF387BDC.toInt(), image.getPixel(115, 148))
            image.recycle()
        }
    }

    @Test fun mismatchesCancellationAndExternalCanvasesRejectPartialInk() {
        val original = requireNotNull(read("[[1,2,0,0,10,10]]"))
        val changed = requireNotNull(read("[[1,2,0,0,10,11]]"))
        instrumentation.runOnMainSync {
            val paper = RectF(0f, 0f, 200f, 200f)
            val preview = PipInkView(instrumentation.targetContext, null, paper.inkPage(), paper, RectF())
            val external = PipInkView(instrumentation.targetContext, original, paper, null, RectF())
            val stroke = original.strokes.single()
            assertFalse(external.append(stroke))
            assertFalse(external.complete(original) { error("External gesture") })
            assertTrue(preview.append(stroke))
            assertFalse(preview.complete(changed) { error("Mismatched drawing") })
            preview.cancel()
            assertFalse(preview.append(stroke))
            assertFalse(preview.complete(original) { error("Late response") })
        }
    }

    @Test fun detachingOrStoppingInkCannotCompleteAStaleDrawing() = withHost { host ->
        val drawing = requireNotNull(read("[[0,3,20,40,80,60]]"))
        val completed = CountDownLatch(1)
        var stale = false
        var retired = false
        instrumentation.runOnMainSync {
            val paper = RectF(0f, 0f, 200f, 200f)
            fun sheet() = PipInkView(host.context, drawing, paper.inkPage(), paper, RectF()).apply {
                host.addView(this, 200, 200)
            }
            val removed = sheet()
            assertTrue(removed.isAttachedToWindow)
            removed.play { stale = stale || retired }
            host.removeView(removed)
            val stopped = sheet()
            stopped.play { stale = stale || retired }
            stopped.cancel()
            retired = true
            sheet().play { completed.countDown() }
        }
        assertTrue(completed.await(15L, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { assertFalse(stale) }
    }

    @Test fun indicatingATargetRemainsVisibleAfterContactAndClearsOnDetach() = withHost { host ->
        val held = CountDownLatch(1)
        lateinit var pointer: PipCursor
        var contacts = 0
        instrumentation.runOnMainSync {
            pointer = PipCursor(host.context)
            host.addView(pointer)
            pointer.fly(PointF(24f, 24f), PointF(120f, 140f), indicate = true) {
                contacts++
                pointer.postDelayed({ held.countDown() }, 700L)
            }
        }
        assertTrue(held.await(10L, TimeUnit.SECONDS))
        instrumentation.runOnMainSync {
            assertEquals(1, contacts)
            assertEquals(View.VISIBLE, pointer.visibility)
            assertEquals(1f, pointer.alpha, 0f)
            host.removeView(pointer)
            assertEquals(View.GONE, pointer.visibility)
        }
    }

    private fun withHost(test: (FrameLayout) -> Unit) {
        val intent = Intent(instrumentation.targetContext, PipSettings::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(intent)
        lateinit var host: FrameLayout
        try {
            instrumentation.runOnMainSync {
                host = FrameLayout(activity)
                activity.setContentView(host)
            }
            test(host)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun exportRedrawsOnlyTheCompletedInkOnAnOpaqueSquare() {
        val name = drawingName(LocalDateTime.of(2026, 9, 30, 23, 59))
        assertEquals(name, controlLabel(name))
        val drawing = requireNotNull(read("[[0,5,10,50,90,50],[6,4,50,20,50,20]]"))
        val output = ByteArrayOutputStream()
        assertTrue(drawing.writePng(output))
        val bytes = output.toByteArray()
        val page = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        try {
            assertEquals(2048, page.width)
            assertEquals(page.width, page.height)
            assertEquals(255, Color.alpha(page.getPixel(0, 0)))
            assertEquals(0xFF352737.toInt(), page.getPixel(1024, 1024))
            assertEquals(0xFFEA5684.toInt(), page.getPixel(1024, 502))
            assertTrue(Color.green(page.getPixel(1875, 1055)) > 235)
        } finally {
            page.recycle()
        }
    }

    @Test fun theStopBadgeCancelsOnDownExactlyOnceInEveryMood() {
        instrumentation.runOnMainSync {
            var clicks = 0
            val button = PipButton(instrumentation.targetContext).apply {
                stopping = true
                setOnClickListener { clicks++ }
            }
            for ((i, mood) in PipMood.entries.withIndex()) {
                button.mood = mood
                for (event in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val touch = MotionEvent.obtain(0L, 0L, event, 16f, 16f, 0)
                    button.onTouchEvent(touch)
                    touch.recycle()
                    assertEquals(i + 1, clicks)
                }
            }
        }
    }

    @Test fun pointingFromAboveKeepsTheLabelBelowTheTipVisible() {
        val resources = instrumentation.targetContext.resources
        val pointer = PipDrop(resources)
        val image = Bitmap.createBitmap(176, 176, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val scale = 2f / resources.displayMetrics.density
        pointer.draw(canvas, 80f, 80f, scale, preferAbove = true)
        assertEquals(255, Color.alpha(image.getPixel(104, 56)))
        assertEquals(Color.TRANSPARENT, image.getPixel(104, 104))
        image.eraseColor(Color.TRANSPARENT)
        pointer.draw(canvas, 80f, 8f, scale, preferAbove = true)
        assertEquals(255, Color.alpha(image.getPixel(104, 32)))
        image.recycle()
    }

    @Test fun cursorTipStaysOnTargetAtEveryCorner() {
        val resources = instrumentation.targetContext.resources
        val pointer = PipDrop(resources)
        val image = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val scale = 2f / resources.displayMetrics.density
        for (dx in listOf(1, -1)) for (dy in listOf(1, -1)) for (tilt in listOf(-12f, 0f, 12f)) {
            val x = 72 - dx * 64
            val y = 72 - dy * 64
            image.eraseColor(Color.TRANSPARENT)
            pointer.draw(canvas, x.toFloat(), y.toFloat(), scale, tilt)
            assertEquals(1, canvas.saveCount)
            assertTrue(Color.alpha(image.getPixel(x + 2 * dx, y + 2 * dy)) > 180)
            assertEquals(Color.TRANSPARENT, image.getPixel(x - 3 * dx, y - 3 * dy))
            assertEquals(255, Color.alpha(image.getPixel(x + 24 * dx, y + 24 * dy)))
        }
        image.recycle()
    }

    @Test fun aNewCursorFlightRetiresThePreviousAction() {
        val reached = CountDownLatch(1)
        var stale = false
        var arrivals = 0
        instrumentation.runOnMainSync {
            val pointer = PipCursor(instrumentation.targetContext)
            val from = PointF(20f, 20f)
            var retired = false
            pointer.fly(from, PointF(60f, 80f)) { stale = retired }
            retired = true
            pointer.fly(from, PointF(420f, 620f)) {
                arrivals++
                reached.countDown()
            }
        }
        assertTrue(reached.await(10L, TimeUnit.SECONDS))
        instrumentation.runOnMainSync {
            assertFalse(stale)
            assertEquals(1, arrivals)
        }
    }
}
