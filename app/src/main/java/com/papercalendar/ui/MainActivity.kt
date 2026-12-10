package com.papercalendar.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.papercalendar.data.settings.SyncProblem
import com.papercalendar.model.*
import com.papercalendar.render.PaperPalette
import com.papercalendar.render.SizeClass
import com.papercalendar.ui.theme.InkRule
import com.papercalendar.ui.theme.Paper
import com.papercalendar.ui.theme.PaperSheet
import com.papercalendar.ui.theme.PaperTheme
import com.papercalendar.widget.MediumPaperWidget
import com.papercalendar.journal.ReminderScheduler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Launched as the widget's configuration screen: placing the widget is always fine.
        val configuringId = intent?.takeIf { it.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE }
            ?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?.takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }
        if (configuringId != null) {
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, configuringId))
        }
        setContent { PaperTheme { SettingsScreen(vm, onDone = if (configuringId != null) ({ finish() }) else null) } }
    }
}

@Composable
private fun SettingsScreen(vm: MainViewModel, onDone: (() -> Unit)?) {
    val style by vm.style.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val calendars by vm.calendars.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val previewSize by vm.previewSize.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val stats by vm.journalStats.collectAsStateWithLifecycle()
    val reminder by vm.reminder.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onCalendarPermission(it) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setReminder(enabled = granted)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.exportPdf(uri)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermission() }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onConsentResult(it.data)
    }
    LaunchedEffect(Unit) {
        vm.consentRequests.collect { pi -> consentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build()) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Paper.Linen)
            .verticalScroll(rememberScrollState())
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text("Paper Calendar", style = Paper.Title.copy(fontSize = 26.sp), modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("a little piece of stationery", style = Paper.Script.copy(fontSize = 26.sp), modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))

        // Live preview – the exact bitmap the widget will show.
        Box(Modifier.fillMaxWidth().height(400.dp), contentAlignment = Alignment.Center) {
            preview?.let {
                Image(it.asImageBitmap(), contentDescription = "Widget preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            SizeClass.entries.forEach { s ->
                InkChip(s.name.lowercase().replaceFirstChar { it.uppercase() }, previewSize == s) { vm.previewSize.value = s }
                Spacer(Modifier.width(8.dp))
            }
        }
        Spacer(Modifier.height(20.dp))

        PaperSheet(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 30.dp)) {
                Section("Journal")
                JournalSummary(stats)
                Spacer(Modifier.height(12.dp))
                Row {
                    InkButton(if (stats.writtenToday) "Open today's page" else "Write today's page") {
                        context.startActivity(
                            Intent(context, DayEventsActivity::class.java)
                                .setData(android.net.Uri.parse("papercalendar://day/${java.time.LocalDate.now()}"))
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    InkButton("Export PDF", quiet = true, enabled = !busy) {
                        exportLauncher.launch("Gratitude journal ${java.time.LocalDate.now()}.pdf")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Toggle("Evening reminder", reminder.enabled) { on ->
                    if (on && !ReminderScheduler.canNotify(context) && android.os.Build.VERSION.SDK_INT >= 33) {
                        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else vm.setReminder(on)
                }
                if (reminder.enabled) {
                    val time = java.time.LocalTime.of(reminder.minuteOfDay / 60, reminder.minuteOfDay % 60)
                    val label = time.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
                    Text(
                        "Remind me at $label  ·  change",
                        style = Paper.Small.copy(color = Paper.Accent),
                        modifier = Modifier.clickable {
                            android.app.TimePickerDialog(
                                context, { _, h, m -> vm.setReminder(true, h * 60 + m) },
                                time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context),
                            ).show()
                        }.padding(vertical = 4.dp),
                    )
                    Text("Skipped on days you've already written.", style = Paper.Small.copy(fontSize = 11.sp))
                }

                Section("Calendar")
                FlowRow {
                    CalendarSource.entries.forEach { src ->
                        InkChip(src.label, account.source == src) { vm.setSource(src) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (account.source == CalendarSource.DEVICE) {
                    if (!account.connected) {
                        Text(
                            "Shows every calendar already on this phone – Google Calendar included. Read-only, no sign-in.",
                            style = Paper.Body,
                        )
                        Spacer(Modifier.height(12.dp))
                        InkButton("Allow calendar access") { calendarPermission.launch(android.Manifest.permission.READ_CALENDAR) }
                    } else {
                        Text(syncStatus(account), style = Paper.Small)
                        Spacer(Modifier.height(10.dp))
                        InkButton("Refresh now") { vm.refresh() }
                    }
                } else if (!account.connected) {
                    Text("Show your real events on the paper. Read-only access – nothing is ever changed.", style = Paper.Body)
                    Spacer(Modifier.height(12.dp))
                    InkButton(if (busy) "Connecting…" else "Connect Google Calendar", enabled = !busy) { vm.connect() }
                } else {
                    Text(account.email ?: "Connected", style = Paper.Body.copy(fontFamily = Paper.LoraMedium))
                    Text(syncStatus(account), style = Paper.Small)
                    Spacer(Modifier.height(12.dp))
                    Row {
                        if (account.problem == SyncProblem.AUTH_REQUIRED) InkButton("Reconnect") { vm.connect() }
                        else InkButton("Refresh now") { vm.refresh() }
                        Spacer(Modifier.width(12.dp))
                        InkButton("Disconnect", quiet = true, enabled = !busy) { vm.disconnect() }
                    }
                }
                if (account.connected && calendars.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("CALENDARS", style = Paper.Label.copy(fontSize = 10.sp))
                    calendars.forEach { cal ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.setCalendarSelected(cal.id, !cal.selected) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            InkCheck(cal.selected, cal.colorHex)
                            Spacer(Modifier.width(12.dp))
                            Text(cal.name, style = Paper.Body)
                        }
                    }
                }
                AnimatedVisibility(message != null) {
                    Text(message.orEmpty(), style = Paper.Small.copy(color = Paper.Accent), modifier = Modifier.padding(top = 10.dp))
                }

                Section("Paper")
                FlowRow {
                    PaperStyle.entries.forEach { p ->
                        Swatch(Color(PaperPalette.of(p).base), p.label, style.paper == p) { vm.updateStyle { it.copy(paper = p) } }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Texture", style = Paper.Small)
                Slider(
                    value = style.textureIntensity, onValueChange = { v -> vm.updateStyle { it.copy(textureIntensity = v) } },
                    colors = SliderDefaults.colors(thumbColor = Paper.Accent, activeTrackColor = Paper.Accent, inactiveTrackColor = Paper.Rule),
                )

                Section("Wax seal")
                FlowRow {
                    SealColor.entries.forEach { s ->
                        val c = PaperPalette.seal(s)?.let { Color(it) } ?: Color.Transparent
                        Swatch(c, s.label, style.seal == s, dashed = s == SealColor.NONE) { vm.updateStyle { it.copy(seal = s) } }
                    }
                }

                Section("Typography")
                Text("Month heading", style = Paper.Small)
                FlowRow(Modifier.padding(top = 6.dp)) {
                    HeadingFont.entries.forEach { f ->
                        FontChip("SEPT", Paper.heading(f), 18, style.headingFont == f) { vm.updateStyle { it.copy(headingFont = f) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Handwritten subtitle", style = Paper.Small)
                FlowRow(Modifier.padding(top = 6.dp)) {
                    ScriptFont.entries.forEach { f ->
                        FontChip("September", Paper.script(f), 24, style.scriptFont == f) { vm.updateStyle { it.copy(scriptFont = f) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Numerals", style = Paper.Small)
                FlowRow(Modifier.padding(top = 6.dp)) {
                    NumeralFont.entries.forEach { f ->
                        FontChip("1 2 3", if (f == NumeralFont.LORA) Paper.Lora else Paper.CormorantSemi, 18, style.numeralFont == f) {
                            vm.updateStyle { it.copy(numeralFont = f) }
                        }
                    }
                }

                Section("Markings")
                Text("Today", style = Paper.Small)
                FlowRow(Modifier.padding(top = 6.dp)) {
                    TodayMarking.entries.forEach { m -> InkChip(m.label, style.todayMarking == m) { vm.updateStyle { it.copy(todayMarking = m) } } }
                }
                Spacer(Modifier.height(10.dp))
                Text("Days with events", style = Paper.Small)
                FlowRow(Modifier.padding(top = 6.dp)) {
                    EventMarker.entries.forEach { m -> InkChip(m.label, style.eventMarker == m) { vm.updateStyle { it.copy(eventMarker = m) } } }
                }

                Section("Details")
                Toggle("Handwritten month", style.showScript) { v -> vm.updateStyle { it.copy(showScript = v) } }
                Toggle("Year", style.showYear) { v -> vm.updateStyle { it.copy(showYear = v) } }
                Toggle("Event marks", style.showEventIndicators) { v -> vm.updateStyle { it.copy(showEventIndicators = v) } }
                Toggle("Upcoming agenda (large size)", style.showAgenda) { v -> vm.updateStyle { it.copy(showAgenda = v) } }
                Toggle("Journal marks on dates", style.showJournalMarks) { v -> vm.updateStyle { it.copy(showJournalMarks = v) } }
                Toggle("\"A month ago\" memories (large size)", style.showMemories) { v -> vm.updateStyle { it.copy(showMemories = v) } }
            }
        }
        Spacer(Modifier.height(20.dp))
        if (onDone != null) {
            InkButton("Place on home screen", modifier = Modifier.align(Alignment.CenterHorizontally)) { onDone() }
        } else {
            val mgr = AppWidgetManager.getInstance(context)
            if (mgr.isRequestPinAppWidgetSupported) {
                InkButton("Add widget to home screen", modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    mgr.requestPinAppWidget(ComponentName(context, MediumPaperWidget::class.java), null, null)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun syncStatus(account: com.papercalendar.data.settings.AccountState): String = when (account.problem) {
    SyncProblem.AUTH_REQUIRED -> "Access expired – please reconnect"
    SyncProblem.PERMISSION_REQUIRED -> "Calendar access was turned off"
    SyncProblem.NETWORK -> "Offline – showing saved events"
    SyncProblem.SERVER -> "Google Calendar had a problem – will retry"
    SyncProblem.NONE -> if (account.lastSyncMillis > 0) "Synced " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(account.lastSyncMillis)) else "Syncing…"
}

@Composable
private fun JournalSummary(stats: com.papercalendar.data.JournalStats) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(stats.streak.toString(), style = Paper.Title.copy(fontSize = 44.sp, lineHeight = 44.sp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(if (stats.streak == 1) "day of gratitude" else "days of gratitude", style = Paper.Script.copy(fontSize = 26.sp))
            Text(
                when {
                    stats.total == 0 -> "Tap a date on the widget to start."
                    !stats.writtenToday && stats.streak > 0 -> "Write today to keep it going · ${stats.total} pages"
                    else -> "${stats.total} pages written"
                },
                style = Paper.Small,
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(22.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = Paper.Label)
        Spacer(Modifier.width(10.dp))
        InkRule(Modifier.weight(1f).height(8.dp))
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun InkButton(text: String, modifier: Modifier = Modifier, quiet: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(2.dp))
            .border(BorderStroke(1.dp, if (quiet) Paper.Rule else Paper.Accent), RoundedCornerShape(2.dp))
            .background(if (quiet) Color.Transparent else Paper.Accent.copy(alpha = 0.08f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text.uppercase(), style = Paper.Label.copy(fontSize = 11.sp, color = if (quiet) Paper.Faint else Paper.Accent))
    }
}

@Composable
private fun InkChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 8.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(2.dp))
            .border(1.dp, if (selected) Paper.Accent else Paper.Rule, RoundedCornerShape(2.dp))
            .background(if (selected) Paper.Accent.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(text, style = Paper.Small.copy(color = if (selected) Paper.Ink else Paper.Faint, fontSize = 13.sp))
    }
}

@Composable
private fun FontChip(sample: String, family: androidx.compose.ui.text.font.FontFamily, size: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 8.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(2.dp))
            .border(1.dp, if (selected) Paper.Accent else Paper.Rule, RoundedCornerShape(2.dp))
            .background(if (selected) Paper.Accent.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(sample, style = TextStyle(fontFamily = family, fontSize = size.sp, color = if (selected) Paper.Ink else Paper.Faint))
    }
}

@Composable
private fun Swatch(color: Color, label: String, selected: Boolean, dashed: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(64.dp).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .border(if (selected) 2.dp else 1.dp, if (selected) Paper.Accent else Paper.Rule, CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .background(color),
            contentAlignment = Alignment.Center,
        ) {
            if (dashed) Text("—", style = Paper.Small)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = Paper.Small.copy(fontSize = 10.sp, color = if (selected) Paper.Ink else Paper.Faint), textAlign = TextAlign.Center)
    }
}

@Composable
private fun InkCheck(checked: Boolean, colorHex: String?) {
    val c = runCatching { Color(android.graphics.Color.parseColor(colorHex)) }.getOrDefault(Paper.Accent)
    Box(
        Modifier.size(18.dp).border(1.dp, c, RoundedCornerShape(2.dp)).padding(3.dp).background(if (checked) c else Color.Transparent),
    )
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Paper.Body, modifier = Modifier.weight(1f))
        Switch(
            checked = value, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Paper.Core, checkedTrackColor = Paper.Accent,
                uncheckedThumbColor = Paper.Accent, uncheckedTrackColor = Paper.Ivory, uncheckedBorderColor = Paper.Rule,
            ),
        )
    }
}
