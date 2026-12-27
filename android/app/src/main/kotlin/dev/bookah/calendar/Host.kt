package dev.bookah.calendar

import androidx.compose.runtime.staticCompositionLocalOf

/** What the app asks of the device it runs on. The phone and the Windows program each have one; everything else is shared. */
interface Host {
    val versionName: String

    /** "owner/name" of the releases, or empty: then the app never looks for updates. */
    val releasesRepo: String

    /** The Windows program: a permanent sidebar when there is room, and no phone-only words. */
    val isDesktop: Boolean

    /** A text of the app in its current language, for code that is not a screen. */
    fun text(id: Int): String

    /** Refreshing in the background, about every 15 minutes, from sign-in to sign-out. */
    fun startBackgroundRefresh()
    fun stopBackgroundRefresh()

    /** Makes the device's reminders equal to [plan]. */
    fun scheduleReminders(plan: List<Reminder>)
    fun remindersAllowed(): Boolean
    fun showTestReminder()

    /** Opens a web address in the browser (or the app that owns it). Nothing happens when nothing can open it. */
    fun openLink(url: String)

    /** Opens one task in BookahTasks; false when BookahTasks is not installed. */
    fun openTask(uid: String, listHref: String?): Boolean

    /** The full licence texts. */
    fun licences(): String
    fun crashLog(): String
    fun clearCrashLog()
}

val LocalHost = staticCompositionLocalOf<Host> { error("no host") }

/** Milliseconds of a clock that never jumps, for measuring how long something took. */
fun monotonicMs(): Long = System.nanoTime() / 1_000_000L
