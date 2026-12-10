package com.papercalendar

import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.papercalendar.calendar.MonthGrid
import com.papercalendar.widget.LargePaperWidget
import com.papercalendar.widget.MediumPaperWidget
import com.papercalendar.widget.WidgetUpdater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth

/** Drives a real widget update: settings + Room + renderer + RemoteViews applied to views. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WidgetUpdateTest {
    private val app = ApplicationProvider.getApplicationContext<PaperCalendarApp>()

    @Test fun `medium widget lays hit zones over the printed grid`() = runBlocking {
        val shadow = shadowOf(AppWidgetManager.getInstance(app))
        val id = shadow.createWidget(MediumPaperWidget::class.java, R.layout.widget_loading)
        AppWidgetManager.getInstance(app).updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 360)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 280); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 330)
        })
        WidgetUpdater.update(app, intArrayOf(id))
        val root = shadow.getViewFor(id)
        val paper = root.findViewById<ImageView>(R.id.paper)
        assertNotNull(paper.drawable)

        val rows = MonthGrid(YearMonth.now()).rows
        for (r in 0 until 6) {
            val row = root.findViewById<View>(resources("row_$r"))
            assertEquals("row $r", if (r < rows) View.VISIBLE else View.GONE, row.visibility)
        }
        val grid = root.findViewById<View>(R.id.grid_zone)
        assertTrue("grid has a top inset", grid.paddingTop > 0)
        assertTrue("grid has side insets", grid.paddingLeft > 0 && grid.paddingRight > 0)
        val header = root.findViewById<View>(R.id.header_zone)
        val density = app.resources.displayMetrics.density
        assertTrue("header sits above grid", header.paddingTop < grid.paddingTop)
        assertTrue("nothing extends past the widget", grid.paddingBottom >= 0 && (330 * density - grid.paddingTop - grid.paddingBottom) > 0)
        assertEquals(View.GONE, root.findViewById<View>(R.id.agenda_zone).visibility)
        assertTrue(root.findViewById<View>(R.id.cell_2_3).hasOnClickListeners())
        assertTrue(root.findViewById<View>(R.id.nav_prev).hasOnClickListeners())
    }

    @Test fun `large widget shows the connect note when no account is linked`() = runBlocking {
        val shadow = shadowOf(AppWidgetManager.getInstance(app))
        val id = shadow.createWidget(LargePaperWidget::class.java, R.layout.widget_loading)
        AppWidgetManager.getInstance(app).updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 420); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 520)
        })
        WidgetUpdater.update(app, intArrayOf(id))
        val root = shadow.getViewFor(id)
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.agenda_zone).visibility)
        assertTrue(root.findViewById<View>(R.id.agenda_0).hasOnClickListeners())
    }

    @Test fun `journal page from a month ago appears as a tappable memory`() = runBlocking {
        val today = java.time.LocalDate.now()
        app.graph.journal.save(
            com.papercalendar.model.JournalEntry(today.minusMonths(1), listOf("Long walk by the river", "", ""), null)
        )
        val shadow = shadowOf(AppWidgetManager.getInstance(app))
        val id = shadow.createWidget(LargePaperWidget::class.java, R.layout.widget_loading)
        AppWidgetManager.getInstance(app).updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 460); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 560)
        })
        WidgetUpdater.update(app, intArrayOf(id))
        val root = shadow.getViewFor(id)
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.memory_zone).visibility)
        assertTrue(root.findViewById<View>(R.id.memory_hit).hasOnClickListeners())
        assertTrue(root.findViewById<View>(R.id.memory_zone).paddingTop > root.findViewById<View>(R.id.grid_zone).paddingTop)
    }

    private fun resources(name: String) = app.resources.getIdentifier(name, "id", app.packageName)
}
