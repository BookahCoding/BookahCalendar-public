package dev.bookah.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bookah.calendar.*
import dev.bookah.calendar.platform.BackHandler
import kotlinx.coroutines.launch

/** Everything on the screen, for the phone and for the Windows program. */
@Composable
fun AppRoot(model: AppViewModel, state: UiState) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val desktop = LocalHost.current.isDesktop
    BoxWithConstraints {
    val sidebar = desktop && maxWidth >= 860.dp
    // Back closes the topmost thing: the drawer, then the event sheet, then the day page; otherwise the system leaves the app.
    BackHandler(enabled = drawer.isOpen || state.openTask != null || state.openEvent != null || state.settingsOpen || state.searchOpen || state.tasksOpen || state.openDay != null) {
        if (drawer.isOpen) scope.launch { drawer.close() } else model.back()
    }
    // a Surface sets the default text and icon colour for everything inside (otherwise black text on a dark page)
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
      androidx.compose.runtime.CompositionLocalProvider(dev.bookah.calendar.ui.LocalOpenSearch provides { model.openSearch(true) }, LocalSidebar provides sidebar) {
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (state.phase) {
            Phase.Loading -> {}
            Phase.SignedOut -> SignInScreen(state.signingIn, state.browserWaiting, state.signInError, model::signInWithBrowser, model::cancelBrowserSignIn, model::signIn)
            Phase.SignedIn -> SideMenu(
                sidebar,
                drawerContent = {
                    AppDrawer(
                        state,
                        onView = { model.showView(it); scope.launch { drawer.close() } },
                        onRefresh = { model.refresh(); scope.launch { drawer.close() } },
                        onToggle = model::setCalendarVisible,
                        onSettings = { model.openSettings(true); scope.launch { drawer.close() } },
                        onTasks = { model.openTasks(true); scope.launch { drawer.close() } },
                    )
                },
                drawerState = drawer,
                gesturesEnabled = state.openDay == null && !state.tasksOpen,
            ) {
                val openDay = state.openDay
                when {
                    state.searchOpen -> SearchScreen(state, onBack = { model.openSearch(false) }, onOpenEvent = model::openEvent)
                    state.settingsOpen -> SettingsScreen(state, onBack = { model.openSettings(false) }, onAddFeed = model::addFeed, onRemoveFeed = model::removeFeed, onSignOut = model::signOut, onTheme = model::setTheme, onAppearance = model::setAppearance, onPureBlack = model::setPureBlack, onWeekStart = model::setWeekStart, onSearchWeatherPlace = model::searchWeatherPlace, onChooseWeatherPlace = model::chooseWeatherPlace, onRemoveWeatherPlace = model::removeWeatherPlace, onCheckUpdates = model::checkUpdates)
                    state.tasksOpen -> dev.bookah.calendar.ui.TasksScreen(state, onBack = { model.openTasks(false) }, onOpenTask = model::openTask, onTick = model::tickTask, onMove = model::moveTask)
                    openDay != null -> DayListScreen(openDay, state, onBack = { model.openDay(null) }, onOpenEvent = model::openEvent, onOpenTask = model::openTask, onTick = model::tickTask)
                    state.view == ViewMode.Month -> MonthScreen(state, onMenu = { scope.launch { drawer.open() } }, onOpenDay = model::openDay, onGo = model::go)
                    state.view == ViewMode.Day || state.view == ViewMode.ThreeDays || state.view == ViewMode.Week -> androidx.compose.runtime.key(state.view) {
                        TimeGridScreen(
                            state, daysPerPage = when (state.view) { ViewMode.Day -> 1; ViewMode.ThreeDays -> 3; else -> 7 },
                            onMenu = { scope.launch { drawer.open() } }, onOpenEvent = model::openEvent,
                            onNewAt = { day, minutes -> model.openNewEvent(day, minutes) },
                            onOpenTask = model::openTask, onGo = model::go, onHourDp = model::setHourDp,
                        )
                    }
                    else -> ScheduleScreen(state, onMenu = { scope.launch { drawer.open() } }, onRefresh = model::refresh, onOpenEvent = model::openEvent, onOpenTask = model::openTask, onTick = model::tickTask, onGo = model::go)
                }
            }
        }
        // the "+" button: new event on today, or on the day whose page is open (not on the task pages: it makes events, never tasks)
        val showFab = state.phase == Phase.SignedIn && state.openEvent == null && state.openTask == null && state.editor == null &&
            !state.settingsOpen && !state.searchOpen && !state.tasksOpen
        if (showFab) NewEventButton(
            { model.openNewEvent(state.openDay ?: java.time.LocalDate.now()) },
            Modifier.align(androidx.compose.ui.Alignment.BottomEnd).safeDrawingPadding().padding(16.dp),
        )
        state.openEvent?.let { e ->
            PageFrame({ model.openEvent(null) }) { EventSheet(
                e, state.calendars.firstOrNull { it.id == e.calendarId }, model.editabilityOf(e), state.saving,
                onEdit = { model.openEdit(e) }, onDelete = { scope, people -> model.deleteEvent(e, scope, people) }, onDismiss = { model.openEvent(null) },
                onCopy = if (state.calendars.any { it.source == dev.bookah.calendar.data.Source.Nextcloud && it.editable && it.kind.holdsEvents }) ({ model.openCopy(e) }) else null,
            ) }
        }
        state.openTask?.let { t ->
            PageFrame({ model.openTask(null) }) { dev.bookah.calendar.ui.TaskPage(
                t, state.calendars.firstOrNull { it.id == t.calendarId },
                parentTitle = t.parentUid?.let { p -> state.allTasks.firstOrNull { it.uid == p }?.title },
                onDismiss = { model.openTask(null) },
                editability = state.taskEditability[t.key], saving = state.taskSaving == t.key, onMarkDone = { model.tickTask(t) },
                movability = state.taskMovability[t.key], onPickDay = { day -> model.moveTask(t, day) }, writing = state.taskSaving != null,
            ) }
        }
        // "Task done · Undo", "Task moved to <day> · Undo" (or what went wrong) above the "+" button, on every screen
        dev.bookah.calendar.ui.TaskBarHost(
            state.taskBar, undoSaving = state.taskSaving == UNDO_SAVING, onUndo = model::undoTaskBar, onDismiss = model::dismissTaskBar,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).safeDrawingPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = if (showFab) 88.dp else 16.dp),
        )
        state.editor?.let { editor ->
            PageFrame(null, tall = true) { EditEventScreen(
                editor, state, onClose = model::closeEditor, onCreate = model::createEvent, onSave = model::saveEdit,
                isSeries = editor is Editor.Existing && model.editabilityOf(editor.event) == dev.bookah.calendar.data.Editability.EditableSeries,
            ) }
        }
        state.conflict?.let { c ->
            val deleting = c.kind == PendingWrite.Kind.Delete
            androidx.compose.material3.AlertDialog(
                onDismissRequest = model::dismissConflict,
                title = { androidx.compose.material3.Text(dev.bookah.calendar.platform.stringResource(R.string.conflict_title)) },
                text = { androidx.compose.material3.Text(dev.bookah.calendar.platform.stringResource(if (deleting) R.string.conflict_delete_body else R.string.conflict_save_body)) },
                confirmButton = {
                    androidx.compose.material3.TextButton({ model.resolveConflict(true) }) {
                        androidx.compose.material3.Text(dev.bookah.calendar.platform.stringResource(if (deleting) R.string.conflict_delete_anyway else R.string.conflict_keep_mine))
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton({ model.resolveConflict(false) }) {
                        androidx.compose.material3.Text(dev.bookah.calendar.platform.stringResource(if (deleting) R.string.conflict_keep_it else R.string.conflict_use_theirs))
                    }
                },
            )
        }
        state.notice?.let { n ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = model::dismissNotice,
                text = { androidx.compose.material3.Text(n.resolve()) },
                confirmButton = { androidx.compose.material3.TextButton(model::dismissNotice) { androidx.compose.material3.Text(dev.bookah.calendar.platform.stringResource(R.string.event_ok)) } },
            )
        }
      }
      }
    }
    }
}

/** The menu: always there beside the page on a wide window, otherwise a drawer that slides in. */
@Composable
private fun SideMenu(always: Boolean, drawerContent: @Composable () -> Unit, drawerState: androidx.compose.material3.DrawerState, gesturesEnabled: Boolean, content: @Composable () -> Unit) {
    if (always) androidx.compose.material3.PermanentNavigationDrawer(drawerContent, content = content)
    else ModalNavigationDrawer(drawerContent, drawerState = drawerState, gesturesEnabled = gesturesEnabled, content = content)
}

/**
 * A page that lies over the calendar. On the phone it fills the screen; in a Windows window it is a card in the middle, and a click beside it
 * closes it when [onOutside] is given (never the form: what was typed would be lost).
 */
@Composable
private fun PageFrame(onOutside: (() -> Unit)?, tall: Boolean = false, page: @Composable () -> Unit) {
    if (!LocalHost.current.isDesktop) { page(); return }
    val quiet = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)).clickable(quiet, null) { onOutside?.invoke() }.padding(24.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Surface(
            Modifier.widthIn(max = 620.dp).heightIn(max = if (tall) 760.dp else 520.dp).fillMaxSize(), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), shadowElevation = 12.dp,
        ) { page() }
    }
}
