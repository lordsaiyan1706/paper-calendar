package com.papercalendar.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.papercalendar.model.JournalEntry
import com.papercalendar.model.WidgetStyle
import com.papercalendar.render.InkMarks
import com.papercalendar.render.MoodSeals
import com.papercalendar.render.PaperFonts
import com.papercalendar.render.PaperPalette
import com.papercalendar.render.PaperSurface
import java.io.OutputStream
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.Random

/**
 * Exports the journal as A5 pages that look printed: textured paper (rasterised), with the
 * heading, dates and handwriting drawn as real vector text so the PDF stays sharp and searchable.
 */
class JournalPdf(context: Context, private val ws: WidgetStyle, private val locale: Locale = Locale.getDefault()) {
    private val fonts = PaperFonts(context.applicationContext)
    private val palette = PaperPalette.of(ws.paper)

    private val pageW = 420  // A5 in points
    private val pageH = 595
    private val margin = 44f

    private val heading = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fonts.heading(ws.headingFont); color = palette.ink; textSize = 30f
        letterSpacing = 0.05f; textAlign = Paint.Align.CENTER
    }
    private val script = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fonts.script(ws.scriptFont); color = palette.accent; textSize = 28f; textAlign = Paint.Align.CENTER
    }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fonts.label(); color = palette.accent; textSize = 7.5f; letterSpacing = 0.22f
    }
    private val hand = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fonts.handwriting(); color = palette.ink; textSize = 14f
    }
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent.let { (it and 0x00FFFFFF) or (0x40 shl 24) }; strokeWidth = 0.5f }

    /** Where pages go: a PDF on the device, or bitmaps for previews and tests. */
    interface PageSink {
        fun begin(pageNo: Int, width: Int, height: Int): Canvas
        fun end()
    }

    fun write(entries: List<JournalEntry>, out: OutputStream) {
        val doc = PdfDocument()
        var page: PdfDocument.Page? = null
        draw(entries, object : PageSink {
            override fun begin(pageNo: Int, width: Int, height: Int): Canvas =
                doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNo).create()).also { page = it }.canvas
            override fun end() { page?.let(doc::finishPage); page = null }
        })
        doc.writeTo(out)
        doc.close()
    }

    /** Lays the journal out month by month, starting a new page whenever one fills up. */
    fun draw(entries: List<JournalEntry>, sink: PageSink) {
        val background = paperBackground()
        var pageNo = 0
        entries.filter { !it.isEmpty }.sortedBy { it.date }.groupBy { YearMonth.from(it.date) }.forEach { (month, days) ->
            var c = sink.begin(++pageNo, pageW, pageH)
            var y = startPage(c, background, month, continued = false, pageNo)
            for (entry in days) {
                val blocks = entry.gratitude.filter { it.isNotBlank() }.map { layout(it) }
                val needed = 22f + blocks.sumOf { it.height + 8 }.toFloat() + 12f
                if (y + needed > pageH - margin) {
                    sink.end()
                    c = sink.begin(++pageNo, pageW, pageH)
                    y = startPage(c, background, month, continued = true, pageNo)
                }
                y = drawEntry(c, entry, blocks, y)
            }
            sink.end()
        }
        background.recycle()
    }

    private fun layout(text: String): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, hand, (pageW - 2 * margin - 18f).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.05f).build()

    private fun startPage(c: Canvas, background: Bitmap, month: YearMonth, continued: Boolean, pageNo: Int): Float {
        c.drawBitmap(background, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        val name = month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        val cx = pageW / 2f
        var y: Float
        if (!continued) {
            c.drawText(name.uppercase(locale), cx, 92f, heading)
            c.drawText("Gratitude", cx, 122f, script)
            label.textAlign = Paint.Align.CENTER
            c.drawText(month.year.toString(), cx, 142f, label)
            y = 172f
        } else {
            label.textAlign = Paint.Align.CENTER
            c.drawText("${name.uppercase(locale)} ${month.year} · CONTINUED", cx, 62f, label)
            y = 88f
        }
        label.textAlign = Paint.Align.CENTER
        c.drawText(pageNo.toString(), cx, pageH - 24f, label)
        label.textAlign = Paint.Align.LEFT
        return y
    }

    private fun drawEntry(c: Canvas, entry: JournalEntry, blocks: List<StaticLayout>, top: Float): Float {
        var y = top
        val dayLabel = entry.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(locale) + "  " + entry.date.dayOfMonth
        c.drawText(dayLabel, margin, y + 8f, label)
        val labelW = label.measureText(dayLabel)
        entry.mood?.let { mood ->
            val seal = MoodSeals.bitmap(mood, 64)
            c.drawBitmap(seal, null, RectF(margin + labelW + 6f, y - 4f, margin + labelW + 22f, y + 12f), Paint(Paint.FILTER_BITMAP_FLAG))
            val moodPaint = TextPaint(hand).apply { textSize = 11f; color = palette.accent }
            c.drawText(mood.label.lowercase(locale), margin + labelW + 25f, y + 8f, moodPaint)
        }
        c.drawLine(margin, y + 13f, pageW - margin, y + 13f, rule)
        y += 22f
        val rnd = Random(entry.date.toEpochDay())
        for (block in blocks) {
            InkMarks.star(c, margin + 4f, y + 8f, 3.2f, 0.6f, palette.accent, rnd)
            c.save()
            c.translate(margin + 16f, y)
            block.draw(c)
            c.restore()
            y += block.height + 8f
        }
        return y + 12f
    }

    /** One rasterised sheet of the chosen paper, reused for every page. */
    private fun paperBackground(): Bitmap {
        val k = 1.6f
        val bmp = Bitmap.createBitmap((pageW * k).toInt(), (pageH * k).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(k, k)
        // Extend past the page so the deckled edges and tear fall outside the print area.
        val bounds = RectF(-6f, -6f, pageW + 6f, pageH + 30f)
        val surface = PaperSurface(bounds, dp = 1f, tornDepth = 6f, seed = 1234)
        c.save()
        c.clipPath(surface.paperPath)
        surface.drawBase(c, palette, ws.textureIntensity)
        surface.drawFinish(c, palette, ws.textureIntensity * 0.8f)
        c.restore()
        return bmp
    }
}
