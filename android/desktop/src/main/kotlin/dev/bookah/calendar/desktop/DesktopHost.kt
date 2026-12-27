package dev.bookah.calendar.desktop

import androidx.compose.runtime.mutableStateListOf
import dev.bookah.calendar.AppGraph
import dev.bookah.calendar.CrashLog
import dev.bookah.calendar.Host
import dev.bookah.calendar.R
import dev.bookah.calendar.Reminder
import dev.bookah.calendar.platform.DesktopTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File
import java.net.URI

/** Which reminders wait and which are due. Kept apart from the clock and the screen so that it can be tested. */
class ReminderQueue(startedAt: Long) {
    private var waiting = emptyList<Reminder>()
    private val done = HashMap<String, Long>()      // key to the moment it rang for
    private var last = startedAt

    /** A new plan holds only later reminders, so one that came due since the last look and has not rung yet stays. */
    @Synchronized fun plan(new: List<Reminder>) {
        val keys = new.map { it.key }.toSet()
        waiting = new + waiting.filter { it.key !in keys && (it.triggerAtMs <= last + LATE || it.key.endsWith(SNOOZED)) }
    }

    @Synchronized fun snooze(r: Reminder, until: Long) { waiting = waiting + r.copy(key = r.key.removeSuffix(SNOOZED) + SNOOZED, triggerAtMs = until) }
    @Synchronized fun clear() { waiting = emptyList() }

    /** What rings now. After the PC slept, one whose event is already over stays silent. */
    @Synchronized fun due(now: Long): List<Reminder> {
        last = now
        val (ripe, later) = waiting.partition { it.triggerAtMs <= now }
        waiting = later
        return ripe.filter { r -> r.endMs > now && done.put(r.key, r.triggerAtMs) != r.triggerAtMs }
    }

    companion object { const val SNOOZED = "|snooze"; private const val LATE = 60_000L }
}

class DesktopHost(private val dir: File, val pc: PcSettings, private val scope: CoroutineScope) : Host {
    lateinit var graph: AppGraph
    private val queue = ReminderQueue(System.currentTimeMillis())

    /** The reminders on the screen now, newest last. */
    val ringing = mutableStateListOf<Reminder>()

    /** Called after a background refresh, so an open window shows the news. */
    var onRefreshed: () -> Unit = {}

    override val versionName: String get() = System.getProperty("bookah.version") ?: "0.0.0"
    override val releasesRepo: String get() = System.getProperty("bookah.releases").orEmpty()
    override val isDesktop get() = true
    override fun text(id: Int) = DesktopTexts.get(id)

    private var refresh: Job? = null
    override fun startBackgroundRefresh() {
        if (refresh?.isActive == true) return
        refresh = scope.launch(Dispatchers.Default) {
            while (true) {
                delay(15 * 60_000L)
                runCatching { graph.backgroundRefresh() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                scope.launch(Dispatchers.Main) { onRefreshed() }
            }
        }
    }
    override fun stopBackgroundRefresh() { refresh?.cancel(); refresh = null; queue.clear() }

    /** Looks at the wall clock every few seconds: right after the PC wakes up, too. */
    fun startReminders() {
        scope.launch {
            while (true) {
                val due = queue.due(System.currentTimeMillis())
                if (pc.reminders && due.isNotEmpty()) ring(due)
                delay(5_000)
            }
        }
    }

    private fun ring(due: List<Reminder>) {
        for (r in due) { ringing.removeAll { it.key == r.key }; ringing.add(r) }
        java.awt.Toolkit.getDefaultToolkit().beep()
    }

    fun snooze(r: Reminder) { ringing.remove(r); queue.snooze(r, System.currentTimeMillis() + 10 * 60_000L) }

    override fun scheduleReminders(plan: List<Reminder>) = queue.plan(plan)
    override fun remindersAllowed() = pc.reminders
    override fun showTestReminder() {
        val now = System.currentTimeMillis()
        ring(listOf(Reminder("test", now, text(R.string.reminders_test_title), now + 3_600_000L, now + 7_200_000L, false, null)))
    }

    // only web addresses: anything else in an event's text (a file, a program) is not opened
    override fun openLink(url: String) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        if (uri.scheme?.lowercase() !in setOf("https", "http")) return
        runCatching { Desktop.getDesktop().browse(uri) }
    }

    /** BookahTasks for Windows registers its own address when it is installed; Windows then starts it. */
    override fun openTask(uid: String, listHref: String?): Boolean {
        if (!runCatching { com.sun.jna.platform.win32.Advapi32Util.registryKeyExists(com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER, "Software\\Classes\\bookahtasks") }.getOrDefault(false)) return false
        fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return runCatching { Desktop.getDesktop().browse(URI("bookahtasks://task?uid=" + enc(uid) + (listHref?.let { "&list=" + enc(it) } ?: ""))) }.isSuccess
    }

    override fun licences() = DesktopHost::class.java.getResourceAsStream("/res/raw/licenses.txt")!!.bufferedReader().use { it.readText() }
    override fun crashLog() = CrashLog.read(CrashLog.file(dir))
    override fun clearCrashLog() = CrashLog.clear(CrashLog.file(dir))
}
