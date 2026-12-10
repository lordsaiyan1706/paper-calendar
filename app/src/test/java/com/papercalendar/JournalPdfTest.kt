package com.papercalendar

import androidx.test.core.app.ApplicationProvider
import com.papercalendar.journal.JournalPdf
import com.papercalendar.model.JournalEntry
import com.papercalendar.model.Mood
import com.papercalendar.model.WidgetStyle
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class JournalPdfTest {
    @Test fun `exports a month of pages`() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val lines = listOf(
            "Morning chai on the porch while the city was still asleep",
            "Call with Maa – she laughed at my terrible joke",
            "The first winter oranges at the market",
            "Finished the book I've been carrying around for weeks",
            "A stranger held the lift for me",
        )
        val entries = (1..20).map { d ->
            JournalEntry(
                LocalDate.of(2026, 11, d),
                listOf(lines[d % 5], lines[(d + 2) % 5], if (d % 3 == 0) "" else lines[(d + 4) % 5]),
                Mood.entries[d % Mood.entries.size].takeIf { d % 4 != 0 },
            )
        } + JournalEntry(LocalDate.of(2026, 12, 9), listOf("Coffee with Amelia", "", ""), Mood.JOYFUL)
        // Robolectric has no native PDF writer, so render the very same pages to bitmaps.
        val pages = ArrayList<android.graphics.Bitmap>()
        JournalPdf(ctx, WidgetStyle()).draw(entries, object : JournalPdf.PageSink {
            override fun begin(pageNo: Int, width: Int, height: Int): android.graphics.Canvas {
                val bmp = android.graphics.Bitmap.createBitmap(width * 2, height * 2, android.graphics.Bitmap.Config.ARGB_8888)
                pages += bmp
                return android.graphics.Canvas(bmp).apply { scale(2f, 2f) }
            }
            override fun end() {}
        })
        // 20 November pages overflow onto a continuation page; December gets its own.
        assertTrue("pages: ${pages.size}", pages.size >= 3)
        File("build/previews").mkdirs()
        pages.forEachIndexed { i, b ->
            File("build/previews/journal-page-${i + 1}.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
