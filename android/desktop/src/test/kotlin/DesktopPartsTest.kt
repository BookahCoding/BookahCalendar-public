import dev.bookah.calendar.R
import dev.bookah.calendar.Reminder
import dev.bookah.calendar.data.*
import dev.bookah.calendar.desktop.JdbcCalendarStore
import dev.bookah.calendar.desktop.ReminderQueue
import dev.bookah.calendar.desktop.WindowsVault
import dev.bookah.calendar.platform.DesktopTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Locale
import kotlin.random.Random

class DesktopPartsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** The same random changes to the store in memory (which the shared tests use) and to the one on disk must leave the same content. */
    @Test fun theStoreOnDiskBehavesLikeTheOneInMemory() {
        for (seed in 1..12) {
            val r = Random(seed)
            val disk = JdbcCalendarStore(tmp.newFile("s$seed.db"))
            val stores = listOf(MemoryCalendarStore(), disk)
            fun all(f: (CalendarStore) -> Unit) = stores.forEach(f)
            repeat(60) { step ->
                val pick = r.nextInt(9)
                val n = r.nextInt(5)
                val subset = r.nextInt(16)
                all { s ->
                    val ids = s.calendars().map { it.id }
                    val id = ids.getOrNull(n)
                    when (pick) {
                        0 -> s.replaceNextcloudCalendars((0..3).filter { subset shr it and 1 == 1 }.map { RemoteCalendar("/c/$it/", "Name $step", if (n == 0) null else "#00000$n", n != 1, kind = ListKind.entries[n % 3]) })
                        1 -> s.syncFeedCalendars((0..1).filter { subset shr it and 1 == 1 }.map { FeedCalendar("google:$it", "Feed '$step'", "#123456") })
                        2 -> if (id != null) s.setVisible(id, subset % 2 == 0)
                        3 -> if (id != null) s.setSyncToken(id, if (n == 0) null else "t$step")
                        4, 5, 6 -> if (id != null) s.upsertObjects(id, (0..n).map { RemoteObject("/c/$id/o${(it * subset) % 11}", "e$step", "Γειά \"$it\" ; -- \r\n") })
                        7 -> if (id != null) s.deleteObjects(id, listOf("/c/$id/o1", "/c/$id/o$subset"))
                        8 -> if (id != null && n == 4) s.clearObjects(id)
                    }
                }
                fun look(s: CalendarStore) = s.calendars().sortedBy { it.id } to s.allObjects().sortedBy { it.href }
                // ids are given in the same order by both
                assertEquals("seed $seed step $step", look(stores[0]), look(stores[1]))
                for (c in disk.calendars()) assertEquals(stores[0].objectCount(c.id), disk.objectCount(c.id))
            }
            disk.close()
        }
    }

    @Test fun theStoreKeepsItsContentAndAFailedChangeLeavesNothingBehind() {
        val f = tmp.newFile("keep.db")
        JdbcCalendarStore(f).use { s -> s.upsertObjects(s.replaceNextcloudCalendars(listOf(RemoteCalendar("/a/", "A", "#1", true))).single().id, listOf(RemoteObject("/a/1", "e", "x"))) }
        JdbcCalendarStore(f).use { s ->
            assertEquals("x", s.objectByHref("/a/1")!!.ics)
            val v = s.version()
            assertTrue(runCatching { s.upsertObjects(1, sequenceOf(RemoteObject("/a/2", "e", "y")).toList() + listOf(null as RemoteObject?).let { @Suppress("UNCHECKED_CAST") (it as List<RemoteObject>) }) }.isFailure)
            assertNull(s.objectByHref("/a/2"))
            assertEquals(v, s.version())
            s.clearAll()
            assertTrue(s.calendars().isEmpty() && s.allObjects().isEmpty())
        }
    }

    @Test fun secretsAreUnreadableInTheFile() = runBlocking {
        val f = tmp.root.resolve("vault.properties")
        val v = WindowsVault(f)
        v.put("secret", "made-up-παράδειγμα"); v.put("user", "tester")
        assertEquals("made-up-παράδειγμα", WindowsVault(f).get("secret"))
        assertFalse("made-up" in f.readText() || "tester" in f.readText())
        v.remove("secret")
        assertNull(v.get("secret"))
        assertEquals("tester", v.get("user"))
        f.writeText("user=damaged")
        assertNull(v.get("user"))
    }

    private fun rem(key: String, at: Long, end: Long = at + 10_000_000) = Reminder(key, at, key, at + 1000, end, false, null)

    @Test fun remindersRingOnceAndSurviveANewPlan() {
        val q = ReminderQueue(0)
        q.plan(listOf(rem("a", 1000), rem("b", 90_000_000)))
        assertTrue(q.due(500).isEmpty())
        q.plan(listOf(rem("b", 90_000_000)))                          // made at 1001: "a" is in the past for it and has not rung yet
        assertEquals(listOf("a"), q.due(1500).map { it.key })
        q.plan(listOf(rem("a", 1000)))
        assertTrue(q.due(1600).isEmpty())
        q.plan(listOf(rem("a", 5000)))                                // the event was moved: it rings again
        assertEquals(1, q.due(6000).size)
    }

    @Test fun aVanishedReminderDoesNotRingAndASnoozedOneDoes() {
        val q = ReminderQueue(0)
        q.plan(listOf(rem("gone", 90_000_000)))
        q.plan(emptyList())
        q.snooze(rem("s", 1000), 5000)
        q.plan(emptyList())
        assertEquals(listOf("s|snooze"), q.due(100_000_000 - 95_000_000).map { it.key })
        q.snooze(rem("s|snooze", 5000), 9000)                         // again and again
        assertEquals(listOf("s|snooze"), q.due(9000).map { it.key })
    }

    @Test fun afterASleepAnEventThatIsOverStaysSilent() {
        val q = ReminderQueue(0)
        q.plan(listOf(rem("over", 1000, end = 2000), rem("running", 1000, end = 50_000_000)))
        assertEquals(listOf("running"), q.due(40_000_000).map { it.key })
    }

    @Test fun everyTextExistsInBothLanguages() {
        val before = Locale.getDefault()
        try {
            for (lang in listOf("en", "el")) {
                Locale.setDefault(Locale.forLanguageTag(lang))
                for (f in R.string::class.java.declaredFields.filter { it.type == Int::class.javaPrimitiveType && '$' !in it.name }) assertTrue(f.name, DesktopTexts.get(f.getInt(null)).isNotBlank())
                for (f in R.plurals::class.java.declaredFields.filter { it.type == Int::class.javaPrimitiveType && '$' !in it.name }) for (n in 1..2) assertTrue(f.name, DesktopTexts.plural(f.getInt(null), n, n, 3, 4).isNotBlank())
            }
            assertEquals("Άνοιγμα", DesktopTexts.get(R.string.reminder_open))
            Locale.setDefault(Locale.ENGLISH)
            assertTrue(DesktopTexts.get(R.string.reminders_note).contains("phone's battery"))
            assertFalse(DesktopTexts.get(R.string.updates_available, "1.5.0").contains('%'))
        } finally { Locale.setDefault(before) }
    }
}
