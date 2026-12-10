# Architecture

Paper Calendar is a single Android app module (`app/`) with three faces:

- **The home-screen widget:** a paper calendar drawn as one image, with invisible tap areas on top.
- **The journal day page:** opens when a date is tapped.
- **The companion app:** settings, live preview, journal tools.

Everything runs on the phone. The only network traffic is the optional Google account sync.

Diagrams are written in [Mermaid](https://mermaid.js.org/) so GitHub draws them and they can be
edited as text. Class names match the code in `app/src/main/java/com/papercalendar/`.

---

## 1. System overview

(Also saved as an image: [`images/architecture-overview.png`](images/architecture-overview.png).)

```mermaid
flowchart TB
    subgraph Phone["📱 Android phone"]
        Launcher["Home-screen launcher<br/>(hosts the widget)"]

        subgraph App["Paper Calendar app (com.papercalendar)"]
            direction TB

            subgraph UI["ui/ – Jetpack Compose"]
                Main["MainActivity + MainViewModel<br/>settings · live preview · journal tools"]
                Day["DayEventsActivity<br/>journal day page"]
            end

            subgraph Widget["widget/ – AppWidget + RemoteViews"]
                Providers["Small / Medium / LargePaperWidget<br/>(PaperCalendarWidget)"]
                Updater["WidgetUpdater<br/>size → render → RemoteViews"]
                Content["WidgetContent<br/>event counts · agenda · journal marks · memory"]
                Intents["CalendarIntents<br/>deep links"]
                Midnight["MidnightAlarm<br/>DayChangeReceiver"]
            end

            subgraph Render["render/ – Canvas drawing"]
                Renderer["PaperRenderer<br/>layout + HitLayout"]
                Parts["PaperSurface · WaxSeal · InkMarks<br/>MoodSeals · PaperPalette · PaperFonts"]
                Grid["calendar/MonthGrid"]
            end

            subgraph Journal["journal/"]
                Reminder["ReminderScheduler<br/>ReminderReceiver"]
                Pdf["JournalPdf"]
            end

            subgraph Data["data/ – repositories"]
                Settings["SettingsRepository<br/>(DataStore)"]
                Events["EventRepository"]
                JournalRepo["JournalRepository<br/>streaks · memories"]
                DeviceSrc["DeviceCalendarSource"]
                GoogleSrc["GoogleAuth + CalendarApi"]
                DB[("Room: AppDatabase<br/>calendars · events · journal")]
            end

            Sync["sync/SyncWorker<br/>(WorkManager)"]
        end

        CalProvider[("Android calendar provider<br/>CalendarContract")]
        GCalApp["Google Calendar app"]
        Notif["Notifications"]
    end

    subgraph Cloud["☁️ Google (optional)"]
        GIS["Google Identity Services"]
        GAPI["Calendar API v3"]
    end

    Launcher <-->|"RemoteViews / taps"| Providers
    Providers --> Updater
    Updater --> Content --> Events & JournalRepo
    Updater --> Renderer --> Parts
    Renderer --> Grid
    Midnight --> Updater

    Main --> Settings & Events & JournalRepo & Pdf & Reminder
    Main -.->|"live preview"| Renderer
    Day --> JournalRepo & Events
    Day -->|"open event / day"| Intents --> GCalApp

    Sync --> Events
    Sync --> Updater
    Events --> DeviceSrc --> CalProvider
    Events --> GoogleSrc --> GIS & GAPI
    Events & JournalRepo --> DB
    Reminder --> Notif
```

**Composition root:** `AppGraph` (in `PaperCalendarApp.kt`) creates every repository once. There
is no DI framework; activities, receivers and workers reach the graph through `context.graph`.

---

## 2. How the widget is drawn

Widgets are `RemoteViews` inflated by the launcher, so they can't use custom fonts reliably,
textures, torn paths or blur. The app therefore draws the whole sheet as **one bitmap** in its
own process and lays **transparent tap areas** over it. The renderer reports exactly where it
printed everything (`HitLayout`), and those rectangles become paddings on the tap-area containers.

```mermaid
sequenceDiagram
    autonumber
    participant L as Launcher
    participant P as PaperCalendarWidget
    participant U as WidgetUpdater
    participant S as SettingsRepository
    participant C as WidgetContent
    participant R as PaperRenderer

    L->>P: onUpdate / onAppWidgetOptionsChanged
    P->>U: update(ids)   (goAsync + coroutine)
    U->>S: style, account, month shown by this widget
    U->>U: real size in dp (OPTION_APPWIDGET_SIZES or min/max)
    U->>C: load(month, today)
    C-->>U: event counts, agenda, journal marks, memory
    U->>R: render(RenderSpec)
    Note over R: paper + tear + grain (PaperSurface)<br/>heading + script + grid (MonthGrid)<br/>ink marks, mood drops, wax seal<br/>bitmap ≤ 1.3 MP
    R-->>U: bitmap + HitLayout (header, grid, agenda, note, memory)
    U->>U: RemoteViews: image + paddings + PendingIntents per date
    U->>L: updateAppWidget(id, views)
```

```mermaid
flowchart LR
    subgraph RV["widget_paper.xml (one FrameLayout)"]
        direction TB
        IMG["ImageView: the paper bitmap"]
        H["header_zone: ‹ prev | title | next ›"]
        G["grid_zone: 6 × 7 date cells<br/>(extra rows hidden)"]
        A["agenda_zone: up to 6 rows,<br/>or the 'connect' note"]
        M["memory_zone: 'A month ago…'"]
    end
    HL["HitLayout rectangles<br/>(from PaperRenderer)"] -->|setViewPadding| H & G & A & M
```

What each tap does:

| Tap | Action |
|---|---|
| A date cell | Opens `DayEventsActivity` (the journal page) for that date |
| `‹` / `›` | Broadcasts `ACTION_NAVIGATE` and redraws the previous or next month |
| Heading (when not on this month) | Returns to this month |
| An agenda row | Opens the event in Google Calendar |
| The memory line | Reopens that past journal page |
| Anywhere else on the paper | Opens Google Calendar on the date shown |

---

## 3. Calendar data and sync

There are two interchangeable event sources. Both fill the same Room tables, so the widget and
the day page never need to know which one is active.

```mermaid
flowchart LR
    subgraph Triggers
        T1["Periodic: every 3 h"]
        T2["Calendar change on phone<br/>(content-URI trigger)"]
        T3["Refresh button / connect /<br/>month outside the cache"]
    end
    T1 & T2 & T3 --> W["SyncWorker"]
    W --> E["EventRepository.sync()"]
    E -->|"source = Phone (default)"| D["DeviceCalendarSource<br/>READ_CALENDAR · Instances query"]
    E -->|"source = Google (optional)"| G["GoogleAuth.authorize()<br/>→ CalendarApi (OkHttp)"]
    D --> DB[("calendars + events<br/>last month … +3 months")]
    G --> DB
    E --> ST["SettingsRepository<br/>last sync · problem state"]
    W --> WU["WidgetUpdater.updateAll()"]
```

How failures are handled (recorded as `SyncProblem`):

| Problem | What the user sees | Recovery |
|---|---|---|
| `PERMISSION_REQUIRED` | "Allow calendar access" | Granting the permission in the app or in system settings |
| `AUTH_REQUIRED` (Google) | "Tap to reconnect" | Reconnecting through the Google consent flow |
| `NETWORK` / `SERVER` | Cached events keep showing | WorkManager retries |

---

## 4. Journal

Journal pages are stored only in the `journal` table (Room) and never leave the phone.

```mermaid
flowchart TB
    Tap["Tap a date on the widget"] --> Page["DayEventsActivity"]
    Page -->|"typing (saved 0.7 s after a pause, and on close)"| JR["JournalRepository.save()"]
    JR --> T[("journal table<br/>3 gratitude lines + mood")]
    JR --> WU["WidgetUpdater.updateAll()"]
    WU --> Marks["ink star / mood wax drop on that date"]

    T --> Stats["stats(): streak · total · written today"]
    T --> Mem["memory(): a year / month / week ago"]
    Stats --> MainUI["App: '12 days of gratitude'"]
    Mem --> Large["Large widget: 'A month ago …'"]

    Alarm["AlarmManager window at the chosen time"] --> RR["ReminderReceiver"]
    RR -->|"only if today is still empty"| N["Notification: 'What went well today?'"]
    N --> Page

    Export["App: Export PDF"] --> PDF["JournalPdf.draw() → PageSink"]
    PDF -->|"on the phone"| File["PdfDocument → file the user picks"]
    PDF -->|"in tests"| PNG["bitmaps → build/previews"]
```

---

## 5. Data stores

```mermaid
erDiagram
    CALENDARS ||--o{ EVENTS : contains
    CALENDARS {
        string id PK "device:<id> or Google id"
        string name
        string colorHex
        bool selected "feeds the widget"
        bool primary
    }
    EVENTS {
        string key PK "calendar/event(@begin)"
        string eventId
        string calendarId FK
        string title
        long startMillis
        long endMillis
        bool allDay
        long startEpochDay "all-day only"
        long endEpochDayInclusive "all-day only"
        string htmlLink "Google link or content:// uri"
    }
    JOURNAL {
        long epochDay PK
        string gratitude1
        string gratitude2
        string gratitude3
        string mood "Mood enum or null"
        long updatedAt
    }
```

What lives where:

- **Room `paper_calendar.db`:** schema version 2; v1 → v2 is an automatic migration, and the
  schemas are kept in `app/schemas/`.
- **DataStore `paper_calendar` (settings):**
  - appearance (`WidgetStyle`)
  - calendar source and account state
  - sync status
  - reminder time
  - the month each widget is showing, which resets when the day changes

---

## 6. Background work and system hooks

| Mechanism | Where | Purpose |
|---|---|---|
| `SyncWorker` periodic (3 h) | `sync/` | Keeps the event cache fresh |
| `SyncWorker` content-URI trigger | `sync/` | Re-syncs within seconds of a change in the phone's calendar |
| `MidnightAlarm` (inexact) | `widget/` | Moves the "today" mark after midnight |
| `DayChangeReceiver` | `widget/` | Handles time, time-zone, locale and boot events: redraws widgets and re-arms alarms |
| `ReminderScheduler` (`setWindow`) | `journal/` | Evening journal nudge, no exact-alarm permission needed |

---

## 7. Testing

| Test | Covers |
|---|---|
| `MonthGridTest` | Monday-first layout, 4–6 rows, leap years, every month 2000–2099 |
| `EventDaysTest` | Overnight, midnight-ending and multi-day events |
| `JournalStatsTest` | Streak rules |
| `WidgetUpdateTest` (Robolectric) | A real widget update: visible rows, tap-area insets, click targets, memory zone |
| `RenderPreviewTest` / `ScreenPreviewTest` / `JournalPdfTest` | Real renders of widgets, screens and PDF pages into `app/build/previews/` for design review |

---

## 8. Porting notes (iPhone)

An iPhone version would keep the same shape:

| Android piece | iPhone counterpart |
|---|---|
| `PaperRenderer` (one image + tap areas) | Core Graphics image + WidgetKit `Link`s |
| `DeviceCalendarSource` | EventKit |
| Room | SwiftData in an App Group shared with the widget |
| `SyncWorker` / alarms | WidgetKit timelines and local notifications |
| `JournalPdf` | `UIGraphicsPDFRenderer` |

The drawing maths (layout, torn edge, wax seal paths, noise) ports almost line for line.
