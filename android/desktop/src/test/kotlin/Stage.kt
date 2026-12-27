import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.bookah.calendar.AppViewModel
import dev.bookah.calendar.LocalHost
import dev.bookah.calendar.UiState
import dev.bookah.calendar.desktop.Program
import dev.bookah.calendar.desktop.shortcut
import dev.bookah.calendar.ui.AppRoot
import dev.bookah.calendar.ui.BookahTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/** The whole Windows program without a window: made-up events, a server in memory, clicks and pictures, nothing on the real screen. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class Stage(dir: File, w: Int, h: Int, sample: Boolean = true) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val life = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this) }
    val program: Program = ui { Program(dir.apply { mkdirs() }, test = true, sample = sample, scope = scope) }
    val model: AppViewModel = ui { AppViewModel(program.graph) }
    val state: UiState get() = model.state.value
    private var clock = 0L
    private val scene = ui {
        life.lifecycle.currentState = Lifecycle.State.RESUMED
        ImageComposeScene(w, h, Density(1f), coroutineContext = Dispatchers.Main) {
            val s by model.state.collectAsState()
            CompositionLocalProvider(LocalHost provides program.host, LocalLifecycleOwner provides life) {
                BookahTheme(s.prefs.themeId, s.prefs.appearance, s.prefs.pureBlack) { AppRoot(model, s) }
            }
        }
    }

    private fun <T> ui(f: () -> T): T {
        var r: Result<T>? = null
        javax.swing.SwingUtilities.invokeAndWait { r = runCatching(f) }
        return r!!.getOrThrow()
    }

    private fun frame() { clock += 16; ui { scene.render(clock * 1_000_000).close() } }
    fun settle(ms: Long = 500) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { frame(); Thread.sleep(6) } }

    /** How long each of the 40 frames after [act] took to draw, in ms. */
    fun framesWhile(act: (AppViewModel) -> Unit): List<Long> {
        ui { act(model) }
        return (1..40).map { val t = System.nanoTime(); frame(); (System.nanoTime() - t) / 1_000_000 }
    }

    fun until(what: String, ms: Long = 8000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) { check(System.currentTimeMillis() < end) { "waited in vain: $what; on the screen: ${texts().take(60)}" }; frame(); Thread.sleep(6) }
        settle(250)
    }

    fun <T> on(f: (AppViewModel) -> T): T = ui { f(model) }.also { settle(250) }

    fun shot(to: File) { settle(250); to.parentFile.mkdirs(); ui { scene.render(clock * 1_000_000).use { to.writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes) } } }

    private fun nodes(): List<SemanticsNode> = ui {
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
    }
    private fun words(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
    fun texts(): List<String> = nodes().flatMap(::words)
    fun sees(text: String) = texts().any { it == text }

    /** A real mouse click in the middle of the thing with this text. The newest page wins when several have it. */
    fun click(text: String, contains: Boolean = false) {
        val n = nodes().lastOrNull { n -> words(n).any { if (contains) text in it else it == text } } ?: error("not on the screen: $text; there is: ${texts().take(80)}")
        click(n.boundsInRoot.center)
    }

    fun click(at: Offset) {
        for ((type, down) in listOf(PointerEventType.Move to false, PointerEventType.Press to true, PointerEventType.Release to false)) {
            clock += 8
            ui { scene.sendPointerEvent(type, at, Offset.Zero, clock, PointerType.Mouse, PointerButtons(isPrimaryPressed = down), button = if (type == PointerEventType.Move) null else PointerButton.Primary) }
        }
        settle(350)
    }

    /** Replaces the text of the field labelled [label]. */
    fun type(label: String, text: String) {
        val n = nodes().lastOrNull { it.config.getOrNull(SemanticsActions.SetText) != null && label in words(it) } ?: error("no field $label; there is: ${texts().take(80)}")
        ui { n.config[SemanticsActions.SetText].action!!(androidx.compose.ui.text.AnnotatedString(text)) }
        settle(200)
    }

    /** As the window does it: the page first, then the calendar's own shortcuts. */
    fun key(k: Key, ctrl: Boolean = false) {
        ui {
            val down = KeyEvent(k, KeyEventType.KeyDown, isCtrlPressed = ctrl)
            if (!scene.sendKeyEvent(down)) shortcut(down, model)
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isCtrlPressed = ctrl))
        }
        settle(350)
    }

    override fun close() { ui { scene.close(); scope.cancel(); program.close() } }
}
