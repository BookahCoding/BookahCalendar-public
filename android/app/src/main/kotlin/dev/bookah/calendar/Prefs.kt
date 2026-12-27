package dev.bookah.calendar

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.bookah.calendar.design.Appearance
import dev.bookah.calendar.design.ThemeCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek

/** Choices that are not secrets: look and week start. (Secrets live in the Keystore vault.) */
data class Prefs(
    val themeId: String = ThemeCatalog.DEFAULT_ID,
    val appearance: Appearance = Appearance.System,
    /** Dark themes with a black page (easier on OLED screens). */
    val pureBlack: Boolean = false,
    /** First day of the week in Month (the design spec starts on Monday). */
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
    /** The view that was open last (a ViewMode name); the app opens on it again. */
    val view: String = "",
    /** The height of an hour in Day, 3 days and Week. */
    val hourDp: Float = 56f,
)

class PrefsStore(private val data: DataStore<Preferences>) {
    private val theme = stringPreferencesKey("theme")
    private val appearance = stringPreferencesKey("appearance")
    private val weekStart = intPreferencesKey("week_start")
    private val pureBlack = booleanPreferencesKey("pure_black")
    private val view = stringPreferencesKey("view")
    private val hourDp = intPreferencesKey("hour_dp")

    val flow: Flow<Prefs> = data.data.map { p ->
        Prefs(
            themeId = ThemeCatalog.get(p[theme] ?: ThemeCatalog.DEFAULT_ID).id,
            appearance = runCatching { Appearance.valueOf(p[appearance] ?: "") }.getOrDefault(Appearance.System),
            pureBlack = p[pureBlack] ?: false,
            weekStart = runCatching { DayOfWeek.of(p[weekStart] ?: 1) }.getOrDefault(DayOfWeek.MONDAY),
            view = p[view].orEmpty(),
            hourDp = (p[hourDp] ?: 56).toFloat(),
        )
    }

    suspend fun setTheme(id: String) = data.edit { it[theme] = ThemeCatalog.get(id).id }
    suspend fun setAppearance(a: Appearance) = data.edit { it[appearance] = a.name }
    suspend fun setView(name: String) = data.edit { it[view] = name }
    suspend fun setHourDp(dp: Float) = data.edit { it[hourDp] = dp.toInt() }
    suspend fun setPureBlack(on: Boolean) = data.edit { it[pureBlack] = on }
    suspend fun setWeekStart(d: DayOfWeek) = data.edit { it[weekStart] = d.value }
}
