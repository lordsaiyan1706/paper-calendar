package com.papercalendar

import android.app.Application
import android.content.Context
import com.papercalendar.data.DeviceCalendarSource
import com.papercalendar.data.EventRepository
import com.papercalendar.data.JournalRepository
import com.papercalendar.data.db.AppDatabase
import com.papercalendar.data.google.CalendarApi
import com.papercalendar.data.google.GoogleAuth
import com.papercalendar.data.settings.SettingsRepository
import com.papercalendar.render.PaperRenderer
import com.papercalendar.sync.SyncWorker
import com.papercalendar.journal.ReminderScheduler
import com.papercalendar.model.CalendarSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Hand-rolled dependency graph – the app is small enough not to need a DI framework. */
class AppGraph(context: Context) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val settings = SettingsRepository(context)
    val db: AppDatabase = AppDatabase.create(context)
    val auth = GoogleAuth(context, http)
    val api = CalendarApi(http)
    val device = DeviceCalendarSource(context)
    val events = EventRepository(db, device, api, auth, settings)
    val journal = JournalRepository(db.journal())
    val renderer = PaperRenderer(context)
}

class PaperCalendarApp : Application() {
    lateinit var graph: AppGraph
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        appScope.launch {
            val account = graph.settings.currentAccount()
            val phoneReady = account.source == CalendarSource.DEVICE && graph.device.hasPermission()
            if (phoneReady || (account.source == CalendarSource.GOOGLE && account.connected)) {
                SyncWorker.schedulePeriodic(this@PaperCalendarApp)
            }
            if (phoneReady) SyncWorker.watchPhoneCalendars(this@PaperCalendarApp)
            ReminderScheduler.schedule(this@PaperCalendarApp)
        }
    }
}

val Context.graph: AppGraph get() = (applicationContext as PaperCalendarApp).graph
