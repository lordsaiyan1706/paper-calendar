package com.papercalendar.model

/**
 * Every appearance option the user can change. The values are deliberately constrained so that
 * any combination still reads as a piece of vintage stationery.
 */
enum class PaperStyle(val label: String) {
    VINTAGE_IVORY("Vintage ivory"),
    AGED_PARCHMENT("Aged parchment"),
    WARM_CREAM("Warm cream"),
    SOFT_BEIGE("Soft beige"),
    WHITE_HANDMADE("White handmade"),
}

enum class HeadingFont(val label: String) {
    BODONI_MODA("Bodoni Moda"),
    CORMORANT_GARAMOND("Cormorant Garamond"),
    PLAYFAIR_DISPLAY("Playfair Display"),
}

enum class ScriptFont(val label: String) {
    ALLURA("Allura"),
    PARISIENNE("Parisienne"),
    GREAT_VIBES("Great Vibes"),
}

enum class NumeralFont(val label: String) {
    LORA("Lora"),
    CORMORANT_GARAMOND("Cormorant Garamond"),
}

enum class SealColor(val label: String) {
    ANTIQUE_BROWN("Antique brown"),
    BURGUNDY("Burgundy"),
    TERRACOTTA("Terracotta"),
    NONE("No wax seal"),
}

enum class TodayMarking(val label: String) {
    CIRCLE("Ink circle"),
    UNDERLINE("Underline"),
    HANDWRITTEN("Ink wash"),
}

enum class EventMarker(val label: String) {
    DOTS("Minimal dots"),
    TICKS("Pen ticks"),
}

data class WidgetStyle(
    val paper: PaperStyle = PaperStyle.VINTAGE_IVORY,
    val headingFont: HeadingFont = HeadingFont.BODONI_MODA,
    val scriptFont: ScriptFont = ScriptFont.ALLURA,
    val numeralFont: NumeralFont = NumeralFont.LORA,
    val seal: SealColor = SealColor.ANTIQUE_BROWN,
    val todayMarking: TodayMarking = TodayMarking.CIRCLE,
    val eventMarker: EventMarker = EventMarker.DOTS,
    val showScript: Boolean = true,
    val showYear: Boolean = false,
    val showEventIndicators: Boolean = true,
    val showAgenda: Boolean = true,
    /** Small ink star (or mood seal) beside dates that have a journal page. */
    val showJournalMarks: Boolean = true,
    /** "A month ago…" line on the large widget. */
    val showMemories: Boolean = true,
    /** 0f = smooth paper, 1f = heavily textured. Default mirrors the reference photograph. */
    val textureIntensity: Float = 0.55f,
)
