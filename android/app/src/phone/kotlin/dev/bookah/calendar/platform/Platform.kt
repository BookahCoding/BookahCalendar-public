package dev.bookah.calendar.platform

import android.app.Activity
import android.content.res.Resources
import android.provider.Settings
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.bookah.calendar.Texts
import dev.bookah.calendar.ui.MonthArt
import java.time.Month
import java.util.Locale

// The phone's side of the few things the shared screens cannot do themselves. The Windows program has a file with the same functions.

@Composable fun stringResource(@StringRes id: Int): String = androidx.compose.ui.res.stringResource(id)
@Composable fun stringResource(@StringRes id: Int, vararg args: Any): String = androidx.compose.ui.res.stringResource(id, *args)
@Composable fun pluralStringResource(@PluralsRes id: Int, count: Int): String = androidx.compose.ui.res.pluralStringResource(id, count)
@Composable fun pluralStringResource(@PluralsRes id: Int, count: Int, vararg args: Any): String = androidx.compose.ui.res.pluralStringResource(id, count, *args)

class ResTexts(private val res: Resources) : Texts {
    override val locale: Locale get() = res.configuration.locales[0]
    override fun get(id: Int, vararg args: Any): String = res.getString(id, *args)
    override fun plural(id: Int, n: Int): String = res.getQuantityString(id, n, n)
}

/** The words of the app in the current language, for code that is not a composable. */
@Composable
fun appTexts(): Texts {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration) { ResTexts(context.resources) }
}

@Composable fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)

@Composable
fun monthPicture(month: Month): ImageBitmap {
    val context = LocalContext.current
    return remember(month) { MonthArt.bitmap(context, MonthArt.resFor(month)) }
}

@Composable
fun highTextContrast(): Boolean {
    val context = LocalContext.current
    return remember { runCatching { Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false) }
}

/** The icons of the system bars follow the theme: light icons on a dark page, dark icons on a light page. */
@Composable
fun SystemBars(dark: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

/** Asks for the notification permission (Android 13 and later), or opens the app's notification settings. */
@Composable
fun AllowRemindersButton(onChanged: () -> Unit) {
    val context = LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { onChanged() }
    androidx.compose.material3.OutlinedButton({
        if (android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else context.startActivity(android.content.Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }) { androidx.compose.material3.Text(stringResource(dev.bookah.calendar.R.string.reminders_allow)) }
}

/** Settings that only the Windows program has. */
@Composable fun DeviceSettings() {}
