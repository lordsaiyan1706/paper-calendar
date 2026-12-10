package com.papercalendar.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import com.papercalendar.calendar.MonthGrid
import com.papercalendar.model.EventMarker
import com.papercalendar.model.Memory
import com.papercalendar.model.Mood
import com.papercalendar.model.SealColor
import com.papercalendar.model.TodayMarking
import com.papercalendar.model.WidgetStyle
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class SizeClass { SMALL, MEDIUM, LARGE;
    companion object {
        fun forDp(widthDp: Float, heightDp: Float): SizeClass = when {
            heightDp < 210f || widthDp < 170f -> SMALL
            heightDp >= 360f && widthDp >= 230f -> LARGE
            else -> MEDIUM
        }
    }
}

/** One line of the agenda printed below the grid on the large widget. */
data class AgendaLine(val date: LocalDate, val title: String, val time: String)

data class RenderSpec(
    val widthPx: Int,
    val heightPx: Int,
    /** Pixels per dp of the target display. */
    val density: Float,
    val sizeClass: SizeClass,
    val month: YearMonth,
    val today: LocalDate,
    val style: WidgetStyle,
    val eventCounts: Map<LocalDate, Int> = emptyMap(),
    val agenda: List<AgendaLine> = emptyList(),
    /** Days with a journal page, and the mood stamped on each (null = no mood). */
    val journal: Map<LocalDate, Mood?> = emptyMap(),
    /** "A month ago…" line on the large widget. */
    val memory: Memory? = null,
    /** Small pencilled note in the agenda area, e.g. "Reconnect Google Calendar". */
    val note: String? = null,
    /** Shown in the agenda area when there are no events. */
    val emptyAgendaText: String = "Nothing planned",
    val locale: Locale = Locale.getDefault(),
    /** Upper bound for the bitmap, to stay well inside RemoteViews' bitmap memory budget. */
    val maxBitmapPixels: Int = 1_400_000,
)

/**
 * Where things ended up, in widget pixel coordinates (not bitmap pixels), so transparent
 * RemoteViews hit-zones can be laid exactly over the printed dates.
 */
data class HitLayout(
    val width: Int,
    val height: Int,
    val header: RectF,
    /** Fraction of the header width occupied by each navigation zone. */
    val navFraction: Float,
    val grid: RectF,
    val rows: Int,
    val agenda: RectF?,
    val agendaRows: Int,
    /** Area of the pencilled note (e.g. "connect Google Calendar") when shown instead of events. */
    val noteArea: RectF? = null,
    /** The "A month ago" line, tappable to reopen that page. */
    val memoryArea: RectF? = null,
)

class RenderResult(val bitmap: Bitmap, val layout: HitLayout)

class PaperRenderer(context: Context) {
    private val fonts = PaperFonts(context.applicationContext)

    fun render(spec: RenderSpec): RenderResult {
        val w = spec.widthPx.coerceAtLeast(64)
        val h = spec.heightPx.coerceAtLeast(64)
        val k = min(1f, sqrt(spec.maxBitmapPixels.toFloat() / (w.toFloat() * h)))
        val bmp = Bitmap.createBitmap((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(bmp.width / w.toFloat(), bmp.height / h.toFloat())
        val layout = Composer(spec, w.toFloat(), h.toFloat()).draw(canvas)
        return RenderResult(bmp, layout)
    }

    /** Lays out and draws one sheet. All measurements derive from the design unit [u] (paper width / 300). */
    private inner class Composer(val spec: RenderSpec, val W: Float, val H: Float) {
        val ws = spec.style
        val dp = spec.density
        val palette = PaperPalette.of(ws.paper)
        val grid = MonthGrid(spec.month)
        val sealColor = if (spec.sizeClass == SizeClass.SMALL) null else PaperPalette.seal(ws.seal)
        val showAgenda = spec.sizeClass == SizeClass.LARGE && ws.showAgenda
        val seed = spec.month.year * 100L + spec.month.monthValue

        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = fonts.heading(ws.headingFont); color = palette.ink; letterSpacing = 0.045f
            textAlign = Paint.Align.CENTER
        }
        val scriptPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = fonts.script(ws.scriptFont); color = palette.accent; textAlign = Paint.Align.CENTER
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = fonts.label(); color = palette.ink; letterSpacing = 0.12f; textAlign = Paint.Align.CENTER
        }
        val numberPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = fonts.numerals(ws.numeralFont); color = palette.ink; textAlign = Paint.Align.CENTER
        }

        val monthName = spec.month.month.getDisplayName(TextStyle.FULL_STANDALONE, spec.locale)
            .replaceFirstChar { it.titlecase(spec.locale) }
        val headingText = monthName.uppercase(spec.locale)

        // ---- Natural proportions, in design units -----------------------------------------
        private fun capRatio(p: Paint, sample: String): Float {
            val old = p.textSize; p.textSize = 100f
            val r = Rect(); p.getTextBounds(sample, 0, sample.length, r)
            p.textSize = old
            return r.height() / 100f
        }

        private fun widthAt100(p: Paint, s: String): Float {
            val old = p.textSize; p.textSize = 100f
            val wv = p.measureText(s); p.textSize = old
            return wv
        }

        fun draw(c: Canvas): HitLayout {
            val margin = max(6f * dp, min(W, H) * 0.035f)
            val sealFrac = if (sealColor != null) 0.062f else 0f

            // Heading size: the longest month must span ~80% of the paper; others keep that size.
            val longest = (1..12).maxOf { widthAt100(headingPaint, java.time.Month.of(it).getDisplayName(TextStyle.FULL_STANDALONE, spec.locale).uppercase(spec.locale)) }
            val current = widthAt100(headingPaint, headingText)
            val headingWidthFrac = 0.80f
            val headingSizeU = min(48f, headingWidthFrac * 300f * 100f / max(longest, current)) // in u
            val capU = headingSizeU * capRatio(headingPaint, "HMEB")
            val scriptSizeU = headingSizeU * 0.92f
            val scriptTopU = scriptSizeU * -top(scriptPaint, "Septemberlfy")
            val scriptBottomU = scriptSizeU * bottom(scriptPaint, "Septemberlfy")

            // Vertical stack in design units (excluding grid rows and agenda slots).
            val sealRU = sealFrac * 300f
            val topGapU = if (sealColor != null) sealRU + 14f else 20f
            var headerU = capU
            if (ws.showScript) headerU += capU * 0.06f + scriptTopU * 0.86f + scriptBottomU * 0.6f
            if (ws.showYear) headerU += 12f
            val afterHeaderU = 14f
            val weekdayU = 16f
            val bottomU = 22f
            val fixedU = topGapU + headerU + afterHeaderU + weekdayU + bottomU
            val rowMinU = 24f; val rowNatU = 27f; val rowMaxU = 37f
            val agendaHeadU = 18f; val slotU = 21f
            val minAgendaSlots = if (showAgenda) 2 else 0
            val memory = spec.memory?.takeIf { showAgenda && ws.showMemories }
            val memoryU = if (memory != null) 26f else 0f
            val naturalU = fixedU + grid.rows * rowNatU + memoryU + (if (showAgenda) agendaHeadU + minAgendaSlots * slotU else 0f)

            // Fit: paper width from the widget width, shrink uniformly if too tall.
            val availW = W - 2 * margin
            val availH = H - 2 * margin
            var u = availW / 300f
            val protrude = sealRU * 0.95f
            if ((naturalU + protrude) * u > availH) u = availH / (naturalU + protrude)
            val paperW = 300f * u
            var extra = availH - (naturalU + protrude) * u
            var rowH = rowNatU * u
            val growRows = min(extra, (rowMaxU - rowNatU) * u * grid.rows)
            // Large: grow rows a little, then fill with agenda. Others: grow rows.
            val rowGrowth = if (showAgenda) growRows * 0.5f else growRows
            rowH += rowGrowth / grid.rows
            extra -= rowGrowth
            var slots = minAgendaSlots
            if (showAgenda) {
                val more = (extra / (slotU * u)).toInt().coerceIn(0, 6 - slots)
                slots += more
                extra -= more * slotU * u
            }
            val paperH = (naturalU - (if (showAgenda) minAgendaSlots * slotU else 0f) + slots * slotU) * u +
                (rowH - rowNatU * u) * grid.rows
            val left = (W - paperW) / 2f
            val totalH = protrude * u + paperH
            val topY = margin + max(0f, (availH - totalH) / 2f) + protrude * u
            val paper = RectF(left, topY, left + paperW, topY + paperH)

            // ---- Paper --------------------------------------------------------------------
            val surface = PaperSurface(paper, dp, tornDepth = 12f * u, seed = seed)
            surface.drawShadow(c)
            surface.drawTornCore(c, palette)
            c.save()
            c.clipPath(surface.paperPath)
            surface.drawBase(c, palette, ws.textureIntensity)

            // ---- Typography ---------------------------------------------------------------
            var y = paper.top + topGapU * u
            val cx = paper.centerX()
            headingPaint.textSize = headingSizeU * u
            val headingTop = y
            val headingBaseline = y + capU * u
            c.drawText(headingText, cx, headingBaseline, headingPaint)
            y = headingBaseline
            if (ws.showScript) {
                scriptPaint.textSize = scriptSizeU * u
                val maxW = paperW * 0.78f
                val sw = scriptPaint.measureText(monthName)
                if (sw > maxW) scriptPaint.textSize *= maxW / sw
                val baseline = headingBaseline + capU * u * 0.06f + scriptTopU * u * 0.86f
                // Cursive script sits slightly right of centre, like a hand-written flourish.
                c.drawText(monthName, cx + paperW * 0.015f, baseline, scriptPaint)
                y = baseline + scriptBottomU * u * 0.6f
            }
            if (ws.showYear) {
                labelPaint.textSize = 7.5f * u
                labelPaint.color = palette.accent
                labelPaint.letterSpacing = 0.42f
                y += 11f * u
                c.drawText(spec.month.year.toString(), cx, y, labelPaint)
                y += 1f * u
                labelPaint.letterSpacing = 0.12f
            }
            val headerRect = RectF(paper.left, headingTop - 6f * u, paper.right, y + 4f * u)

            // Navigation marks either side of the heading.
            val navFraction = 0.125f // matches the 1:6:1 weights in widget_paper.xml
            val chevronColor = palette.ink.withAlpha(0.32f)
            val chevY = headingBaseline - capU * u * 0.5f
            InkMarks.chevron(c, paper.left + paperW * 0.055f, chevY, 7f * u, true, 0.9f * u, chevronColor)
            InkMarks.chevron(c, paper.right - paperW * 0.055f, chevY, 7f * u, false, 0.9f * u, chevronColor)

            // ---- Weekday labels and dates ---------------------------------------------------
            y += afterHeaderU * u
            val gridLeft = paper.left + paperW * 0.10f
            val gridRight = paper.right - paperW * 0.10f
            val cellW = (gridRight - gridLeft) / 7f
            labelPaint.textSize = 8.4f * u
            labelPaint.color = palette.ink.withAlpha(0.92f)
            val wdBaseline = y + 9f * u
            grid.weekdayOrder.forEachIndexed { i, d ->
                c.drawText(
                    d.getDisplayName(TextStyle.NARROW, spec.locale).uppercase(spec.locale),
                    gridLeft + cellW * (i + 0.5f), wdBaseline, labelPaint,
                )
            }
            y += weekdayU * u
            val gridTop = y
            val gridRect = RectF(gridLeft, gridTop, gridRight, gridTop + rowH * grid.rows)
            drawDates(c, gridLeft, gridTop, cellW, rowH, u)
            y = gridTop + rowH * grid.rows

            // ---- Agenda ---------------------------------------------------------------------
            var agendaRect: RectF? = null
            var agendaRows = 0
            var noteArea: RectF? = null
            if (showAgenda) {
                y += 4f * u
                drawAgendaHeading(c, gridLeft, gridRight, y + 7f * u, u)
                y += agendaHeadU * u
                val rect = RectF(gridLeft, y, gridRight, y + slots * slotU * u)
                agendaRows = drawAgenda(c, rect, slots, slotU * u, u)
                if (agendaRows > 0) agendaRect = RectF(rect.left, rect.top, rect.right, rect.top + agendaRows * slotU * u)
                else noteArea = RectF(rect.left, rect.top, rect.right, rect.top + slotU * u * 1.2f)
                y = rect.bottom
            }
            var memoryArea: RectF? = null
            if (memory != null) {
                memoryArea = RectF(gridLeft, y, gridRight, y + memoryU * u)
                drawMemory(c, memoryArea, memory, u)
            }

            surface.drawFinish(c, palette, ws.textureIntensity)
            c.restore()

            // The seal goes on last – it is a separate object sitting on top of the paper.
            sealColor?.let { WaxSeal.draw(c, cx, paper.top + sealRU * u * 0.12f, sealRU * u, it, seed) }

            return HitLayout(
                width = W.toInt(), height = H.toInt(), header = headerRect, navFraction = navFraction,
                grid = gridRect, rows = grid.rows, agenda = agendaRect, agendaRows = agendaRows, noteArea = noteArea, memoryArea = memoryArea,
            )
        }

        private fun top(p: Paint, s: String): Float {
            val old = p.textSize; p.textSize = 100f
            val r = Rect(); p.getTextBounds(s, 0, s.length, r); p.textSize = old
            return r.top / 100f
        }

        private fun bottom(p: Paint, s: String): Float {
            val old = p.textSize; p.textSize = 100f
            val r = Rect(); p.getTextBounds(s, 0, s.length, r); p.textSize = old
            return r.bottom / 100f
        }

        private fun drawDates(c: Canvas, left: Float, top: Float, cellW: Float, rowH: Float, u: Float) {
            val size = min(rowH * 0.47f, cellW * 0.44f).coerceAtMost(15.5f * u)
            numberPaint.textSize = size
            val cap = capRatio(numberPaint, "0123456789") * size
            val markColor = palette.accent
            for (row in 0 until grid.rows) for (col in 0 until 7) {
                val cell = grid.cellAt(row, col)
                val cx = left + cellW * (col + 0.5f)
                val cy = top + rowH * (row + 0.5f)
                val indicators = ws.showEventIndicators && (spec.eventCounts[cell.date] ?: 0) > 0
                val baseline = cy + cap / 2f - if (ws.showEventIndicators) rowH * 0.05f else 0f
                val rnd = Random(cell.date.toEpochDay() * 31 + 7)
                val isToday = cell.date == spec.today
                val fade = if (cell.inMonth) 1f else 0.26f

                if (isToday) {
                    val markC = markColor.withAlpha(fade)
                    val mx = cx; val my = baseline - cap / 2f
                    when (ws.todayMarking) {
                        TodayMarking.HANDWRITTEN -> InkMarks.wash(c, mx, my, size * 0.95f, palette.accent.shade(-0.1f), rnd)
                        TodayMarking.CIRCLE -> InkMarks.circle(c, mx, my, size * 0.98f, size * 0.86f, max(0.9f, size * 0.075f), markC, rnd)
                        TodayMarking.UNDERLINE -> {
                            val half = max(numberPaint.measureText(cell.date.dayOfMonth.toString()) * 0.62f, size * 0.42f)
                            InkMarks.underline(c, cx - half, cx + half, baseline + size * 0.2f, max(0.8f, size * 0.07f), markC, rnd)
                        }
                    }
                }
                numberPaint.color = palette.ink.withAlpha(fade)
                val label = cell.date.dayOfMonth.toString()
                c.drawText(label, cx, baseline, numberPaint)

                if (ws.showJournalMarks && spec.journal.containsKey(cell.date)) {
                    val mx = cx + numberPaint.measureText(label) / 2f + size * 0.2f
                    val my = baseline - cap - size * 0.02f
                    val mood = spec.journal[cell.date]
                    if (mood != null) InkMarks.waxDot(c, mx, my, max(1.2f, size * 0.15f), mood.color.withAlpha(fade))
                    else InkMarks.star(c, mx, my, size * 0.17f, max(0.5f, size * 0.045f), palette.accent.withAlpha(fade), rnd)
                }

                if (indicators) {
                    val count = spec.eventCounts[cell.date] ?: 0
                    val dy = baseline + if (isToday && ws.todayMarking == TodayMarking.UNDERLINE) size * 0.62f else size * 0.42f
                    val color = palette.accent.withAlpha(fade)
                    when (ws.eventMarker) {
                        EventMarker.DOTS -> InkMarks.dots(c, cx, dy, count, max(0.7f, size * 0.075f), color, rnd)
                        EventMarker.TICKS -> InkMarks.ticks(c, cx, dy, count, size * 0.42f, max(0.6f, size * 0.06f), color, rnd)
                    }
                }
            }
        }

        private fun drawAgendaHeading(c: Canvas, l: Float, r: Float, y: Float, u: Float) {
            labelPaint.textSize = 6.4f * u
            labelPaint.color = palette.accent
            labelPaint.letterSpacing = 0.32f
            val text = "UPCOMING"
            val tw = labelPaint.measureText(text)
            val cx = (l + r) / 2f
            c.drawText(text, cx, y + 2.2f * u, labelPaint)
            val rnd = Random(seed * 3)
            val ruleColor = palette.accent.withAlpha(0.55f)
            InkMarks.rule(c, l + 4f * u, cx - tw / 2f - 6f * u, y, 0.55f * u, ruleColor, rnd)
            InkMarks.rule(c, cx + tw / 2f + 6f * u, r - 4f * u, y, 0.55f * u, ruleColor, rnd)
            labelPaint.letterSpacing = 0.12f
        }

        private fun drawMemory(c: Canvas, area: RectF, memory: Memory, u: Float) {
            val label = TextPaint(labelPaint).apply {
                textAlign = Paint.Align.LEFT; textSize = 5.8f * u; color = palette.accent; letterSpacing = 0.24f
            }
            val hand = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = fonts.handwriting(); textSize = 12.5f * u; color = palette.ink.withAlpha(0.85f)
            }
            val top = area.top + 4f * u
            InkMarks.star(c, area.left + 2.2f * u, top + 0.2f * u, 2.1f * u, 0.45f * u, palette.accent, Random(seed * 7))
            c.drawText(memory.label.uppercase(spec.locale), area.left + 6f * u, top + 2f * u, label)
            val text = TextUtils.ellipsize("\u201C" + memory.text + "\u201D", hand, area.width() - 6f * u, TextUtils.TruncateAt.END).toString()
            c.drawText(text, area.left + 6f * u, top + 16f * u, hand)
        }

        /** Returns the number of event rows drawn (= tappable rows). */
        private fun drawAgenda(c: Canvas, rect: RectF, slots: Int, slotH: Float, u: Float): Int {
            val lines = spec.agenda.take(slots)
            if (lines.isEmpty()) {
                val note = spec.note
                val hand = TextPaint(scriptPaint).apply { textSize = 15f * u; color = palette.accent.withAlpha(0.8f) }
                c.drawText(note ?: spec.emptyAgendaText, rect.centerX(), rect.top + slotH * 0.75f, hand)
                return 0
            }
            val datePaint = TextPaint(labelPaint).apply {
                textAlign = Paint.Align.LEFT; textSize = 6.2f * u; color = palette.accent; letterSpacing = 0.14f
            }
            val dayPaint = TextPaint(numberPaint).apply {
                textAlign = Paint.Align.LEFT; textSize = 11.5f * u; color = palette.ink
            }
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = fonts.bodySerif(); textSize = 9.2f * u; color = palette.ink
            }
            val timePaint = TextPaint(labelPaint).apply {
                textAlign = Paint.Align.RIGHT; textSize = 6f * u; color = palette.ink.withAlpha(0.6f); letterSpacing = 0.06f
            }
            val leader = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.ink.withAlpha(0.28f) }
            var lastDate: LocalDate? = null
            lines.forEachIndexed { i, line ->
                val top = rect.top + i * slotH
                val baseline = top + slotH * 0.62f
                val x0 = rect.left
                if (line.date != lastDate) {
                    c.drawText(line.date.dayOfMonth.toString(), x0, baseline, dayPaint)
                    val dw = dayPaint.measureText("00") + 2.5f * u
                    c.drawText(
                        line.date.dayOfWeek.getDisplayName(TextStyle.SHORT, spec.locale).uppercase(spec.locale),
                        x0 + dw, baseline - 0.4f * u, datePaint,
                    )
                }
                lastDate = line.date
                val titleX = rect.left + rect.width() * 0.25f
                val timeW = if (line.time.isNotEmpty()) timePaint.measureText(line.time) else 0f
                val maxTitle = rect.right - titleX - timeW - 10f * u
                val title = TextUtils.ellipsize(line.title, titlePaint, maxTitle, TextUtils.TruncateAt.END).toString()
                c.drawText(title, titleX, baseline, titlePaint)
                if (line.time.isNotEmpty()) {
                    c.drawText(line.time, rect.right, baseline, timePaint)
                    var lx = titleX + titlePaint.measureText(title) + 3f * u
                    val end = rect.right - timeW - 3f * u
                    while (lx < end) { c.drawCircle(lx, baseline - 0.6f * u, 0.38f * u, leader); lx += 2.6f * u }
                }
            }
            return lines.size
        }
    }
}
