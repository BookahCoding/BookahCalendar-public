package dev.bookah.calendar.data

/** Where a diagnostic line goes (Logcat on the phone). Only class and method names are ever given to it, never calendar text. */
object Diagnostics {
    @Volatile var log: (tag: String, line: String) -> Unit = { _, _ -> }
}
