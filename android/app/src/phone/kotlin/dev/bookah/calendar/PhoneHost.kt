package dev.bookah.calendar

import android.content.Context
import android.content.Intent
import android.net.Uri

class PhoneHost(private val context: Context) : Host {
    override val versionName: String get() = BuildConfig.VERSION_NAME
    override val releasesRepo: String get() = BuildConfig.RELEASES_REPO
    override val isDesktop get() = false
    override fun text(id: Int): String = context.getString(id)
    override fun startBackgroundRefresh() = RefreshWorker.schedule(context)
    override fun stopBackgroundRefresh() { RefreshWorker.cancel(context) }
    override fun scheduleReminders(plan: List<Reminder>) = ReminderScheduler(context).reschedule(plan)
    override fun remindersAllowed() = ReminderNotifier.notificationsAllowed(context)

    override fun showTestReminder() {
        val now = System.currentTimeMillis()
        ReminderNotifier.show(context, Reminder("test", now, context.getString(R.string.reminders_test_title), now + 3_600_000L, now + 7_200_000L, false, null), id = 424242)
    }

    // no map app or browser installed: nothing happens, no crash
    override fun openLink(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    override fun openTask(uid: String, listHref: String?) = openTaskInBookahTasks(context, uid, listHref)
    override fun licences() = context.resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() }
    override fun crashLog() = CrashLog.read(CrashLog.file(context.filesDir))
    override fun clearCrashLog() = CrashLog.clear(CrashLog.file(context.filesDir))
}
