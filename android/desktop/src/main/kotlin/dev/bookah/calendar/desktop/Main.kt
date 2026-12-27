package dev.bookah.calendar.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.bookah.calendar.*
import dev.bookah.calendar.data.Http
import dev.bookah.calendar.debug.FakeServer
import dev.bookah.calendar.debug.seedSampleData
import dev.bookah.calendar.platform.Back
import dev.bookah.calendar.platform.stringResource
import dev.bookah.calendar.ui.AppRoot
import dev.bookah.calendar.ui.BookahTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import org.jetbrains.skia.Image
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Two running copies would write the same files, so a second start only brings the first window to the front. */
private fun onlyOne(dir: File): RandomAccessFile? {
    val f = RandomAccessFile(File(dir, "running.lock"), "rw")
    if (runCatching { f.channel.tryLock() }.getOrNull() != null) return f
    f.close()
    File(dir, "show").writeText("")
    return null
}

/** A second screen may be gone since the last time. */
private fun onScreen(w: List<Int>): Boolean {
    if (w[2] < 200 || w[3] < 150) return false
    val title = java.awt.Rectangle(w[0] + 40, w[1], w[2] - 80, 30)
    return java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { it.defaultConfiguration.bounds.intersection(title).let { r -> r.width > 80 && r.height > 15 } }
}

/** Everything that lives as long as the program. */
class Program(val dir: File, test: Boolean, sample: Boolean, val scope: CoroutineScope) {
    val pc = PcSettings(File(dir, "pc.properties"), real = !test)
    val host = DesktopHost(dir, pc, scope)
    private val store = JdbcCalendarStore(File(dir, "calendar.db"))
    val graph = AppGraph(host, store, WindowsVault(File(dir, "vault.properties")), PrefsStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob(scope.coroutineContext[kotlinx.coroutines.Job]))) { File(dir, "prefs.preferences_pb") }), dir)

    init {
        host.graph = graph
        if (sample) {
            // made-up events and a server in memory: nothing goes to the network, whatever is clicked
            if (store.calendars().isEmpty()) seedSampleData(graph, 400)
            val fake = FakeServer.from(store).also { FakeServer.current = it }
            graph.apiFactory = { fake }
        }
    }

    fun close() = store.close()
}

/** Keys for the calendar itself; never while a form, a page or a text field is in use. */
fun shortcut(e: KeyEvent, model: AppViewModel): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.key == Key.Escape) return Back.press()
    val s = model.state.value
    if (s.phase != Phase.SignedIn || s.editor != null || s.conflict != null || s.notice != null) return false
    if (e.key == Key.F5) { model.refresh(); return true }
    if (e.isAltPressed) return false
    if (e.isCtrlPressed) {
        when (e.key) {
            Key.N -> { model.openEvent(null); model.openTask(null); model.openNewEvent(s.openDay ?: LocalDate.now()) }
            Key.F -> model.openSearch(true)
            Key.Comma -> model.openSettings(true)
            else -> return false
        }
        return true
    }
    if (s.openEvent != null || s.openTask != null || s.searchOpen || s.settingsOpen || s.tasksOpen) return false
    when (e.key) {
        Key.T -> model.go(Go.Today)
        Key.N -> model.openNewEvent(s.openDay ?: LocalDate.now())
        Key.PageDown, Key.DirectionRight -> if (s.openDay == null) model.go(Go.Step(1)) else return false
        Key.PageUp, Key.DirectionLeft -> if (s.openDay == null) model.go(Go.Step(-1)) else return false
        Key.One -> model.showView(ViewMode.Schedule)
        Key.Two -> model.showView(ViewMode.Day)
        Key.Three -> model.showView(ViewMode.ThreeDays)
        Key.Four -> model.showView(ViewMode.Week)
        Key.Five -> model.showView(ViewMode.Month)
        else -> return false
    }
    return true
}

fun main(args: Array<String>) {
    fun arg(name: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    AppGraph.screenCreatedAt = monotonicMs()
    // Direct3D keeps one processor core busy all the time with this PC's AMD driver, even with the window hidden (measured 26/12/2026), and a
    // program that waits in the tray all day must not. The pages are simple enough to be drawn without the graphics card. SKIKO_RENDER_API overrides it.
    if (System.getProperty("skiko.renderApi") == null) System.setProperty("skiko.renderApi", "SOFTWARE_FAST")
    // Tests give a folder of their own, so that they never touch the real calendars. --sample works only in such a folder.
    val test = "--data" in args
    val dir = File(arg("--data") ?: (System.getenv("LOCALAPPDATA") + "\\BookahCalendar\\data")).apply { mkdirs() }
    val lock = onlyOne(dir) ?: return
    CrashLog.install(CrashLog.file(dir))
    Http.USER_AGENT = "BookahCalendar (Windows)"
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val program = Program(dir, test, test && "--sample" in args, scope)
    val host = program.host
    val pc = program.pc

    application {
        val model = remember { AppViewModel(program.graph).also { m -> host.onRefreshed = m::reloadIfStale; host.startBackgroundRefresh(); host.startReminders() } }
        val state by model.state.collectAsState()
        var shown by remember { mutableStateOf("--hidden" !in args || !pc.tray) }
        val old = remember { pc.window?.takeIf(::onScreen) }
        val at = rememberWindowState(
            if (old?.get(4) == 1) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = old?.let { WindowPosition(it[0].dp, it[1].dp) } ?: WindowPosition(Alignment.Center),
            size = old?.let { DpSize(it[2].dp, it[3].dp) } ?: DpSize(1280.dp, 860.dp),
        )
        LaunchedEffect(Unit) {
            snapshotFlow { Triple(at.position, at.size, at.placement) }.collect { (pos, size, how) ->
                if (at.isMinimized || how == WindowPlacement.Fullscreen || !pos.isSpecified) return@collect
                val before = pc.window
                // a window that fills the screen keeps the place it goes back to
                val place = if (how == WindowPlacement.Maximized && before != null) before.take(4) else listOf(pos.x.value.toInt(), pos.y.value.toInt(), size.width.value.toInt(), size.height.value.toInt())
                pc.window = place + (if (how == WindowPlacement.Maximized) 1 else 0)
            }
        }
        var front by remember { mutableStateOf(0) }
        fun show() { shown = true; at.isMinimized = false; front++ }
        fun quit() { program.close(); lock.close(); exitApplication() }
        LaunchedEffect(Unit) { val f = File(dir, "show"); f.delete(); while (true) { delay(700); if (f.delete()) show() } }
        val icon = remember { BitmapPainter(Image.makeFromEncoded(DesktopHost::class.java.getResourceAsStream("/icon.png")!!.use { it.readBytes() }).toComposeImageBitmap()) }

        if (pc.tray) Tray(icon, tooltip = "BookahCalendar", onAction = ::show) {
            Item(stringResource(R.string.tray_open), onClick = ::show)
            Separator()
            Item(stringResource(R.string.tray_quit), onClick = ::quit)
        }

        Window({ if (pc.tray) shown = false else quit() }, at, visible = shown, title = "BookahCalendar", icon = icon, onKeyEvent = { shortcut(it, model) }) {
            LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(420, 520) }
            LaunchedEffect(front) { if (front > 0) { window.toFront(); window.requestFocus() } }
            CompositionLocalProvider(LocalHost provides host) {
                BookahTheme(state.prefs.themeId, state.prefs.appearance, state.prefs.pureBlack) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.onResume() }
                    AppRoot(model, state)
                }
            }
        }

        if (host.ringing.isNotEmpty()) {
            val area = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val n = minOf(host.ringing.size, 3)
            val h = 132 * n + 8
            val place = rememberWindowState(size = DpSize(380.dp, h.dp), position = WindowPosition((area.x + area.width - 396).dp, (area.y + area.height - h - 12).dp))
            LaunchedEffect(n) { place.size = DpSize(380.dp, h.dp); place.position = WindowPosition((area.x + area.width - 396).dp, (area.y + area.height - h - 12).dp) }
            // it never takes the keyboard from what is being typed elsewhere
            Window({ host.ringing.clear() }, place, title = "BookahCalendar", icon = icon, undecorated = true, transparent = true, resizable = false, alwaysOnTop = true, focusable = false) {
                BookahTheme(state.prefs.themeId, state.prefs.appearance, state.prefs.pureBlack) {
                    Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (r in host.ringing.takeLast(3)) ReminderCard(
                            r, onOpen = { host.ringing.remove(r); show(); model.openReminder(r.key.removeSuffix(ReminderQueue.SNOOZED)) },
                            onSnooze = { host.snooze(r) }, onDismiss = { host.ringing.remove(r) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ReminderCard(r: Reminder, onOpen: () -> Unit, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val time = DateTimeFormatter.ofPattern("HH:mm")
    val start = Instant.ofEpochMilli(r.startMs).atZone(zone)
    val day = if (start.toLocalDate() == LocalDate.now(zone)) null else start.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    val at = if (r.allDay) stringResource(R.string.all_day) else time.format(start) + " – " + time.format(Instant.ofEpochMilli(r.endMs).atZone(zone))
    Surface(onOpen, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(r.title.ifBlank { stringResource(R.string.no_title) }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(day, at, r.location?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onDismiss) { Text(stringResource(R.string.reminder_dismiss)) }
                TextButton(onSnooze) { Text(stringResource(R.string.reminders_snooze)) }
                TextButton(onOpen) { Text(stringResource(R.string.reminder_open)) }
            }
        }
    }
}
