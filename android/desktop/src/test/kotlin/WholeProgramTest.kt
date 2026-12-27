import androidx.compose.ui.input.key.Key
import dev.bookah.calendar.Editor
import dev.bookah.calendar.Phase
import dev.bookah.calendar.TaskBar
import dev.bookah.calendar.ViewMode
import dev.bookah.calendar.data.Instance
import dev.bookah.calendar.debug.FakeServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.util.Locale

/** Uses the program as a person would, on made-up events and a server in memory. SHOTS=<folder> also keeps pictures. */
class WholeProgramTest {
    @get:Rule val tmp = TemporaryFolder()
    private val before = Locale.getDefault()
    @Before fun english() = Locale.setDefault(Locale.UK)
    @After fun back() = Locale.setDefault(before)

    private val shots = System.getenv("SHOTS")?.let(::File)
    private fun Stage.pic(name: String) { shots?.let { shot(File(it, "$name.png")) } }
    private fun stage(dir: File = tmp.root.resolve("data"), w: Int = 1280, h: Int = 860) = Stage(dir, w, h).apply { until("the events") { state.phase == Phase.SignedIn && state.days.isNotEmpty() && !state.syncing } }
    private fun Stage.titled(title: String): List<Instance> = state.days.flatMap { it.events }.filter { it.title == title }.distinctBy { it.key }

    @Test fun createChangeDeleteUndoDuplicateAndRestart() {
        val dir = tmp.root.resolve("data")
        stage(dir).use { s ->
            s.key(Key.N)
            assertTrue(s.state.editor is Editor.New)
            s.type("Title", "Made with the keyboard")
            s.pic("form")
            s.key(Key.Escape)
            assertTrue("a changed form asks first", s.sees("Discard"))
            s.pic("form-discard")
            s.click("Keep editing")
            s.click("Save")
            s.until("saved") { s.titled("Made with the keyboard").size == 1 }
            val made = s.titled("Made with the keyboard").single()

            // delete, then undo
            s.on { it.openEvent(made) }
            s.pic("event")
            s.click("Delete"); s.pic("delete-ask"); s.click("Delete")
            s.until("deleted") { s.titled("Made with the keyboard").isEmpty() && s.state.taskBar is TaskBar.EventDeleted }
            s.pic("deleted-bar")
            s.click("Undo")
            s.until("back again") { s.titled("Made with the keyboard").size == 1 }
            val again = s.titled("Made with the keyboard").single()
            assertEquals(listOf(made.uid, made.start, made.end), listOf(again.uid, again.start, again.end))

            // duplicate: a second event of its own
            s.on { it.openEvent(again) }
            s.click("Duplicate")
            assertTrue(s.state.editor is Editor.Copy)
            s.type("Title", "The copy")
            s.click("Save")
            s.until("copied") { s.titled("The copy").size == 1 }
            assertNotEquals(again.uid, s.titled("The copy").single().uid)
            assertEquals(1, s.titled("Made with the keyboard").size)

            // changed elsewhere meanwhile: the app asks, nothing is overwritten silently
            FakeServer.current!!.touch("The copy")
            s.on { it.openEvent(s.titled("The copy").single()) }
            s.click("Edit"); s.type("Title", "Mine"); s.click("Save")
            s.until("the question") { s.state.conflict != null }
            s.pic("conflict")
            s.on { it.resolveConflict(false) }
            s.until("theirs") { s.titled("The copy (changed elsewhere)").size == 1 && !s.state.saving }

            // no connection: the form stays, with what was typed
            FakeServer.current!!.offline = true
            // a deletion that cannot be sent says so: there is no form open to say it in
            val stays = s.titled("Made with the keyboard").single()
            s.on { it.openEvent(stays); it.deleteEvent(stays) }
            s.until("the deletion is refused aloud") { s.state.notice != null }
            assertTrue(s.sees("Could not reach the server. Nothing was changed."))
            s.click("OK")
            assertEquals(1, s.titled("Made with the keyboard").size)
            s.on { it.openEvent(null) }
            s.key(Key.Escape)
            s.key(Key.N, ctrl = true); s.type("Title", "Offline"); s.click("Save")
            s.until("said so") { !s.state.saving && s.state.saveError != null }
            assertTrue(s.sees("Offline"))
            s.pic("offline")
            FakeServer.current!!.offline = false
            s.click("Save")
            s.until("saved after all") { s.titled("Offline").size == 1 }
            s.on { it.showView(ViewMode.Week) }
        }
        stage(dir).use { s ->
            assertEquals("the last view is remembered", ViewMode.Week, s.state.view)
            assertEquals(1, s.titled("Offline").size)
            assertEquals(1, s.titled("Made with the keyboard").size)
        }
    }

    @Test fun oneOccurrenceOfASeriesComesBackByUndo() = stage().use { s ->
        val all = s.titled("Series test")
        assertEquals(8, all.size)
        s.on { it.deleteEvent(all[2], dev.bookah.calendar.data.Scope.This) }
        s.until("one less") { s.titled("Series test").size == 7 && s.state.taskBar != null }
        s.click("Undo")
        s.until("eight again") { s.titled("Series test").size == 8 }
    }

    @Test fun anUndoThatCannotWorkSaysSo() = stage().use { s ->
        val e = s.titled("Series test")[1]
        s.on { it.deleteEvent(e, dev.bookah.calendar.data.Scope.This) }
        s.until("deleted") { s.state.taskBar is TaskBar.EventDeleted }
        FakeServer.current!!.touch("Series test")
        s.click("Undo")
        s.until("the message") { s.state.notice != null }
        s.pic("undo-failed")
        assertTrue(s.texts().any { it.startsWith("The event could not be put back") })
    }

    @Test fun viewsKeysAndJumping() = stage().use { s ->
        for ((k, v) in listOf(Key.One to ViewMode.Schedule, Key.Two to ViewMode.Day, Key.Three to ViewMode.ThreeDays, Key.Four to ViewMode.Week, Key.Five to ViewMode.Month)) {
            s.key(k); assertEquals(v, s.state.view); s.settle(500); s.pic("view-$v")
        }
        assertFalse("the sidebar replaces the menu button", s.sees("Menu"))
        fun title(m: LocalDate) = m.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, Locale.UK) + " " + m.year
        val now = LocalDate.now()
        assertTrue(s.texts().toString(), s.sees(title(now)))
        s.key(Key.PageDown); s.settle(700)
        assertTrue(s.sees(title(now.plusMonths(1))))
        s.key(Key.T); s.settle(700)
        assertTrue(s.sees(title(now)))
        s.click(title(now))
        assertTrue(s.sees("Jump to a date"))
        s.pic("jump")
        s.key(Key.Escape)
        s.key(Key.F, ctrl = true)
        assertTrue(s.state.searchOpen)
        s.pic("search")
        s.key(Key.Escape)
        assertFalse(s.state.searchOpen)
        s.key(Key.Comma, ctrl = true)
        assertTrue(s.state.settingsOpen)
        s.pic("settings")
        s.key(Key.Escape)
        s.click("Today")
    }

    @Test fun aReminderOpensItsEvent() = stage().use { s ->
        val e = s.titled("Reminder test").single()
        s.on { it.openReminder("${e.objectHref}|${e.originalStart}|2") }
        assertEquals(e.key, s.state.openEvent?.key)
        s.key(Key.Escape)
        assertNull(s.state.openEvent)
    }

    @Test fun narrowWindowAndSignIn() {
        stage(w = 460, h = 760).use { s -> s.pic("narrow"); assertTrue(s.sees("Menu")); s.on { it.showView(ViewMode.Month) }; s.pic("narrow-month") }
        Stage(tmp.root.resolve("empty"), 1000, 760, sample = false).use { s ->
            s.until("the sign-in page") { s.state.phase == Phase.SignedOut }
            s.pic("sign-in")
            s.click("Continue in the browser")
            assertNotNull("an empty address is refused at once", s.state.signInError)
            s.click("Use an app password instead")
            assertTrue(s.sees("App password"))
            s.pic("sign-in-password")
        }
    }

    @Test fun greekAndDark() {
        Locale.setDefault(Locale.forLanguageTag("el-GR"))
        stage().use { s ->
            s.on { it.setAppearance(dev.bookah.calendar.design.Appearance.Dark) }
            s.pic("greek-dark")
            s.on { it.showView(ViewMode.Month) }
            s.settle(500); s.pic("greek-dark-month")
        }
    }

    /** Without the graphics card, turning pages on a large window must still be smooth enough: measured, not assumed. */
    @Test fun pagesTurnFastEnoughWithoutTheGraphicsCard() = stage(w = 2560, h = 1400).use { s ->
        for (v in listOf(ViewMode.Month, ViewMode.Week)) {
            s.on { it.showView(v) }; s.settle(600)
            val times = s.framesWhile { it.go(dev.bookah.calendar.Go.Step(1)) }
            println("frames $v: ${times.size}, median ${times.sorted()[times.size / 2]} ms, slowest ${times.max()} ms")
            assertTrue("$v: $times", times.sorted()[times.size / 2] < 50)
        }
    }
}
