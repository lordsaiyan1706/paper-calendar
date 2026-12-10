package com.papercalendar.render

import android.graphics.Bitmap
import android.graphics.Canvas
import com.papercalendar.model.Mood

/** Mood stamps: small wax seals with an engraved face, cached per size. */
object MoodSeals {
    private val cache = HashMap<Pair<Mood, Int>, Bitmap>()

    @Synchronized
    fun bitmap(mood: Mood, sizePx: Int): Bitmap = cache.getOrPut(mood to sizePx) {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = sizePx * 0.36f
        WaxSeal.draw(c, sizePx / 2f, sizePx / 2f - r * 0.05f, r, mood.color, seed = 40L + mood.ordinal, emblem = WaxSeal.Emblem.Face(mood.curve))
        bmp
    }
}
