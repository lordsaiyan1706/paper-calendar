package com.papercalendar.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.papercalendar.graph
import com.papercalendar.model.CalendarEvent
import com.papercalendar.model.WidgetStyle
import com.papercalendar.sync.SyncWorker
import com.papercalendar.ui.theme.InkRule
import com.papercalendar.ui.theme.Paper
import com.papercalendar.ui.theme.PaperSheet
import com.papercalendar.ui.theme.PaperTheme
import com.papercalendar.widget.CalendarIntents
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The note card that appears when a date on the widget is tapped. */
class DayEventsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val date = intent?.data?.lastPathSegment?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        val events = mutableStateOf<List<CalendarEvent>?>(null)
        val style = mutableStateOf(WidgetStyle())
        lifecycleScope.launch {
            style.value = graph.settings.currentStyle()
            events.value = graph.events.eventsOn(date)
        }
        setContent {
            PaperTheme {
                DaySheet(
                    date = date, events = events.value, style = style.value,
                    onDismiss = { finish() },
                    onEvent = { startActivity(CalendarIntents.openEvent(this, it)); finish() },
                    onOpenDay = { startActivity(CalendarIntents.openDate(this, date)); finish() },
                    onNew = { startActivity(CalendarIntents.newEvent(this, date)); finish() },
                    onRefresh = { SyncWorker.syncNow(this, java.time.YearMonth.from(date)) },
                )
            }
        }
    }
}

@Composable
private fun DaySheet(
    date: LocalDate, events: List<CalendarEvent>?, style: WidgetStyle,
    onDismiss: () -> Unit, onEvent: (CalendarEvent) -> Unit, onOpenDay: () -> Unit, onNew: () -> Unit, onRefresh: () -> Unit,
) {
    val locale = Locale.getDefault()
    val zone = ZoneId.systemDefault()
    val timeFmt = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)) "HH:mm" else "h:mm a")
    val none = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().clickable(none, null, onClick = onDismiss).systemBarsPadding().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        PaperSheet(Modifier.widthIn(max = 420.dp).fillMaxWidth().clickable(none, null) {}) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 34.dp)) {
                Text(
                    date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale),
                    style = Paper.Script.copy(fontFamily = Paper.script(style.scriptFont), fontSize = 32.sp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Text(
                    "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).uppercase(locale)}",
                    style = Paper.Title.copy(fontFamily = Paper.heading(style.headingFont), fontSize = 26.sp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(14.dp))
                InkRule(Modifier.fillMaxWidth().height(8.dp))
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    when {
                        events == null -> Spacer(Modifier.height(40.dp))
                        events.isEmpty() -> Text(
                            "Nothing planned",
                            style = Paper.Script.copy(fontFamily = Paper.script(style.scriptFont), fontSize = 28.sp, color = Paper.Accent.copy(alpha = 0.8f)),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp).wrapContentWidth(),
                        )
                        else -> events.forEach { e ->
                            Row(Modifier.fillMaxWidth().clickable { onEvent(e) }.padding(vertical = 10.dp)) {
                                Text(
                                    if (e.allDay) "ALL DAY" else e.start.atZone(zone).format(timeFmt).uppercase(locale),
                                    style = Paper.Label.copy(fontSize = 10.sp, letterSpacing = 1.2.sp),
                                    modifier = Modifier.width(74.dp).padding(top = 4.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(e.title, style = Paper.Body.copy(fontSize = 16.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val sub = listOfNotNull(
                                        if (!e.allDay) "until " + e.end.atZone(zone).format(timeFmt) else null,
                                        e.location?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (sub.isNotEmpty()) Text(sub, style = Paper.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextAction("Open calendar", onOpenDay)
                    TextAction("New event", onNew)
                    TextAction("Refresh", onRefresh)
                }
            }
        }
    }
}

@Composable
private fun TextAction(text: String, onClick: () -> Unit) {
    Text(
        text.uppercase(), style = Paper.Label.copy(fontSize = 10.sp),
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
    )
}
