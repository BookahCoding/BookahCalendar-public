package dev.bookah.calendar

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens this one task in BookahTasks with its link ([bookahTasksLink]: the task's UID and its list's href). The link is
 * given to BookahTasks only (setPackage). The list's href holds the Nextcloud user name, so it is put in the link only when the installed
 * BookahTasks is signed with BookahTasks' own release certificate ([bookahTasksIsGenuine]); otherwise the link carries the UID alone. No link
 * (a UID over 1024 characters, a link over 4096) or a BookahTasks without it (an older one): BookahTasks is simply started; false when it is
 * not installed at all. The link is never logged.
 */
fun openTaskInBookahTasks(context: Context, uid: String, listHref: String?): Boolean {
    val list = listHref?.takeIf { bookahTasksIsGenuine(context) }
    val link = bookahTasksLink(uid, list)
    if (link != null) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(TASKS_PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // ActivityNotFoundException when BookahTasks is missing or has no such link yet: then the plain start below
        if (runCatching { context.startActivity(view) }.isSuccess) return true
    }
    return openBookahTasks(context)
}

/** Is the installed BookahTasks signed with BookahTasks' release certificate? False when it is missing, signed otherwise (a debug build), or unknown. */
fun bookahTasksIsGenuine(context: Context): Boolean = runCatching {
    context.packageManager.hasSigningCertificate(
        TASKS_PACKAGE, fingerprintBytes(BOOKAH_TASKS_CERT_SHA256),
        android.content.pm.PackageManager.CERT_INPUT_SHA256,
    )
}.getOrDefault(false)

/** Starts BookahTasks. False when it is not installed (or cannot be started): the page then says so instead of crashing. */
fun openBookahTasks(context: Context): Boolean = runCatching {
    val launch = context.packageManager.getLaunchIntentForPackage(TASKS_PACKAGE) ?: return false
    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
