package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import android.os.SystemClock
import android.view.Display
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.RejectedExecutionException
import kotlin.math.roundToInt

internal class PipInkOverlay(
    private val service: ControlService,
    private val onLost: () -> Unit = {}
) : AutoCloseable {
    private val manager = service.getSystemService(WindowManager::class.java)
    private val dp = service.resources.displayMetrics.density
    @Volatile private var layer: PipInkView? = null
    var touching = false
        private set

    fun append(stroke: InkStroke, stopBounds: Rect): Boolean {
        val view = layer ?: run {
            val paper = prepare(drawing = null, canvas = null, stop = stopBounds) ?: return false
            if (!attach(paper)) return false
            paper
        }
        return view.append(stroke)
    }

    fun show(drawing: InkDrawing, stopBounds: Rect, onFinished: () -> Unit): Boolean {
        val preview = layer
        if (preview != null) {
            val accepted = preview.complete(drawing) { if (layer === preview) onFinished() }
            if (!accepted) clear()
            return accepted
        }
        val view = prepare(drawing, null, stopBounds) ?: return false
        if (!attach(view)) return false
        view.play { if (layer === view) onFinished() }
        return true
    }

    fun onBoundsChange(stop: Rect) {
        val view = layer ?: return
        if (stop.isEmpty) return
        view.avoid(controls(stop)) { placement(null, stop) }
    }

    // Verify the approved canvas on the read executor before each stroke.
    fun write(
        drawing: InkDrawing,
        canvas: Rect,
        stopBounds: Rect,
        verify: () -> Boolean,
        finished: (Boolean) -> Unit
    ): Boolean {
        clear()
        val view = prepare(drawing, canvas, stopBounds) ?: return false
        val slop = ViewConfiguration.get(service).scaledTouchSlop * 1.5f
        if (view.lines.any { !it.movesPast(slop) }) return false
        val windowId = service.tree.activeWindowId() ?: return false
        val session = PenSession(view, Rect(service.area), windowId, verify, finished)
        if (!session.clearWindow() || !attach(view)) return false
        view.touch(0, 0f)
        view.postOnAnimation { session.stroke(0) }
        return true
    }

    private inner class PenSession(
        val view: PipInkView,
        val area: Rect,
        val windowId: Int,
        val verify: () -> Boolean,
        val finished: (Boolean) -> Unit
    ) {
        private val page = view.gestureBounds(area)

        fun clearWindow() = try {
            val magnifier = service.magnificationController
            @Suppress("DEPRECATION")
            val normal = when {
                Build.VERSION.SDK_INT >= 34 -> magnifier.magnificationConfig?.isActivated == false
                Build.VERSION.SDK_INT >= 33 -> magnifier.magnificationConfig?.scale == 1f
                else -> magnifier.scale == 1f
            }
            // Only the worker may fetch a root from a potentially stalled app.
            normal && area == service.area && !view.covered && !service.keyboardVisible() &&
                service.tree.activeWindowId() == windowId && service.withWindows { windows ->
                    val app = windows.singleOrNull { it.id == windowId } ?: return@withWindows false
                    if (!app.isActive || !app.isFocused || app.displayId != Display.DEFAULT_DISPLAY ||
                        app.type != AccessibilityWindowInfo.TYPE_APPLICATION || app.isInPictureInPictureMode) {
                        return@withWindows false
                    }
                    val higher = windows.filter {
                        it.id != app.id && it.displayId == app.displayId && it.layer >= app.layer
                    }
                    clearInkPage(page, Region().also(app::getRegionInScreen),
                        higher.map { Region().also(it::getRegionInScreen) })
                }
        } catch (_: RuntimeException) {
            false
        }

        private fun checked(ready: () -> Unit) {
            if (layer !== view) return
            try {
                service.reads.execute {
                    if (layer !== view) return@execute
                    val verified = try {
                        verify()
                    } catch (_: RuntimeException) {
                        false
                    }
                    service.mainExecutor.execute deliver@{
                        if (layer !== view) return@deliver
                        if (!verified || !view.isAttachedToWindow || !clearWindow()) complete(false)
                        else ready()
                    }
                }
            } catch (_: RejectedExecutionException) {
                complete(false)
            }
        }

        fun stroke(i: Int) = checked { dispatch(i) }

        private fun dispatch(i: Int) {
            val line = view.lines[i]
            val path = Path(line.path).apply { offset(area.left.toFloat(), area.top.toFloat()) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, line.gestureDuration))
                .build()
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCancelled(gestureDescription: GestureDescription) = complete(false)

                override fun onCompleted(gestureDescription: GestureDescription) {
                    if (layer !== view) return
                    touching = false
                    view.touch(i, 1f)
                    if (i == view.lines.lastIndex) return checked { complete(true) }
                    val next = i + 1
                    animate(false, view.travelTime(next)) { t ->
                        view.approach(next, t)
                        if (t == 1f) stroke(next)
                    }
                }
            }
            touching = true
            val accepted = try {
                service.dispatchGesture(gesture, callback, null)
            } catch (_: RuntimeException) {
                false
            }
            if (!accepted) return complete(false)
            animate(true, line.gestureDuration) { view.touch(i, it) }
        }

        // Actual gestures use wall time even when the system animation scale changes.
        private fun animate(down: Boolean, duration: Long, frame: (Float) -> Unit) {
            val start = SystemClock.uptimeMillis()
            val tick = object : Runnable {
                override fun run() {
                    if (layer !== view || touching != down) return
                    val t = ((SystemClock.uptimeMillis() - start).toFloat() / duration).coerceIn(0f, 1f)
                    frame(t)
                    if (t < 1f) view.postOnAnimation(this)
                }
            }
            tick.run()
        }

        private fun complete(ok: Boolean) {
            if (layer !== view) return
            clear()
            finished(ok)
        }
    }

    private fun prepare(drawing: InkDrawing?, canvas: Rect?, stop: Rect): PipInkView? {
        val frame = placement(canvas, stop) ?: return null
        if (frame.width() < 96 * dp) return null
        val sheet = if (canvas == null) frame else null
        val page = sheet?.inkPage() ?: frame
        return PipInkView(service, drawing, page, sheet, controls(stop))
    }

    private fun controls(stop: Rect) = RectF(stop).apply {
        offset(-service.area.left.toFloat(), -service.area.top.toFloat())
    }

    private fun placement(canvas: Rect?, stop: Rect): RectF? {
        val area = service.area
        val safe = Rect(area)
        if (!Rect.intersects(safe, stop) || stop.isEmpty) return null
        if (canvas != null && !safe.intersect(canvas)) return null
        val inset = (12 * dp).roundToInt()
        safe.inset(inset, inset)
        val free = maxOf(stop.left - safe.left, safe.right - stop.right,
            stop.top - safe.top, safe.bottom - stop.bottom) - inset
        val side = minOf(free, safe.width(), safe.height(), if (canvas == null) (460 * dp).roundToInt() else Int.MAX_VALUE)
        if (side <= 0) return null
        fun Rect.box() = InkBox(left, top, right, bottom)
        val fit = inkPlacement(safe.box(), side, side, null, listOf(stop.box()), inset) ?: return null
        return RectF((fit.left - area.left).toFloat(), (fit.top - area.top).toFloat(),
            (fit.right - area.left).toFloat(), (fit.bottom - area.top).toFloat())
    }

    private fun attach(view: PipInkView): Boolean {
        val params = service.layout(service.area.width()).apply {
            height = service.area.height()
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return try {
            view.detached = {
                if (layer === view) {
                    layer = null
                    touching = false
                    onLost()
                }
            }
            manager.addView(view, params)
            layer = view
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    fun clear() {
        val view = layer
        layer = null
        touching = false
        view?.cancel()
        if (view?.parent != null) manager.removeViewImmediate(view)
    }

    override fun close() = clear()
}

// Android injects gestures into the topmost touchable window at each coordinate.
internal fun clearInkPage(page: Rect, owner: Region, higher: List<Region>): Boolean {
    val pixels = Region(page)
    val overlap = Region()
    return !pixels.isEmpty && !overlap.op(pixels, owner, Region.Op.DIFFERENCE) &&
        higher.none { overlap.op(pixels, it, Region.Op.INTERSECT) }
}
