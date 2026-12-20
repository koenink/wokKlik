package dev.freedive

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.roundToInt

internal class PipDrop(resources: Resources) {
    private val dp = resources.displayMetrics.density
    private val up = BitmapFactory.decodeResource(resources, R.drawable.pip_cursor)
    private val down = BitmapFactory.decodeResource(resources, R.drawable.pip_cursor_down)
    private val bounds = RectF(0f, 0f, 32f, 32f)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(16f, 18f, 16f, 0x5934245A, 0x0034245A, Shader.TileMode.CLAMP)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun draw(
        canvas: Canvas, x: Float, y: Float, scale: Float = 1f, tilt: Float = 0f, pulse: Float = 0f,
        preferAbove: Boolean = false
    ) {
        val saved = canvas.save()
        canvas.translate(x, y)
        canvas.scale(dp, dp)
        if (pulse > 0f && pulse < 1f) {
            val opacity = minOf(pulse * 7f, 1f - pulse)
            ring.strokeWidth = 2.2f - pulse
            ring.color = 0xFF7152DB.toInt()
            ring.alpha = (opacity * 235).roundToInt()
            canvas.drawCircle(0f, 0f, 4f + 22f * pulse, ring)
            ring.color = 0xFFFFF3F8.toInt()
            ring.alpha = (opacity * 200).roundToInt()
            ring.strokeWidth = 1.3f
            canvas.drawCircle(0f, 0f, 3f + 17f * pulse, ring)
        }

        // Keep the face upright and the tip on the target at the edges.
        val span = 32f * dp * scale
        val left = x + span > canvas.width && x > canvas.width / 2f
        val above = preferAbove && y >= span || y + span > canvas.height && y > canvas.height / 2f
        canvas.rotate(tilt)
        canvas.scale(if (left) -scale else scale, scale)
        // The rim starts 8% into both axes of the Blender render.
        canvas.translate(-2.56f, if (above) -29.44f else -2.56f)
        canvas.drawCircle(16f, 18f, 16f, shadow)
        canvas.drawBitmap(if (above) down else up, null, bounds, brush)
        canvas.restoreToCount(saved)
    }
}
