package com.papercalendar.render

import java.util.Random
import kotlin.math.floor

/** Deterministic 1D value noise; seeded per month so the paper never "flickers" between updates. */
class Noise1D(seed: Long, private val size: Int = 512) {
    private val values = Random(seed).let { r -> FloatArray(size) { r.nextFloat() * 2f - 1f } }

    fun at(x: Float): Float {
        val fl = floor(x)
        val i = fl.toInt()
        val t = x - fl
        val a = values[Math.floorMod(i, size)]
        val b = values[Math.floorMod(i + 1, size)]
        val s = t * t * (3f - 2f * t)
        return a + (b - a) * s
    }

    /** Two octaves – large gentle undulation plus smaller wobble. */
    fun fbm(x: Float): Float = at(x) * 0.7f + at(x * 2.7f + 31.7f) * 0.3f
}

fun Random.range(min: Float, max: Float): Float = min + nextFloat() * (max - min)
