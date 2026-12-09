package com.papercalendar.render

import android.graphics.Color
import com.papercalendar.model.PaperStyle
import com.papercalendar.model.SealColor

/** Colour recipes sampled from the reference photograph and its variants. */
data class PaperPalette(
    val base: Int,
    /** Colour of the darker cloudy mottling in the pulp. */
    val mottle: Int,
    /** Exposed paper fibre along the torn edge – always lighter than the surface. */
    val core: Int,
    /** Edge burn / aging. */
    val aging: Int,
    val agingStrength: Float,
    val ink: Int,
    val accent: Int,
    val fiber: Int,
) {
    companion object {
        private val INK = Color.rgb(0x2B, 0x27, 0x24)
        private val ACCENT = Color.rgb(0x8E, 0x6C, 0x55)

        fun of(style: PaperStyle): PaperPalette = when (style) {
            PaperStyle.VINTAGE_IVORY -> PaperPalette(
                base = Color.rgb(0xF0, 0xE8, 0xDB), mottle = Color.rgb(0xCF, 0xBA, 0x9C),
                core = Color.rgb(0xFB, 0xF8, 0xF2), aging = Color.rgb(0xB8, 0xA2, 0x84), agingStrength = 0.55f,
                ink = INK, accent = ACCENT, fiber = Color.rgb(0x9C, 0x8A, 0x74),
            )
            PaperStyle.AGED_PARCHMENT -> PaperPalette(
                base = Color.rgb(0xE6, 0xD4, 0xB4), mottle = Color.rgb(0xB8, 0x98, 0x6C),
                core = Color.rgb(0xF5, 0xEB, 0xD6), aging = Color.rgb(0x9A, 0x74, 0x48), agingStrength = 1f,
                ink = Color.rgb(0x33, 0x29, 0x20), accent = Color.rgb(0x84, 0x5E, 0x40), fiber = Color.rgb(0x8E, 0x70, 0x4E),
            )
            PaperStyle.WARM_CREAM -> PaperPalette(
                base = Color.rgb(0xF3, 0xEA, 0xD3), mottle = Color.rgb(0xD5, 0xC2, 0x9C),
                core = Color.rgb(0xFE, 0xFA, 0xEE), aging = Color.rgb(0xC2, 0xA6, 0x7C), agingStrength = 0.5f,
                ink = INK, accent = ACCENT, fiber = Color.rgb(0xA8, 0x92, 0x6E),
            )
            PaperStyle.SOFT_BEIGE -> PaperPalette(
                base = Color.rgb(0xE5, 0xDA, 0xC9), mottle = Color.rgb(0xBE, 0xAC, 0x95),
                core = Color.rgb(0xF6, 0xF1, 0xE8), aging = Color.rgb(0xA6, 0x90, 0x76), agingStrength = 0.6f,
                ink = INK, accent = Color.rgb(0x86, 0x68, 0x52), fiber = Color.rgb(0x92, 0x80, 0x6A),
            )
            PaperStyle.WHITE_HANDMADE -> PaperPalette(
                base = Color.rgb(0xF7, 0xF5, 0xF0), mottle = Color.rgb(0xD6, 0xD0, 0xC4),
                core = Color.rgb(0xFF, 0xFF, 0xFD), aging = Color.rgb(0xC9, 0xBF, 0xB0), agingStrength = 0.35f,
                ink = Color.rgb(0x26, 0x24, 0x22), accent = Color.rgb(0x8A, 0x6E, 0x5C), fiber = Color.rgb(0xA9, 0xA0, 0x92),
            )
        }

        fun seal(color: SealColor): Int? = when (color) {
            SealColor.ANTIQUE_BROWN -> Color.rgb(0x8C, 0x5A, 0x37)
            SealColor.BURGUNDY -> Color.rgb(0x74, 0x1F, 0x2B)
            SealColor.TERRACOTTA -> Color.rgb(0xA8, 0x55, 0x3A)
            SealColor.NONE -> null
        }
    }
}

internal fun Int.withAlpha(alpha: Float): Int =
    Color.argb((alpha.coerceIn(0f, 1f) * 255).toInt(), Color.red(this), Color.green(this), Color.blue(this))

internal fun Int.shade(amount: Float): Int {
    // amount > 0 lightens towards white, < 0 darkens towards black.
    fun ch(c: Int) = if (amount >= 0) (c + (255 - c) * amount).toInt() else (c * (1 + amount)).toInt()
    return Color.argb(Color.alpha(this), ch(Color.red(this)), ch(Color.green(this)), ch(Color.blue(this)))
}
