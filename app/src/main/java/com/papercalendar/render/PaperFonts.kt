package com.papercalendar.render

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.papercalendar.R
import com.papercalendar.model.HeadingFont
import com.papercalendar.model.NumeralFont
import com.papercalendar.model.ScriptFont

/**
 * Loads the bundled Google Fonts (OFL) from res/font.
 *
 * Widgets cannot rely on custom fonts inside RemoteViews TextViews: support differs between
 * Android versions and launchers, and Glance only exposes generic system families. Rendering
 * the paper in our own process with these Typefaces is what keeps the typography identical
 * on every launcher.
 */
class PaperFonts(private val context: Context) {
    private val cache = HashMap<Int, Typeface>()

    // Shared by the widget renderer and the in-app live preview, which may run concurrently.
    @Synchronized
    private fun load(id: Int): Typeface =
        cache.getOrPut(id) { ResourcesCompat.getFont(context, id) ?: Typeface.SERIF }

    fun heading(font: HeadingFont): Typeface = load(
        when (font) {
            HeadingFont.BODONI_MODA -> R.font.bodoni_moda_medium
            HeadingFont.CORMORANT_GARAMOND -> R.font.cormorant_garamond_semibold
            HeadingFont.PLAYFAIR_DISPLAY -> R.font.playfair_display_medium
        }
    )

    fun script(font: ScriptFont): Typeface = load(
        when (font) {
            ScriptFont.ALLURA -> R.font.allura_regular
            ScriptFont.PARISIENNE -> R.font.parisienne_regular
            ScriptFont.GREAT_VIBES -> R.font.great_vibes_regular
        }
    )

    fun numerals(font: NumeralFont): Typeface = load(
        when (font) {
            NumeralFont.LORA -> R.font.lora_regular
            NumeralFont.CORMORANT_GARAMOND -> R.font.cormorant_garamond_semibold
        }
    )

    /** Casual handwriting for journal text – readable at small sizes, unlike the display scripts. */
    fun handwriting(): Typeface = load(R.font.caveat_medium)

    fun bodySerif(): Typeface = load(R.font.lora_regular)
    fun label(): Typeface = load(R.font.dm_sans_medium)
}
