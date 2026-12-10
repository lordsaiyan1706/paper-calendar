package com.papercalendar.model

import android.graphics.Color
import java.time.LocalDate

/** How the day felt, stamped as a small wax seal. [curve] bends the engraved mouth (+1 smile … -1 frown). */
enum class Mood(val label: String, val curve: Float, val color: Int) {
    JOYFUL("Joyful", 1f, Color.rgb(0xB0, 0x5E, 0x3E)),
    CONTENT("Content", 0.55f, Color.rgb(0x8C, 0x5A, 0x37)),
    OKAY("Okay", 0f, Color.rgb(0x8A, 0x7A, 0x62)),
    LOW("Low", -0.55f, Color.rgb(0x5E, 0x6B, 0x74)),
    ROUGH("Rough", -1f, Color.rgb(0x74, 0x1F, 0x2B));
}

data class JournalEntry(
    val date: LocalDate,
    val gratitude: List<String>,
    val mood: Mood?,
) {
    val isEmpty: Boolean get() = gratitude.all { it.isBlank() } && mood == null
    val hasGratitude: Boolean get() = gratitude.any { it.isNotBlank() }

    companion object {
        const val LINES = 3
        fun empty(date: LocalDate) = JournalEntry(date, List(LINES) { "" }, null)

        val PROMPTS = listOf(
            "Today I'm grateful for…",
            "Someone who made today better…",
            "A small joy I noticed…",
        )
    }
}

/** A past page resurfaced on the large widget, e.g. "A month ago · Call with Maa". */
data class Memory(val date: LocalDate, val label: String, val text: String)

enum class CalendarSource(val label: String) {
    DEVICE("Phone calendars"),
    GOOGLE("Google account"),
}
