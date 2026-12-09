package com.papercalendar.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/**
 * The sheet of paper itself: outline (subtly uneven sides, torn bottom), the exposed lighter
 * fibre along the tear, drop shadow, pulp mottling, grain and aging. Everything is generated
 * procedurally – no photographic assets – so it stays crisp at any widget size and costs
 * nothing in APK size.
 */
class PaperSurface(
    private val bounds: RectF,
    /** Size of one dp in canvas pixels. */
    private val dp: Float,
    private val tornDepth: Float,
    seed: Long,
) {
    private val rnd = Random(seed)
    private val edgeNoise = Noise1D(rnd.nextLong())
    private val tearNoise = Noise1D(rnd.nextLong())
    private val coreNoise = Noise1D(rnd.nextLong())

    /** Torn-edge sample points shared by the paper and the fibrous core underneath. */
    private val tearXs: FloatArray
    private val tearYs: FloatArray
    private val coreYs: FloatArray

    val paperPath: Path
    val corePath: Path

    init {
        val xs = ArrayList<Float>()
        var x = bounds.right + dp
        while (x > bounds.left - dp) {
            xs += x
            x -= rnd.range(1.2f, 4.2f) * dp
        }
        xs += bounds.left - dp
        tearXs = xs.toFloatArray()
        val base = bounds.bottom - tornDepth
        tearYs = FloatArray(tearXs.size) { i ->
            val tx = tearXs[i]
            val big = tearNoise.fbm(tx / (55f * dp))
            val mid = tearNoise.at(tx / (14f * dp) + 200f)
            val small = tearNoise.at(tx / (4f * dp) + 400f)
            base + tornDepth * (0.55f * big + 0.16f * mid + 0.05f * small) + rnd.range(-0.3f, 0.3f) * dp
        }
        coreYs = FloatArray(tearXs.size) { i ->
            val extra = (1.6f + 2.6f * (coreNoise.fbm(tearXs[i] / (30f * dp)) + 1f)) * dp
            tearYs[i] + extra + rnd.range(-0.6f, 0.9f) * dp
        }
        paperPath = outline(tearYs)
        corePath = outline(coreYs)
    }

    private fun outline(bottom: FloatArray): Path {
        val p = Path()
        val l = bounds.left; val r = bounds.right; val t = bounds.top
        val wob = 0.55f * dp
        p.moveTo(l + edgeNoise.at(0f) * wob, t)
        // Top edge – nearly straight with a whisper of unevenness.
        var x = l
        while (x < r) {
            p.lineTo(x, t + edgeNoise.at(x / (40f * dp) + 10f) * wob)
            x += 6f * dp
        }
        // Right edge down to the tear.
        var y = t
        while (y < bottom[0]) {
            p.lineTo(r + edgeNoise.at(y / (30f * dp) + 60f) * wob, y)
            y += 6f * dp
        }
        for (i in bottom.indices) p.lineTo(tearXs[i], bottom[i])
        // Left edge back up.
        y = bottom.last()
        while (y > t) {
            p.lineTo(l + edgeNoise.at(y / (30f * dp) + 120f) * wob, y)
            y -= 6f * dp
        }
        p.close()
        return p
    }

    fun drawShadow(c: Canvas) {
        val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 30, 22, 14)
            maskFilter = BlurMaskFilter(7f * dp, BlurMaskFilter.Blur.NORMAL)
        }
        c.save(); c.translate(0f, 3f * dp); c.drawPath(corePath, soft); c.restore()
        val contact = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, 30, 22, 14)
            maskFilter = BlurMaskFilter(1.4f * dp, BlurMaskFilter.Blur.NORMAL)
        }
        c.save(); c.translate(0f, 0.8f * dp); c.drawPath(corePath, contact); c.restore()
    }

    /** The paler, fluffier layer revealed where the sheet was torn. */
    fun drawTornCore(c: Canvas, palette: PaperPalette) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.core }
        c.drawPath(corePath, fill)
        // Loose fibres sticking out of the tear.
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 0.35f * dp; strokeCap = Paint.Cap.ROUND
            color = palette.core.withAlpha(0.9f)
        }
        val shade = Paint(hair).apply { color = palette.fiber.withAlpha(0.18f) }
        for (i in tearXs.indices) {
            if (rnd.nextFloat() > 0.3f) continue
            val x = tearXs[i]; val y = coreYs[i]
            val len = rnd.range(0.4f, 2.2f) * dp
            val dx = rnd.range(-1.4f, 1.4f) * len
            hair.strokeWidth = rnd.range(0.2f, 0.45f) * dp
            c.drawLine(x, y - 0.4f * dp, x + dx, y + len * rnd.range(0.3f, 1f), hair)
            if (rnd.nextFloat() < 0.2f) c.drawLine(x, y, x + dx * 0.6f, y + len * 0.7f, shade)
        }
        // Soft shadow the upper (surface) layer casts on the exposed core.
        c.save()
        c.clipPath(corePath)
        val lip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.mottle.withAlpha(0.55f)
            maskFilter = BlurMaskFilter(1.1f * dp, BlurMaskFilter.Blur.NORMAL)
        }
        c.translate(0f, 0.9f * dp)
        c.drawPath(paperPath, lip)
        c.restore()
    }

    /** Base colour, pulp mottling and a soft overhead light. Call inside a clip to [paperPath]. */
    fun drawBase(c: Canvas, palette: PaperPalette, intensity: Float) {
        c.drawColor(palette.base)
        val area = Rect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt() + 1, bounds.bottom.toInt() + 1)
        val filter = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // Two octaves of blurry low-resolution noise read as uneven pulp density.
        filter.alpha = (255 * (0.20f + 0.45f * intensity)).toInt()
        c.drawBitmap(cloudBitmap(9, 12, palette.mottle, 0.55f), null, area, filter)
        filter.alpha = (255 * (0.15f + 0.4f * intensity)).toInt()
        c.drawBitmap(cloudBitmap(26, 34, palette.mottle, 0.35f), null, area, filter)
        // Overhead light: brighter towards the upper left, as in the photograph.
        val light = Paint().apply {
            shader = LinearGradient(
                bounds.left, bounds.top, bounds.right, bounds.bottom,
                intArrayOf(Color.argb(46, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(26, 60, 40, 20)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(bounds, light)
    }

    /** Grain, fibres, specks and aged edges; drawn over the printing so the ink sits *in* the paper. */
    fun drawFinish(c: Canvas, palette: PaperPalette, intensity: Float) {
        val grain = Paint().apply {
            shader = BitmapShader(grainTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = (255 * (0.35f + 0.65f * intensity)).toInt()
        }
        c.save()
        // Scale the tile so a grain particle is about 0.6dp regardless of density.
        val s = max(1f, dp * 0.6f)
        c.scale(s, s)
        c.drawRect(bounds.left / s, bounds.top / s, bounds.right / s, bounds.bottom / s, grain)
        c.restore()

        // Embedded fibres: short gentle curves, slightly darker or lighter than the pulp.
        val fiber = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val area = bounds.width() * bounds.height() / (dp * dp)
        val fibres = (area / 900f * (0.4f + intensity)).toInt().coerceAtMost(500)
        val path = Path()
        repeat(fibres) {
            val x = rnd.range(bounds.left, bounds.right)
            val y = rnd.range(bounds.top, bounds.bottom)
            val len = rnd.range(2f, 9f) * dp
            val a = rnd.range(0f, 6.283f)
            val bend = rnd.range(-0.5f, 0.5f) * len
            path.reset()
            path.moveTo(x, y)
            path.quadTo(
                x + kotlin.math.cos(a) * len * 0.5f - kotlin.math.sin(a) * bend,
                y + kotlin.math.sin(a) * len * 0.5f + kotlin.math.cos(a) * bend,
                x + kotlin.math.cos(a) * len, y + kotlin.math.sin(a) * len,
            )
            fiber.strokeWidth = rnd.range(0.25f, 0.6f) * dp
            fiber.color = if (rnd.nextFloat() < 0.7f) palette.fiber.withAlpha(rnd.range(0.05f, 0.14f) * (0.5f + intensity))
            else Color.WHITE.withAlpha(rnd.range(0.15f, 0.35f))
            c.drawPath(path, fiber)
        }

        // A few inclusions / specks typical of handmade stock.
        val speck = Paint(Paint.ANTI_ALIAS_FLAG)
        val specks = (area / 2500f * intensity).toInt().coerceAtMost(120)
        repeat(specks) {
            speck.color = palette.fiber.withAlpha(rnd.range(0.12f, 0.38f))
            val r = rnd.range(0.2f, 0.65f) * dp
            c.drawOval(
                RectF(rnd.range(bounds.left, bounds.right), rnd.range(bounds.top, bounds.bottom), 0f, 0f).apply {
                    right = left + r * rnd.range(1f, 2.2f); bottom = top + r
                }, speck,
            )
        }

        // Aging: darker towards the edges, strongest at the corners.
        val cx = bounds.centerX(); val cy = bounds.centerY()
        val radius = max(bounds.width(), bounds.height()) * 0.78f
        val strength = palette.agingStrength * (0.55f + 0.6f * intensity)
        val vignette = Paint().apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(0, 0, palette.aging.withAlpha(0.20f * strength), palette.aging.withAlpha(0.42f * strength)),
                floatArrayOf(0f, 0.55f, 0.85f, 1f), Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(bounds, vignette)
        val burn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f * dp
            color = palette.aging.withAlpha(0.22f * strength)
            maskFilter = BlurMaskFilter(4f * dp, BlurMaskFilter.Blur.NORMAL)
        }
        c.drawPath(paperPath, burn)
    }

    private fun cloudBitmap(w: Int, h: Int, color: Int, maxAlpha: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h) {
            val v = rnd.nextFloat()
            color.withAlpha(v * v * maxAlpha)
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return bmp
    }

    companion object {
        private var tile: Bitmap? = null

        /** 128² tile of signed luminance noise: dark and light particles with low alpha. */
        @Synchronized
        fun grainTile(): Bitmap = tile ?: run {
            val size = 128
            val r = Random(7)
            val px = IntArray(size * size) {
                val g = (r.nextGaussian() * 0.5).toFloat().coerceIn(-1f, 1f)
                val a = (kotlin.math.abs(g) * 30).toInt()
                if (g < 0) Color.argb(a, 70, 50, 30) else Color.argb((a * 0.8f).toInt(), 255, 255, 250)
            }
            Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888).also { tile = it }
        }
    }

}
