package dev.bookah.calendar.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File
import java.util.Properties

/** What only this PC remembers: the window's place, the tray and the reminders switch. A damaged file simply means the defaults. */
class PcSettings(private val file: File, /** False in a test folder: the test must not touch Windows' own settings. */ private val real: Boolean) {
    private val p = Properties().apply { if (file.isFile) runCatching { file.inputStream().use { load(it) } } }

    private fun put(key: String, value: String) {
        p.setProperty(key, value)
        runCatching { file.outputStream().use { p.store(it, null) } }
    }

    private var trayOn by mutableStateOf(p.getProperty("tray") != "false")
    var tray: Boolean get() = trayOn; set(v) { trayOn = v; put("tray", v.toString()) }

    private var ringOn by mutableStateOf(p.getProperty("reminders") != "false")
    var reminders: Boolean get() = ringOn; set(v) { ringOn = v; put("reminders", v.toString()) }

    /** x, y, width, height, 1 when it filled the screen. */
    var window: List<Int>?
        get() = p.getProperty("window")?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 5 }
        set(v) { if (v != null && v != window) put("window", v.joinToString(",")) }

    /** Windows' own list of programs that start with this user; the installed program only (a run from the build has no exe). */
    private val exe: String? = System.getProperty("jpackage.app-path")
    val canAutostart get() = exe != null
    private var startsOn by mutableStateOf(real && runCatching { Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN, NAME) }.getOrDefault(false))
    var autostart: Boolean
        get() = startsOn
        set(v) {
            if (exe == null) return
            startsOn = !real && v || real && runCatching {
                if (v) Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN, NAME, "\"$exe\" --hidden")
                else if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN, NAME)) Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN, NAME)
                v
            }.getOrDefault(startsOn)
        }

    private companion object { const val RUN = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"; const val NAME = "BookahCalendar" }
}
