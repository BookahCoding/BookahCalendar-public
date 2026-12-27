package dev.bookah.calendar

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import android.content.Context
import dev.bookah.calendar.data.Diagnostics
import dev.bookah.calendar.data.KeystoreVault
import dev.bookah.calendar.data.SqliteCalendarStore

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("prefs")

class BookahApp : Application() {
    val graph: AppGraph by lazy { AppGraph(PhoneHost(this), SqliteCalendarStore(this), KeystoreVault(this), PrefsStore(dataStore), filesDir) }

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(CrashLog.file(filesDir))
        Diagnostics.log = { tag, line -> android.util.Log.w(tag, line) }
        RefreshWorker.schedule(this)      // KEEP: an existing schedule is left alone; with nobody signed in a run does nothing
    }
}
