package dev.bookah.calendar.desktop

import dev.bookah.calendar.data.*
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.concurrent.atomic.AtomicLong

/** The PC's copy of the calendars: the same two SQLite tables as on the phone. One connection, one caller at a time. */
class JdbcCalendarStore(file: File) : CalendarStore, AutoCloseable {
    private val db: Connection = DriverManager.getConnection("jdbc:sqlite:" + file.absolutePath)
    private val ver = AtomicLong(0)

    init {
        db.createStatement().use { s ->
            s.execute("PRAGMA journal_mode=WAL")
            s.execute("PRAGMA synchronous=NORMAL")
            s.execute(
                "CREATE TABLE IF NOT EXISTS calendars(id INTEGER PRIMARY KEY AUTOINCREMENT, href TEXT NOT NULL UNIQUE, name TEXT NOT NULL, " +
                    "color TEXT NOT NULL, source INTEGER NOT NULL, editable INTEGER NOT NULL, visible INTEGER NOT NULL, sync_token TEXT, kind INTEGER NOT NULL DEFAULT 0)",
            )
            s.execute("CREATE TABLE IF NOT EXISTS objects(href TEXT PRIMARY KEY, calendar_id INTEGER NOT NULL, etag TEXT NOT NULL, ics TEXT NOT NULL)")
            s.execute("CREATE INDEX IF NOT EXISTS objects_calendar ON objects(calendar_id)")
            s.execute("PRAGMA user_version=2")
        }
    }

    private fun PreparedStatement.fill(args: Array<out Any?>) = args.forEachIndexed { i, a -> setObject(i + 1, a) }
    private fun run(sql: String, vararg args: Any?) = db.prepareStatement(sql).use { it.fill(args); it.executeUpdate() }
    private fun <T> list(sql: String, vararg args: Any?, row: (ResultSet) -> T): List<T> =
        db.prepareStatement(sql).use { s -> s.fill(args); s.executeQuery().use { r -> buildList { while (r.next()) add(row(r)) } } }

    @Synchronized private fun <T> read(block: () -> T): T = block()

    /** All of [block] or nothing of it, then a new version. */
    @Synchronized private fun <T> write(block: () -> T): T {
        db.autoCommit = false
        try {
            val r = block()
            db.commit()
            ver.incrementAndGet()
            return r
        } catch (e: Throwable) {
            db.rollback()
            throw e
        } finally {
            db.autoCommit = true
        }
    }

    private fun drop(gone: List<CalendarInfo>) = gone.forEach { run("DELETE FROM objects WHERE calendar_id=?", it.id); run("DELETE FROM calendars WHERE id=?", it.id) }

    override fun syncFeedCalendars(feeds: List<FeedCalendar>): List<CalendarInfo> = write {
        val known = calendars().filter { it.source == Source.Google }.associateBy { it.href }
        for (f in feeds) {
            val old = known[f.href]
            if (old == null) run("INSERT INTO calendars(href,name,color,source,editable,visible) VALUES(?,?,?,?,0,1)", f.href, f.name, f.colorHex, Source.Google.ordinal)
            else run("UPDATE calendars SET name=?, color=? WHERE id=?", f.name, f.colorHex, old.id)
        }
        val keep = feeds.map { it.href }.toSet()
        drop(known.values.filter { it.href !in keep })
        calendars()
    }

    override fun replaceNextcloudCalendars(remote: List<RemoteCalendar>): List<CalendarInfo> = write {
        val known = calendars().filter { it.source == Source.Nextcloud }.associateBy { it.href }
        for (r in remote) {
            val editable = if (r.canWrite && !isContactBirthdays(r.href)) 1 else 0
            val old = known[r.href]
            if (old == null) {
                run(
                    "INSERT INTO calendars(href,name,color,source,editable,visible,kind) VALUES(?,?,?,?,?,?,?)",
                    r.href, r.name, r.colorHex ?: DEFAULT_COLOR, Source.Nextcloud.ordinal, editable, if (isContactBirthdays(r.href)) 0 else 1, r.kind.ordinal,
                )
            } else run("UPDATE calendars SET name=?, color=?, editable=?, kind=? WHERE id=?", r.name, r.colorHex ?: old.colorHex, editable, r.kind.ordinal, old.id)      // never "visible"
        }
        val keep = remote.map { it.href }.toSet()
        drop(known.values.filter { it.href !in keep })
        calendars()
    }

    override fun calendars(): List<CalendarInfo> = read {
        list("SELECT id, href, name, color, source, editable, visible, sync_token, kind FROM calendars ORDER BY id") { r ->
            CalendarInfo(
                id = r.getLong(1), href = r.getString(2), name = r.getString(3), colorHex = r.getString(4), source = Source.entries[r.getInt(5)],
                editable = r.getInt(6) == 1, visible = r.getInt(7) == 1, syncToken = r.getString(8), kind = ListKind.entries.getOrElse(r.getInt(9)) { ListKind.Events },
            )
        }
    }

    override fun setVisible(calendarId: Long, visible: Boolean) { write { run("UPDATE calendars SET visible=? WHERE id=?", if (visible) 1 else 0, calendarId) } }

    // no new version: the screens do not show the token
    override fun setSyncToken(calendarId: Long, token: String?) { read { run("UPDATE calendars SET sync_token=? WHERE id=?", token, calendarId) } }

    private fun objectsWhere(where: String, vararg args: Any?) = read {
        list("SELECT href, calendar_id, etag, ics FROM objects $where", *args) { StoredObject(it.getString(1), it.getLong(2), it.getString(3), it.getString(4)) }
    }
    override fun objects(calendarId: Long) = objectsWhere("WHERE calendar_id=?", calendarId)
    override fun allObjects() = objectsWhere("")
    override fun objectByHref(href: String) = objectsWhere("WHERE href=?", href).firstOrNull()

    override fun upsertObjects(calendarId: Long, objects: List<RemoteObject>) {
        write {
            db.prepareStatement("INSERT OR REPLACE INTO objects(href,calendar_id,etag,ics) VALUES(?,?,?,?)").use { s ->
                for (o in objects) { s.fill(arrayOf<Any?>(o.href, calendarId, o.etag, o.ics)); s.addBatch() }
                s.executeBatch()
            }
        }
    }

    override fun deleteObjects(calendarId: Long, hrefs: List<String>) { write { hrefs.forEach { run("DELETE FROM objects WHERE href=? AND calendar_id=?", it, calendarId) } } }
    override fun clearObjects(calendarId: Long) { write { run("DELETE FROM objects WHERE calendar_id=?", calendarId) } }
    override fun objectCount(calendarId: Long): Int = read { list("SELECT COUNT(*) FROM objects WHERE calendar_id=?", calendarId) { it.getInt(1) }.first() }
    override fun version() = ver.get()
    override fun clearAll() { write { run("DELETE FROM objects"); run("DELETE FROM calendars") } }
    override fun close() = read { db.close() }
}
