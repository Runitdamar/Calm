package com.runit.calm

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

private fun Context.px(value: Float) = value * resources.displayMetrics.density

// Layered waves along the bottom of the welcome screen
class WaveView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()

        paint.color = 0x33708AAE
        canvas.drawCircle(0f, 0f, w * 0.47f, paint)

        wave(canvas, 0x55708AAE, h * 0.70f, h * 0.60f, h * 0.76f, h * 0.55f)
        wave(canvas, 0x66708AAE, h * 0.68f, h * 0.62f, h * 0.74f, h * 0.75f)
        wave(canvas, 0xFF14243A.toInt(), h * 0.79f, h * 0.77f, h * 0.66f, h * 0.64f)
    }

    private fun wave(canvas: Canvas, color: Int, left: Float, a: Float, b: Float, right: Float) {
        val w = width.toFloat()
        val path = Path()
        path.moveTo(0f, left)
        path.cubicTo(w * 0.33f, a, w * 0.66f, b, w, right)
        path.lineTo(w, height.toFloat())
        path.lineTo(0f, height.toFloat())
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }
}

// Four-pointed star used as Calm's accent
fun drawSparkle(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
    val path = Path()
    path.moveTo(x, y - r)
    path.quadTo(x, y, x + r, y)
    path.quadTo(x, y, x, y + r)
    path.quadTo(x, y, x - r, y)
    path.quadTo(x, y, x, y - r)
    canvas.drawPath(path, paint)
}

class SparkleView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E4766.toInt() }

    override fun onDraw(canvas: Canvas) {
        drawSparkle(canvas, width / 2f, height / 2f, minOf(width, height) / 2f, paint)
    }
}

// Progress ring with the time used in the middle
class RingView(context: Context) : View(context) {
    var progress = 0f
    var title = ""
    var subtitle = ""
    var change = ""
    var changeColor = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val stroke = context.px(12f)
        val r = size / 2f - stroke
        val box = RectF(cx - r, cy - r, cx + r, cy + r)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFFDDE2EC.toInt()
        canvas.drawArc(box, 0f, 360f, false, paint)
        paint.color = 0xFF0B1A30.toInt()
        if (progress > 0f) canvas.drawArc(box, -90f, 360f * progress.coerceAtMost(1f), false, paint)

        paint.style = Paint.Style.FILL
        paint.color = 0xFFA9B8CF.toInt()
        drawSparkle(canvas, cx, cy - r, context.px(14f), paint)
        drawSparkle(canvas, cx, cy - r * 0.55f, context.px(13f), paint)

        paint.textAlign = Paint.Align.CENTER
        label(canvas, title, cx, cy + r * 0.02f, 36f, 0xFF0B1A30.toInt(), Typeface.SERIF)
        label(canvas, subtitle, cx, cy + r * 0.28f, 14f, 0xFF48566F.toInt(), Typeface.DEFAULT)
        label(canvas, change, cx, cy + r * 0.56f, 16f, changeColor, Typeface.DEFAULT)
    }

    private fun label(c: Canvas, value: String, x: Float, y: Float, sp: Float, color: Int, face: Typeface) {
        paint.textSize = context.px(sp)
        paint.color = color
        paint.typeface = face
        c.drawText(value, x, y, paint)
    }
}

// Seven days of screen time as bars
class BarsView(context: Context, private val values: List<Long>, private val labels: List<String>) :
    View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val slot = width.toFloat() / values.size
        val top = context.px(20f)
        val bottom = height - context.px(24f)
        val max = maxOf(values.maxOrNull() ?: 0L, 60_000L)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = context.px(11f)
        for (i in values.indices) {
            val x = slot * i + slot / 2
            val barTop = bottom - (bottom - top) * values[i] / max
            paint.color = if (i == values.lastIndex) 0xFF0B1A30.toInt() else 0xFFA9B8CF.toInt()
            canvas.drawRoundRect(
                x - slot * 0.25f, barTop, x + slot * 0.25f, bottom,
                context.px(5f), context.px(5f), paint
            )
            paint.color = 0xFF48566F.toInt()
            canvas.drawText(labels[i], x, height - context.px(6f), paint)
            if (values[i] >= 60_000L) {
                canvas.drawText("${values[i] / 60_000}m", x, barTop - context.px(5f), paint)
            }
        }
    }
}
