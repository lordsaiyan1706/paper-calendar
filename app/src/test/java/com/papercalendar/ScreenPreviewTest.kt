package com.papercalendar

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.papercalendar.ui.DayEventsActivity
import com.papercalendar.ui.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Screenshots of the companion app screens for design review (app/build/previews). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1400dp-xxhdpi")
class ScreenPreviewTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun save(name: String) {
        // Let the debounced preview render on Dispatchers.Default and post back to the main looper.
        repeat(20) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
            Thread.sleep(150)
        }
        compose.waitForIdle()
        val bmp = drawView(compose.activity.window.decorView)
        File("build/previews").mkdirs()
        File("build/previews/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun settings() = save("screen-settings")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xxhdpi")
class DaySheetPreviewTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    @Test fun daySheet() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val day = java.time.LocalDate.now()
        kotlinx.coroutines.runBlocking {
            (ctx as PaperCalendarApp).graph.journal.save(
                com.papercalendar.model.JournalEntry(day, listOf("Morning chai on the porch", "Call with Maa", ""), com.papercalendar.model.Mood.CONTENT)
            )
        }
        ActivityScenario.launch<DayEventsActivity>(
            Intent(ctx, DayEventsActivity::class.java).setData(Uri.parse("papercalendar://day/$day"))
        ).use {
            repeat(10) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
                Thread.sleep(100)
            }
            compose.waitForIdle()
            var bmp: Bitmap? = null
            it.onActivity { a -> bmp = drawView(a.window.decorView) }
            File("build/previews/screen-day.png").outputStream().use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}

internal fun drawView(v: android.view.View): Bitmap {
    val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(android.graphics.Color.rgb(0x7A, 0x74, 0x6C)) // stand-in home screen behind translucent sheets
    v.draw(c)
    return bmp
}
