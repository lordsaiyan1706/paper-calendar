package com.papercalendar

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.test.core.app.ApplicationProvider
import com.papercalendar.model.*
import com.papercalendar.render.AgendaLine
import com.papercalendar.model.Memory
import com.papercalendar.model.Mood
import com.papercalendar.render.PaperRenderer
import com.papercalendar.render.RenderSpec
import com.papercalendar.render.SizeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * Renders the real widget bitmaps with Robolectric's native (Skia) graphics so the design can
 * be reviewed without a device. Output: app/build/previews/ *.png
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class RenderPreviewTest {
    private val out = File("build/previews").apply { mkdirs() }
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private val today = LocalDate.of(2026, 12, 9)
    private val events = mapOf(
        LocalDate.of(2026, 12, 3) to 1, LocalDate.of(2026, 12, 9) to 2, LocalDate.of(2026, 12, 12) to 1,
        LocalDate.of(2026, 12, 18) to 3, LocalDate.of(2026, 12, 24) to 1, LocalDate.of(2026, 12, 25) to 2,
    )
    private val agenda = listOf(
        AgendaLine(LocalDate.of(2026, 12, 9), "Coffee with Amelia", "10:30"),
        AgendaLine(LocalDate.of(2026, 12, 9), "Pottery class", "18:00"),
        AgendaLine(LocalDate.of(2026, 12, 12), "Winter market in the old town", "All day"),
        AgendaLine(LocalDate.of(2026, 12, 18), "Book club — Middlemarch", "19:30"),
        AgendaLine(LocalDate.of(2026, 12, 24), "Christmas Eve dinner", "20:00"),
        AgendaLine(LocalDate.of(2026, 12, 25), "Christmas Day", "All day"),
    )

    private val journal = mapOf<LocalDate, Mood?>(
        LocalDate.of(2026, 12, 1) to null, LocalDate.of(2026, 12, 2) to Mood.CONTENT, LocalDate.of(2026, 12, 4) to null,
        LocalDate.of(2026, 12, 5) to Mood.JOYFUL, LocalDate.of(2026, 12, 6) to Mood.LOW, LocalDate.of(2026, 12, 7) to null,
        LocalDate.of(2026, 12, 8) to Mood.CONTENT, LocalDate.of(2026, 12, 9) to Mood.JOYFUL,
    )
    private val memory = Memory(LocalDate.of(2026, 11, 9), "A month ago", "Long walk by the river with Maa")

    private fun render(name: String, wDp: Int, hDp: Int, style: WidgetStyle = WidgetStyle(), month: YearMonth = YearMonth.of(2026, 12)) {
        val d = 3f
        val spec = RenderSpec(
            widthPx = (wDp * d).toInt(), heightPx = (hDp * d).toInt(), density = d,
            sizeClass = SizeClass.forDp(wDp.toFloat(), hDp.toFloat()), month = month, today = today,
            style = style, eventCounts = events, agenda = agenda, journal = journal, memory = memory,
        )
        val result = PaperRenderer(ctx).render(spec)
        // Composite onto a muted "wallpaper" so shadows and torn edges are visible.
        val bg = Bitmap.createBitmap(result.bitmap.width, result.bitmap.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bg)
        c.drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, bg.width.toFloat(), bg.height.toFloat(), Color.rgb(0x9A, 0x9C, 0x96), Color.rgb(0x6E, 0x62, 0x55), Shader.TileMode.CLAMP)
        })
        c.drawBitmap(result.bitmap, 0f, 0f, null)
        File(out, "$name.png").outputStream().use { bg.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Also the raw transparent bitmap (used for the widget picker preview).
        File(out, "$name-raw.png").outputStream().use { result.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Debug overlay: the RemoteViews hit-zones exactly as WidgetUpdater lays them out.
        val k = result.bitmap.width / spec.widthPx.toFloat()
        val l = result.layout
        val stroke = Paint().apply { setStyle(Paint.Style.STROKE); strokeWidth = 2f; color = Color.argb(160, 200, 30, 30) }
        c.save(); c.scale(k, k)
        val cw = l.grid.width() / 7f; val rh = l.grid.height() / l.rows
        for (r in 0 until l.rows) for (col in 0 until 7)
            c.drawRect(l.grid.left + col * cw, l.grid.top + r * rh, l.grid.left + (col + 1) * cw, l.grid.top + (r + 1) * rh, stroke)
        val nav = l.header.width() * l.navFraction
        stroke.color = Color.argb(160, 30, 30, 200)
        c.drawRect(l.header.left, l.header.top, l.header.left + nav, l.header.bottom, stroke)
        c.drawRect(l.header.right - nav, l.header.top, l.header.right, l.header.bottom, stroke)
        l.agenda?.let { a -> val ah = a.height() / l.agendaRows; for (i in 0 until l.agendaRows) c.drawRect(a.left, a.top + i * ah, a.right, a.top + (i + 1) * ah, stroke) }
        c.restore()
        File(out, "$name-hits.png").outputStream().use { bg.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("$name -> ${result.layout}")
    }

    @Test fun medium() = render("medium", 300, 330)
    @Test fun large() = render("large", 320, 560)
    @Test fun small() = render("small", 180, 180)
    @Test fun september() = render("september", 300, 360, month = YearMonth.of(2024, 9))
    @Test fun variants() {
        render("v-parchment", 300, 340, WidgetStyle(paper = PaperStyle.AGED_PARCHMENT, seal = SealColor.BURGUNDY, todayMarking = TodayMarking.HANDWRITTEN, headingFont = HeadingFont.CORMORANT_GARAMOND, scriptFont = ScriptFont.PARISIENNE, showYear = true))
        render("v-white", 300, 340, WidgetStyle(paper = PaperStyle.WHITE_HANDMADE, seal = SealColor.TERRACOTTA, todayMarking = TodayMarking.UNDERLINE, headingFont = HeadingFont.PLAYFAIR_DISPLAY, scriptFont = ScriptFont.GREAT_VIBES, eventMarker = EventMarker.TICKS))
        render("v-feb", 300, 330, WidgetStyle(paper = PaperStyle.SOFT_BEIGE, seal = SealColor.NONE), month = YearMonth.of(2027, 2))
    }
}
