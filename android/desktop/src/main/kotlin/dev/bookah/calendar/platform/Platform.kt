package dev.bookah.calendar.platform

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.bookah.calendar.R
import dev.bookah.calendar.Texts
import org.jetbrains.skia.Image
import org.w3c.dom.Element
import java.time.Month
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

// The Windows program's side of the few things the shared screens cannot do themselves. The phone has a file with the same functions.

/** The texts of the phone app's strings.xml: Greek when Windows is in Greek, otherwise English. */
object DesktopTexts : Texts {
    private val english = read("values")
    private val greek by lazy { read("values-el") }
    private fun chosen(lang: String) = if (lang == "el") greek else english

    override val locale: Locale get() = Locale.getDefault()

    override fun get(id: Int, vararg args: Any): String {
        val s = chosen(locale.language).strings[id] ?: english.strings[id] ?: error("no text $id")
        return if (args.isEmpty()) s else String.format(locale, s, *args)
    }

    override fun plural(id: Int, n: Int): String = plural(id, n, n)

    fun plural(id: Int, n: Int, vararg args: Any): String {
        val forms = chosen(locale.language).plurals[id] ?: english.plurals[id] ?: error("no text $id")
        // English and Greek share the rule: one for 1, other for everything else
        return String.format(locale, forms[if (n == 1) "one" else "other"] ?: forms.getValue("other"), *args)
    }

    private class Table(val strings: Map<Int, String>, val plurals: Map<Int, Map<String, String>>)

    private fun read(folder: String): Table {
        fun ids(c: Class<*>) = c.declaredFields.filter { it.type == Int::class.javaPrimitiveType }.associate { it.name to it.getInt(null) }
        val stringIds = ids(R.string::class.java)
        val pluralIds = ids(R.plurals::class.java)
        val root = DesktopTexts::class.java.getResourceAsStream("/res/$folder/strings.xml")!!.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement }
        val strings = HashMap<Int, String>()
        val plurals = HashMap<Int, Map<String, String>>()
        for (i in 0 until root.childNodes.length) {
            val e = root.childNodes.item(i) as? Element ?: continue
            val name = e.getAttribute("name")
            if (e.tagName == "string") stringIds[name]?.let { strings[it] = unescape(e.textContent) }
            if (e.tagName == "plurals") pluralIds[name]?.let { id ->
                val items = e.getElementsByTagName("item")
                plurals[id] = (0 until items.length).map { items.item(it) as Element }.associate { it.getAttribute("quantity") to unescape(it.textContent) }
            }
        }
        return Table(strings, plurals)
    }

    /** As Android reads a text resource: runs of white space are one space, and a backslash protects the next character. */
    internal fun unescape(raw: String): String {
        val s = raw.trim().replace(Regex("\\s+"), " ")
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\' || i >= s.length) { out.append(c); continue }
            when (val n = s[i++]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'u' -> { out.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                else -> out.append(n)
            }
        }
        return out.toString()
    }
}

@Composable fun stringResource(id: Int): String = DesktopTexts.get(id)
@Composable fun stringResource(id: Int, vararg args: Any): String = DesktopTexts.get(id, *args)
@Composable fun pluralStringResource(id: Int, count: Int): String = DesktopTexts.plural(id, count)
@Composable fun pluralStringResource(id: Int, count: Int, vararg args: Any): String = DesktopTexts.plural(id, count, *args)
@Composable fun appTexts(): Texts = DesktopTexts

/** What Esc closes: the newest enabled handler on the screen. */
object Back {
    internal class Entry(val enabled: () -> Boolean, val run: () -> Unit)
    internal val stack = ArrayList<Entry>()

    /** True when something was closed. */
    fun press(): Boolean { val top = stack.lastOrNull { it.enabled() } ?: return false; top.run(); return true }
}

@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val on by rememberUpdatedState(enabled)
    val run by rememberUpdatedState(onBack)
    DisposableEffect(Unit) {
        val e = Back.Entry({ on }, { run() })
        Back.stack.add(e)
        onDispose { Back.stack.remove(e) }
    }
}

private val pictures = HashMap<Month, ImageBitmap>()

@Composable
fun monthPicture(month: Month): ImageBitmap = remember(month) {
    pictures.getOrPut(month) {
        Image.makeFromEncoded(DesktopTexts::class.java.getResourceAsStream("/res/drawable-nodpi/banner_%02d.webp".format(month.value))!!.use { it.readBytes() }).toComposeImageBitmap()
    }
}

@Composable
fun highTextContrast(): Boolean = remember { java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("win.highContrast.on") == true }

@Composable fun SystemBars(dark: Boolean) {}

@Composable fun AllowRemindersButton(onChanged: () -> Unit) {}

/** Settings that only the Windows program has. */
@Composable
fun DeviceSettings() {
    val pc = (dev.bookah.calendar.LocalHost.current as? dev.bookah.calendar.desktop.DesktopHost)?.pc ?: return
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text(stringResource(R.string.pc), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Choice(R.string.pc_reminders, R.string.pc_reminders_hint, pc.reminders) { pc.reminders = it }
    Choice(R.string.pc_tray, R.string.pc_tray_hint, pc.tray) { pc.tray = it }
    if (pc.canAutostart) Choice(R.string.pc_autostart, null, pc.autostart) { pc.autostart = it }
}

@Composable
private fun Choice(title: Int, hint: Int?, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, null)
    }
}
