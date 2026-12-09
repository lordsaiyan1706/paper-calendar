package com.papercalendar

import android.app.Application
import android.content.Context
import com.papercalendar.data.EventRepository
import com.papercalendar.data.db.AppDatabase
import com.papercalendar.data.google.CalendarApi
import com.papercalendar.data.google.GoogleAuth
import com.papercalendar.data.settings.SettingsRepository
import com.papercalendar.render.PaperRenderer
import com.papercalendar.sync.SyncWorker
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
    val events = EventRepository(db, api, auth, settings)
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
            if (graph.settings.currentAccount().connected) SyncWorker.schedulePeriodic(this@PaperCalendarApp)
        }
    }
}

val Context.graph: AppGraph get() = (applicationContext as PaperCalendarApp).graph
