package com.papercalendar.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.papercalendar.PaperCalendarApp
import com.papercalendar.data.JournalStats
import com.papercalendar.graph
import com.papercalendar.model.CalendarEvent
import com.papercalendar.model.CalendarSource
import com.papercalendar.model.JournalEntry
import com.papercalendar.model.Mood
import com.papercalendar.model.WidgetStyle
import com.papercalendar.render.MoodSeals
import com.papercalendar.sync.SyncWorker
import com.papercalendar.ui.theme.InkRule
import com.papercalendar.ui.theme.Paper
import com.papercalendar.ui.theme.PaperSheet
import com.papercalendar.ui.theme.PaperTheme
import com.papercalendar.widget.CalendarIntents
import com.papercalendar.widget.WidgetUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/**
 * The journal page that opens when a date on the widget is tapped: gratitude and a mood stamp
 * on top, that day's events below. Writing saves automatically and stays on the device.
 */
class DayEventsActivity : ComponentActivity() {
    private lateinit var date: LocalDate
    private val entry = mutableStateOf<JournalEntry?>(null)
    private var dirty = false
    private var saveJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        date = intent?.data?.lastPathSegment?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        val events = mutableStateOf<List<CalendarEvent>?>(null)
        val style = mutableStateOf(WidgetStyle())
        val calendarReady = mutableStateOf(true)
        lifecycleScope.launch {
            style.value = graph.settings.currentStyle()
            val account = graph.settings.currentAccount()
            calendarReady.value = if (account.source == CalendarSource.DEVICE) graph.device.hasPermission() else account.connected
            entry.value = graph.journal.get(date)
            events.value = graph.events.eventsOn(date)
        }
        setContent {
            val stats by graph.journal.stats().collectAsState(initial = JournalStats(0, 0, false))
            PaperTheme {
                DayPage(
                    date = date, entry = entry.value, events = events.value, style = style.value, stats = stats,
                    calendarReady = calendarReady.value,
                    onEdit = ::edit,
                    onDismiss = { finish() },
                    onEvent = { startActivity(CalendarIntents.openEvent(this, it)); finish() },
                    onOpenDay = { startActivity(CalendarIntents.openDate(this, date)); finish() },
                    onNew = { startActivity(CalendarIntents.newEvent(this, date)); finish() },
                )
            }
        }
    }

    private fun edit(updated: JournalEntry) {
        entry.value = updated
        dirty = true
        saveJob?.cancel()
        saveJob = lifecycleScope.launch { delay(700); persist() }
    }

    private suspend fun persist() {
        val e = entry.value ?: return
        if (!dirty) return
        dirty = false
        graph.journal.save(e)
        WidgetUpdater.updateAll(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        // Finish saving even though this screen is going away.
        if (dirty) (application as PaperCalendarApp).appScope.launch { persist() }
    }
}

@Composable
private fun DayPage(
    date: LocalDate, entry: JournalEntry?, events: List<CalendarEvent>?, style: WidgetStyle, stats: JournalStats,
    calendarReady: Boolean,
    onEdit: (JournalEntry) -> Unit, onDismiss: () -> Unit, onEvent: (CalendarEvent) -> Unit,
    onOpenDay: () -> Unit, onNew: () -> Unit,
) {
    val locale = Locale.getDefault()
    val zone = ZoneId.systemDefault()
    val timeFmt = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a")
    val none = remember { MutableInteractionSource() }
    val today = LocalDate.now()
    val future = date.isAfter(today)

    Box(
        Modifier.fillMaxSize().clickable(none, null, onClick = onDismiss).systemBarsPadding().imePadding().padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        PaperSheet(Modifier.widthIn(max = 440.dp).fillMaxWidth().clickable(none, null) {}) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 34.dp),
            ) {
                Text(
                    date.dayOfWeek.getDisplayName(JTextStyle.FULL_STANDALONE, locale),
                    style = Paper.Script.copy(fontFamily = Paper.script(style.scriptFont), fontSize = 32.sp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Text(
                    "${date.dayOfMonth} ${date.month.getDisplayName(JTextStyle.FULL_STANDALONE, locale).uppercase(locale)}",
                    style = Paper.Title.copy(fontFamily = Paper.heading(style.headingFont), fontSize = 26.sp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                if (date == today && stats.streak > 1) {
                    Text(
                        "✦ ${stats.streak}-day gratitude streak",
                        style = Paper.Small.copy(color = Paper.Accent, fontSize = 11.sp),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                    )
                }

                SectionLabel("Gratitude")
                when {
                    entry == null -> Spacer(Modifier.height(60.dp))
                    future -> Text(
                        "Come back on the day to write here",
                        style = TextStyle(fontFamily = Paper.Hand, fontSize = 20.sp, color = Paper.Faint),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).wrapContentWidth(),
                    )
                    else -> {
                        JournalEntry.PROMPTS.forEachIndexed { i, prompt ->
                            GratitudeLine(
                                number = i + 1, prompt = prompt, value = entry.gratitude.getOrElse(i) { "" },
                                onChange = { v -> onEdit(entry.copy(gratitude = entry.gratitude.toMutableList().also { it[i] = v })) },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("HOW DID TODAY FEEL?", style = Paper.Label.copy(fontSize = 9.sp, letterSpacing = 1.8.sp))
                        Spacer(Modifier.height(6.dp))
                        MoodPicker(entry.mood) { m -> onEdit(entry.copy(mood = if (entry.mood == m) null else m)) }
                    }
                }

                SectionLabel("Events")
                when {
                    !calendarReady -> Text("Connect a calendar in the app to see events here.", style = Paper.Small)
                    events == null -> Spacer(Modifier.height(24.dp))
                    events.isEmpty() -> Text(
                        "Nothing planned",
                        style = Paper.Script.copy(fontFamily = Paper.script(style.scriptFont), fontSize = 26.sp, color = Paper.Accent.copy(alpha = 0.8f)),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).wrapContentWidth(),
                    )
                    else -> events.forEach { e ->
                        Row(Modifier.fillMaxWidth().clickable { onEvent(e) }.padding(vertical = 9.dp)) {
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
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextAction("Open calendar", onOpenDay)
                    TextAction("New event", onNew)
                    TextAction("Done", onDismiss)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = Paper.Label.copy(fontSize = 10.sp))
        Spacer(Modifier.width(10.dp))
        InkRule(Modifier.weight(1f).height(8.dp))
    }
    Spacer(Modifier.height(4.dp))
}

/** One ruled line of the gratitude list, written in a handwriting font. */
@Composable
private fun GratitudeLine(number: Int, prompt: String, value: String, onChange: (String) -> Unit) {
    val hand = TextStyle(fontFamily = Paper.Hand, fontSize = 21.sp, color = Paper.Ink, lineHeight = 28.sp)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Top) {
        Text("$number.", style = hand.copy(color = Paper.Accent), modifier = Modifier.width(24.dp))
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.replace('\n', ' ')) },
            textStyle = hand,
            cursorBrush = SolidColor(Paper.Accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = 3,
            modifier = Modifier.weight(1f).drawBehind {
                // Ruled line under the writing, like a notebook.
                val y = size.height - 2.dp.toPx()
                drawLine(Paper.Rule, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
            },
            decorationBox = { inner ->
                Box(Modifier.padding(bottom = 4.dp)) {
                    if (value.isEmpty()) Text(prompt, style = hand.copy(color = Paper.Faint.copy(alpha = 0.4f)))
                    inner()
                }
            },
        )
    }
}

@Composable
private fun MoodPicker(selected: Mood?, onPick: (Mood) -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = with(density) { 46.dp.roundToPx() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Mood.entries.forEach { m ->
            val bmp = remember(m, px) { MoodSeals.bitmap(m, px).asImageBitmap() }
            val on = selected == m
            Column(
                Modifier.clickable { onPick(m) }.padding(2.dp).alpha(if (selected == null || on) 1f else 0.38f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(bmp, contentDescription = m.label, modifier = Modifier.size(if (on) 50.dp else 44.dp))
                Text(m.label, style = TextStyle(fontFamily = Paper.Hand, fontSize = 15.sp, color = if (on) Paper.Ink else Paper.Faint))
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
