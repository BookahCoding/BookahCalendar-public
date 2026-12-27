package dev.bookah.calendar

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.bookah.calendar.ui.AppRoot
import dev.bookah.calendar.ui.BookahTheme

class MainActivity : ComponentActivity() {
    /** The reminder that was tapped, until the screen has taken it. */
    private var tapped by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(REMINDER)?.let { tapped = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppGraph.screenCreatedAt = monotonicMs()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // a turned screen gives the same intent again: only a fresh start opens the event
        if (savedInstanceState == null) tapped = intent.getStringExtra(REMINDER)
        val graph = (application as BookahApp).graph
        setContent {
            val model: AppViewModel = viewModel { AppViewModel(graph) }
            val state by model.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalHost provides graph.host) {
                BookahTheme(state.prefs.themeId, state.prefs.appearance, state.prefs.pureBlack) {
                    // coming back to the app: pick up what a background refresh changed meanwhile
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.onResume() }
                    // Android 13+ needs a one-time yes for notifications before a reminder can ring; asked once after sign-in, never nagged
                    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                    LaunchedEffect(state.phase) {
                        if (state.phase == Phase.SignedIn && Build.VERSION.SDK_INT >= 33 && !graph.host.remindersAllowed()) {
                            val sp = getSharedPreferences("reminders", MODE_PRIVATE)
                            if (!sp.getBoolean("asked", false)) { sp.edit().putBoolean("asked", true).apply(); askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                        }
                    }
                    LaunchedEffect(tapped) { tapped?.let { model.openReminder(it); tapped = null } }
                    AppRoot(model, state)
                }
            }
        }
    }

    companion object { const val REMINDER = "reminder" }
}
