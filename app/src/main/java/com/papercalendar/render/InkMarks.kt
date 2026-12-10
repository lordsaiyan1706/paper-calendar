package com.papercalendar.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hand-drawn pen marks. Every mark is built from a seeded random source, so the same date
 * always gets the same imperfect stroke – like a mark someone actually made on the page.
 */
object InkMarks {

    private fun pen(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = width
        this.color = color
    }

    /** A loose, slightly spiralling circle whose ends overshoot, like a quick pen loop. */
    fun circle(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, width: Float, color: Int, rnd: Random) {
        val path = Path()
        val start = rnd.range(-2.6f, -1.9f)
        val sweep = (2 * PI).toFloat() + rnd.range(0.35f, 0.6f)
        val p1 = rnd.range(0f, 6f)
        val p2 = rnd.range(0f, 6f)
        val tilt = rnd.range(-0.12f, 0.12f)
        val steps = 64
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val a = start + sweep * t
            val wobble = 1f + 0.045f * sin(2 * a + p1) + 0.03f * sin(3 * a + p2) + 0.09f * t
            val x0 = cos(a) * rx * wobble
            val y0 = sin(a) * ry * wobble
            val x = cx + x0 * cos(tilt) - y0 * sin(tilt)
            val y = cy + x0 * sin(tilt) + y0 * cos(tilt)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        c.drawPath(path, pen(color.withAlpha(0.88f), width))
        // A thinner second pass slightly offset gives the uneven pressure of a nib.
        c.save()
        c.translate(width * 0.35f, -width * 0.2f)
        c.drawPath(path, pen(color.withAlpha(0.35f), width * 0.55f))
        c.restore()
    }

    /** A quick underline that lifts towards the end and finishes with a small flick. */
    fun underline(c: Canvas, x0: Float, x1: Float, y: Float, width: Float, color: Int, rnd: Random) {
        val len = x1 - x0
        val path = Path()
        val lift = rnd.range(0.04f, 0.09f) * len
        path.moveTo(x0, y + rnd.range(-0.5f, 0.5f) * width)
        path.cubicTo(
            x0 + len * 0.33f, y + width * rnd.range(0.4f, 1.0f),
            x0 + len * 0.66f, y - lift * 0.3f,
            x1, y - lift,
        )
        path.rQuadTo(len * 0.05f, -lift * 0.5f, len * 0.02f, -lift * 1.2f)
        c.drawPath(path, pen(color.withAlpha(0.9f), width))
        val second = Path()
        second.moveTo(x0 + len * 0.08f, y + width * 1.6f)
        second.quadTo(x0 + len * 0.5f, y + width * 2.2f, x1 - len * 0.12f, y + width * 0.9f - lift * 0.4f)
        c.drawPath(second, pen(color.withAlpha(0.55f), width * 0.7f))
    }

    /** A watercolour-like wash: soft blob, a second bloom, and the darker pigment edge. */
    fun wash(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, rnd: Random) {
        fun blob(radius: Float, ox: Float, oy: Float): Path {
            val p = Path()
            val n = Noise1D(rnd.nextLong())
            val steps = 48
            for (i in 0..steps) {
                val a = (2 * PI * i / steps).toFloat()
                val rr = radius * (1f + 0.14f * n.fbm(i * 0.35f))
                val x = cx + ox + cos(a) * rr * 1.08f
                val y = cy + oy + sin(a) * rr
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            return p
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val main = blob(r, 0f, 0f)
        fill.color = color.withAlpha(0.20f)
        c.drawPath(main, fill)
        fill.color = color.withAlpha(0.12f)
        c.drawPath(blob(r * 0.72f, r * rnd.range(-0.2f, 0.2f), r * rnd.range(-0.2f, 0.2f)), fill)
        c.drawPath(main, pen(color.withAlpha(0.30f), r * 0.045f))
    }

    fun dots(c: Canvas, cx: Float, y: Float, count: Int, r: Float, color: Int, rnd: Random) {
        val n = count.coerceIn(1, 3)
        val gap = r * 3.1f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.withAlpha(0.85f) }
        val startX = cx - gap * (n - 1) / 2f
        for (i in 0 until n) {
            val jx = rnd.range(-0.25f, 0.25f) * r
            val jy = rnd.range(-0.3f, 0.3f) * r
            c.drawOval(
                startX + i * gap + jx - r * 1.05f, y + jy - r * 0.92f,
                startX + i * gap + jx + r * 1.05f, y + jy + r * 0.92f, p,
            )
        }
    }

    fun ticks(c: Canvas, cx: Float, y: Float, count: Int, len: Float, width: Float, color: Int, rnd: Random) {
        val n = count.coerceIn(1, 3)
        val gap = len * 0.75f
        val startX = cx - gap * (n - 1) / 2f
        val paint = pen(color.withAlpha(0.85f), width)
        for (i in 0 until n) {
            val x = startX + i * gap + rnd.range(-0.1f, 0.1f) * len
            c.drawLine(x - len * 0.18f, y + len * 0.32f, x + len * 0.18f, y - len * 0.32f, paint)
        }
    }

    /** A wavy hand-ruled line. */
    fun rule(c: Canvas, x0: Float, x1: Float, y: Float, width: Float, color: Int, rnd: Random) {
        val n = Noise1D(rnd.nextLong())
        val path = Path()
        val steps = 40
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val x = x0 + (x1 - x0) * t
            val yy = y + n.fbm(t * 6f) * width * 0.9f
            if (i == 0) path.moveTo(x, yy) else path.lineTo(x, yy)
        }
        c.drawPath(path, pen(color, width))
    }

    /** A tiny hand-drawn five-stroke star: "I wrote on this day". */
    fun star(c: Canvas, cx: Float, cy: Float, r: Float, width: Float, color: Int, rnd: Random) {
        val paint = pen(color.withAlpha(0.9f), width)
        val rot = rnd.range(-0.3f, 0.3f)
        for (i in 0 until 5) {
            val a = rot + (i * 2 * PI / 5).toFloat() - (PI / 2).toFloat()
            val len = r * rnd.range(0.8f, 1.1f)
            c.drawLine(cx, cy, cx + cos(a) * len, cy + sin(a) * len, paint)
        }
    }

    /** A wax drop the size of a full stop, in the day's mood colour. */
    fun waxDot(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.RadialGradient(
            cx - r * 0.35f, cy - r * 0.4f, r * 1.5f,
            intArrayOf(color.shade(0.35f), color, color.shade(-0.35f)), floatArrayOf(0f, 0.45f, 1f),
            android.graphics.Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r, p)
    }

    fun chevron(c: Canvas, cx: Float, cy: Float, size: Float, left: Boolean, width: Float, color: Int) {
        val d = if (left) 1f else -1f
        val path = Path().apply {
            moveTo(cx + d * size * 0.35f, cy - size * 0.62f)
            quadTo(cx - d * size * 0.05f, cy - size * 0.2f, cx - d * size * 0.32f, cy + size * 0.02f)
            quadTo(cx - d * size * 0.02f, cy + size * 0.28f, cx + d * size * 0.38f, cy + size * 0.6f)
        }
        c.drawPath(path, pen(color, width))
    }
}
