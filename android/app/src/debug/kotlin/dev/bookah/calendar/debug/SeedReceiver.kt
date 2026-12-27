package dev.bookah.calendar.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.bookah.calendar.BookahApp

/**
 * `adb shell am broadcast -a dev.bookah.calendar.SEED -n dev.bookah.calendar/.debug.SeedReceiver --ei count 800`
 * Replaces the cache with generated events (3 calendars, about 5% repeating) and a fake session, so the app opens straight
 * on the Schedule. Syncing then fails (the fake server does not exist), which also tests the offline path: cached data stays.
 */
class SeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // `am broadcast -a dev.bookah.calendar.TOUCH --es title "<exact title>"`: change that event on the fake server only (no re-seeding)
        // `--es show "<exact title>"` instead: log that generated task's STATUS / PERCENT-COMPLETE / COMPLETED lines on the fake server (tag BookahFake)
        if (intent.action == "dev.bookah.calendar.TOUCH" && intent.hasExtra("show")) {
            android.util.Log.i("BookahFake", "tick lines: " + (FakeServer.current?.tickLines(intent.getStringExtra("show").orEmpty()) ?: "no fake server"))
            return
        }
        if (intent.action == "dev.bookah.calendar.TOUCH") { intent.getStringExtra("title")?.let { FakeServer.current?.touch(it) }; return }
        // `am broadcast -a dev.bookah.calendar.FAKE_OFFLINE --ez on true|false`: the fake server refuses every write as unreachable (or works again)
        // `--ez lose true|false` instead: writes reach the fake server but their answer is lost (the "may have been saved" case)
        if (intent.action == "dev.bookah.calendar.FAKE_OFFLINE") {
            FakeServer.current?.let { f -> if (intent.hasExtra("lose")) f.loseAnswer = intent.getBooleanExtra("lose", false) else f.offline = intent.getBooleanExtra("on", true) }
            return
        }
        val count = intent.getIntExtra("count", 800)
        val graph = (context.applicationContext as BookahApp).graph
        seedSampleData(graph, count)

        // `--ez fake true`: talk to an in-memory fake server instead of the (non-existent) real one, so create, edit, delete and sync can be tried
        // end to end. `--es touch <title>`: change that event on the fake server behind the app's back (to try the conflict dialog).
        val touch = intent.getStringExtra("touch")
        val fake = if (intent.getBooleanExtra("fake", false) || touch != null) FakeServer.current ?: FakeServer.from(graph.store).also { FakeServer.current = it } else null
        if (fake != null) {
            graph.apiFactory = { fake }
            touch?.let { fake.touch(it) }
        } else {
            graph.apiFactory = { dev.bookah.calendar.data.CalDavClient(graph.http, it) }
            FakeServer.current = null
        }
    }
}
