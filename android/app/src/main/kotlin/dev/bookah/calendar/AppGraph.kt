package dev.bookah.calendar

import dev.bookah.calendar.data.CalendarStore
import dev.bookah.calendar.data.Expander
import dev.bookah.calendar.data.FeedStore
import dev.bookah.calendar.data.FeedSync
import dev.bookah.calendar.data.Http
import dev.bookah.calendar.data.SessionStore
import dev.bookah.calendar.data.SyncEngine
import dev.bookah.calendar.data.Vault
import dev.bookah.calendar.data.VaultSessionStore
import kotlinx.coroutines.sync.withLock
import java.io.File

/** The few long-lived objects of the app, created once. */
class AppGraph(val host: Host, val store: CalendarStore, val vault: Vault, val prefs: PrefsStore, files: File) {
    val sessions: SessionStore = VaultSessionStore(vault)
    val http = Http.newClient()

    /** How the app talks to the server. Debug builds can swap in an in-memory fake for emulator tests; release builds never do. */
    @Volatile var apiFactory: (dev.bookah.calendar.data.Session) -> dev.bookah.calendar.data.CalDavApi = { dev.bookah.calendar.data.CalDavClient(http, it) }
    val expander = Expander()
    /** Reads the tasks of task lists for display only (they never reach the reminders below: only BookahTasks rings for tasks). */
    val taskReader = dev.bookah.calendar.data.TaskReader()
    val sync = SyncEngine(store)
    /** One feed change or sync at a time, whether it comes from the screen or from the background worker. */
    val feedLock = kotlinx.coroutines.sync.Mutex()

    /** One Nextcloud sync at a time, from the screen or from the background worker. */
    val syncLock = kotlinx.coroutines.sync.Mutex()
    val feeds = FeedStore(vault)
    val weatherApi = dev.bookah.calendar.data.WeatherApi(http)
    val weather = WeatherRepo(vault, File(files, "weather.json"))
    val feedSync = FeedSync(store, http)

    /**
     * Plans the phone's reminder alarms from the events on the phone (visible calendars only; a Google copy that Nextcloud already has is not
     * counted twice): the next 14 days, the nearest ones. Called after every change of the events and after a restart of the phone.
     */
    suspend fun rescheduleReminders() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val now = System.currentTimeMillis()
        val cals = store.calendars()
        val (usable, _) = dropGoogleDuplicates(store.allObjects(), cals)
        // shown calendars that hold events; task-only lists are left out entirely: only BookahTasks rings for tasks
        val sources = eventSources(usable, cals)
        val instances = expander.expand(sources, now - 86_400_000L, now + (AlarmPlanner.HORIZON_DAYS + 1) * 86_400_000L)
        host.scheduleReminders(AlarmPlanner.plan(instances, now, java.time.ZoneId.systemDefault()))
    }

    /** One quiet refresh while no screen asks for it: Nextcloud, the reminders, then the feeds. Nothing when nobody is signed in. */
    suspend fun backgroundRefresh() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (sessions.load() == null) return@withContext
        // read again under the lock: a sign-out may have finished while this run waited, and must not be undone by it
        syncLock.withLock { sessions.load()?.let { sync.sync(apiFactory(it)) } }
        rescheduleReminders()      // the events may have changed while the app was closed
        feedLock.withLock {
            val list = feeds.load()
            if (list.isNotEmpty()) feedSync.sync(list)
        }
    }

    companion object {
        /** When the screen started to be created; a background run that started the process earlier does not count. */
        @Volatile var screenCreatedAt: Long = monotonicMs()
    }
}
