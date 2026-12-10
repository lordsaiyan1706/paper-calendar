package com.papercalendar.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * A pressed wax seal drawn entirely with vector paths: irregular poured rim, a recessed
 * stamped disc, a beaded border and a botanical sprig engraving. Light falls from the top
 * left so raised wax is highlighted there and the impression is shadowed there.
 */
object WaxSeal {

    /** What is pressed into the seal. */
    sealed interface Emblem {
        data object Sprig : Emblem
        /** A simple face; [curve] +1 = broad smile … -1 = frown (mood stamps). */
        data class Face(val curve: Float) : Emblem
    }

    fun draw(c: Canvas, cx: Float, cy: Float, r: Float, base: Int, seed: Long, emblem: Emblem = Emblem.Sprig) {
        val rnd = Random(seed)
        val outline = blobPath(cx, cy, r, rnd)

        // Cast shadow on the paper.
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 40, 26, 14)
            maskFilter = BlurMaskFilter(max(1f, r * 0.12f), BlurMaskFilter.Blur.NORMAL)
        }
        c.save(); c.translate(r * 0.05f, r * 0.11f); c.drawPath(outline, shadow); c.restore()
        val contact = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 30, 18, 10)
            maskFilter = BlurMaskFilter(max(0.5f, r * 0.03f), BlurMaskFilter.Blur.NORMAL)
        }
        c.save(); c.translate(0f, r * 0.03f); c.drawPath(outline, contact); c.restore()

        // Raised poured wax.
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx - r * 0.35f, cy - r * 0.4f, r * 1.55f,
                intArrayOf(base.shade(0.32f), base.shade(0.06f), base.shade(-0.22f), base.shade(-0.42f)),
                floatArrayOf(0f, 0.35f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
        }
        c.drawPath(outline, body)

        // Thin glossy rim highlight on the upper left.
        val gloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
            strokeWidth = r * 0.06f; color = Color.argb(95, 255, 240, 220)
            maskFilter = BlurMaskFilter(max(0.5f, r * 0.03f), BlurMaskFilter.Blur.NORMAL)
        }
        c.drawArc(RectF(cx - r * 0.86f, cy - r * 0.86f, cx + r * 0.86f, cy + r * 0.86f), 195f, 70f, false, gloss)

        // The stamped (recessed) disc.
        val ir = r * 0.70f
        val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx + ir * 0.25f, cy + ir * 0.3f, ir * 1.4f,
                intArrayOf(base.shade(0.12f), base.shade(-0.05f), base.shade(-0.28f)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
        }
        c.drawCircle(cx, cy, ir, disc)
        val oval = RectF(cx - ir, cy - ir, cx + ir, cy + ir)
        val wallShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = r * 0.07f
            color = base.shade(-0.55f).withAlpha(0.75f)
            maskFilter = BlurMaskFilter(max(0.5f, r * 0.025f), BlurMaskFilter.Blur.NORMAL)
        }
        c.drawArc(oval, 150f, 170f, false, wallShadow)
        val wallLight = Paint(wallShadow).apply { color = base.shade(0.45f).withAlpha(0.7f); strokeWidth = r * 0.05f }
        c.drawArc(oval, -20f, 150f, false, wallLight)

        // Beaded border.
        val beads = 26
        for (i in 0 until beads) {
            val a = (2 * PI * i / beads).toFloat()
            val bx = cx + cos(a) * ir * 0.84f
            val by = cy + sin(a) * ir * 0.84f
            emboss(c, r * 0.022f, base) { p -> c.drawCircle(bx, by, r * 0.035f, p) }
        }

        // The engraving.
        val engraving = when (emblem) {
            Emblem.Sprig -> sprigPath(cx, cy + ir * 0.04f, ir * 0.62f)
            is Emblem.Face -> facePath(cx, cy, ir * 0.62f, emblem.curve)
        }
        emboss(c, max(0.4f, r * 0.022f), base) { p -> c.drawPath(engraving, p) }

        // Subtle surface sheen and tiny wax imperfections.
        val speck = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(14) {
            val a = rnd.range(0f, (2 * PI).toFloat())
            val d = rnd.range(0.2f, 0.95f) * r
            speck.color = if (rnd.nextBoolean()) Color.argb(40, 255, 235, 210) else Color.argb(35, 20, 10, 5)
            c.drawCircle(cx + cos(a) * d, cy + sin(a) * d, r * rnd.range(0.008f, 0.02f), speck)
        }
    }

    /** Draws [shape] three times: shadow up-left, highlight down-right, then the engraved floor. */
    private inline fun emboss(c: Canvas, offset: Float, base: Int, shape: (Paint) -> Unit) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.save(); c.translate(-offset, -offset); p.color = base.shade(-0.55f).withAlpha(0.75f); shape(p); c.restore()
        c.save(); c.translate(offset, offset); p.color = base.shade(0.42f).withAlpha(0.65f); shape(p); c.restore()
        p.color = base.shade(-0.12f); shape(p)
    }

    private fun blobPath(cx: Float, cy: Float, r: Float, rnd: Random): Path {
        val noise = Noise1D(rnd.nextLong())
        val drips = List(3) { rnd.range(0f, (2 * PI).toFloat()) to rnd.range(0.05f, 0.11f) }
        val n = 90
        val pts = Array(n) { i ->
            val a = (2 * PI * i / n).toFloat()
            var rr = 1f + 0.045f * noise.fbm(i * 0.18f) + 0.015f * noise.at(i * 1.3f + 40f)
            for ((da, amp) in drips) {
                val d = angleDiff(a, da)
                rr += amp * kotlin.math.exp(-(d * d) / 0.05f)
            }
            floatArrayOf(cx + cos(a) * r * rr, cy + sin(a) * r * rr)
        }
        val path = Path()
        // Smooth closed curve through the points (midpoint quadratic smoothing).
        val mid = { i: Int ->
            val a = pts[i % n]; val b = pts[(i + 1) % n]
            floatArrayOf((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        }
        val m0 = mid(0)
        path.moveTo(m0[0], m0[1])
        for (i in 1..n) {
            val p = pts[i % n]; val m = mid(i)
            path.quadTo(p[0], p[1], m[0], m[1])
        }
        path.close()
        return path
    }

    private fun angleDiff(a: Float, b: Float): Float {
        var d = (a - b) % (2 * PI).toFloat()
        if (d > PI) d -= (2 * PI).toFloat()
        if (d < -PI) d += (2 * PI).toFloat()
        return d
    }

    private fun facePath(cx: Float, cy: Float, s: Float, curve: Float): Path {
        val p = Path()
        val eyeR = s * 0.12f
        p.addCircle(cx - s * 0.38f, cy - s * 0.22f, eyeR, Path.Direction.CW)
        p.addCircle(cx + s * 0.38f, cy - s * 0.22f, eyeR, Path.Direction.CW)
        // Mouth: a filled crescent whose bend follows the mood.
        val y = cy + s * 0.38f - curve * s * 0.12f
        val bend = curve * s * 0.42f
        val half = s * 0.5f
        val t = s * 0.11f
        p.moveTo(cx - half, y)
        p.quadTo(cx, y + bend * 2f, cx + half, y)
        p.quadTo(cx, y + bend * 2f + t * 2f, cx - half, y)
        p.close()
        // Mouth corners so a flat mouth still has thickness.
        if (kotlin.math.abs(curve) < 0.2f) p.addRect(cx - half, y - t * 0.5f, cx + half, y + t * 0.5f, Path.Direction.CW)
        return p
    }

    /** A gently curved stem with alternating leaves. Filled outlines; s = half height. */
    private fun sprigPath(cx: Float, cy: Float, s: Float): Path {
        val path = Path()
        // Stem drawn as a thin filled sliver.
        val sw = s * 0.045f
        path.moveTo(cx - sw, cy + s * 0.95f)
        path.quadTo(cx + s * 0.16f - sw, cy + s * 0.05f, cx - s * 0.02f, cy - s * 0.92f)
        path.quadTo(cx + s * 0.16f + sw, cy + s * 0.05f, cx + sw, cy + s * 0.95f)
        path.close()

        fun stemPoint(t: Float): Pair<Float, Float> {
            // Quadratic from (0, .95) via (.16, .05) to (-.02, -.92).
            val u = 1 - t
            val x = u * u * 0f + 2 * u * t * 0.16f + t * t * -0.02f
            val y = u * u * 0.95f + 2 * u * t * 0.05f + t * t * -0.92f
            return (cx + x * s) to (cy + y * s)
        }

        fun leaf(t: Float, angleDeg: Float, len: Float, wid: Float) {
            val (bx, by) = stemPoint(t)
            val a = Math.toRadians(angleDeg.toDouble())
            val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
            val nx = -dy; val ny = dx
            val tx = bx + dx * len * s; val ty = by + dy * len * s
            path.moveTo(bx, by)
            path.cubicTo(
                bx + dx * len * s * 0.25f + nx * wid * s, by + dy * len * s * 0.25f + ny * wid * s,
                bx + dx * len * s * 0.75f + nx * wid * s * 0.8f, by + dy * len * s * 0.75f + ny * wid * s * 0.8f,
                tx, ty,
            )
            path.cubicTo(
                bx + dx * len * s * 0.75f - nx * wid * s * 0.7f, by + dy * len * s * 0.75f - ny * wid * s * 0.7f,
                bx + dx * len * s * 0.25f - nx * wid * s * 0.9f, by + dy * len * s * 0.25f - ny * wid * s * 0.9f,
                bx, by,
            )
            path.close()
        }
        leaf(0.22f, -160f, 0.52f, 0.17f)
        leaf(0.30f, -25f, 0.55f, 0.17f)
        leaf(0.48f, -150f, 0.46f, 0.15f)
        leaf(0.56f, -35f, 0.46f, 0.15f)
        leaf(0.72f, -140f, 0.36f, 0.12f)
        leaf(0.78f, -45f, 0.34f, 0.12f)
        leaf(0.98f, -95f, 0.26f, 0.10f)
        return path
    }
}
