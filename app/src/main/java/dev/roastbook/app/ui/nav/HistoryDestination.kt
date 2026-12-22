package dev.roastbook.app.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import dev.roastbook.app.ui.detail.DetailScreen
import dev.roastbook.app.ui.detail.EditSessions
import dev.roastbook.app.ui.history.HistoryScreen
import dev.roastbook.app.ui.history.HistoryViewModel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier

/** The coffee open in the right-hand pane on a large screen, and whether it opened on the rating editor. */
internal class PaneSelection(id: MutableState<String?>, editRating: MutableState<Boolean>) {
    var id by id
    var editRating by editRating

    /** Nothing picked: a wide window goes back to the newest coffee. */
    fun clear() { id = null; editRating = false }

    fun open(coffeeId: String, onRatingEditor: Boolean = false) { id = coffeeId; editRating = onRatingEditor }
}

/**
 * The History destination: the list alone on a phone-sized window, or the list beside a coffee's
 * page when the window is wide enough for two panes. Until a coffee is picked, that page is the
 * newest coffee's, so half the window is never empty. A journal with no coffees has the whole window.
 */
@Composable
internal fun HistoryDestination(
    split: PaneSplit,
    /** A window from 600 dp wide, in one pane or two: the add button gets a row of its own. */
    wide: Boolean,
    selection: PaneSelection,
    sessions: EditSessions,
    onAdd: () -> Unit,
    onOpenPage: (id: String, editRating: Boolean) -> Unit,
    onSettings: () -> Unit,
    onInsights: () -> Unit,
    layoutSwitched: () -> Boolean,
) {
    val historyVm: HistoryViewModel = hiltViewModel()
    val empty by historyVm.empty.collectAsState()
    if (!split.twoPane || empty == true) {
        HistoryScreen(
            onAdd = onAdd,
            onOpen = { id -> onOpenPage(id, false) },
            onOpenRatingEditor = { id -> onOpenPage(id, true) },
            onSettings = onSettings,
            onInsights = onInsights,
            pinnedAdd = wide,
            vm = historyVm,
        )
        return
    }
    val latest by historyVm.newest.collectAsState()
    val filter by historyVm.filter.collectAsState()
    val newest = historyVm.newestShown(latest, filter)
    val shown = selection.id ?: newest
    // Editing the coffee that opened by itself picks it: the edit then travels with it when the
    // window changes, and a newer coffee never takes its place.
    val session by sessions.session.collectAsState()
    LaunchedEffect(session?.coffeeId, newest) {
        if (selection.id == null && session != null && session?.coffeeId == newest) selection.id = newest
    }
    // Back with a coffee picked returns the right pane to the newest one before it leaves the app.
    // When the picked one is the newest there is nothing to return to, and Back leaves at once.
    BackHandler(enabled = selection.id != null && selection.id != newest) { selection.clear() }
    // The open coffee can disappear under the pane: a restore that replaced the journal, say. Then
    // the pane shows the newest coffee, and an edit still open on the one that went has nothing
    // left to save into.
    selection.id?.let { open ->
        val present by remember(open) { historyVm.exists(open) }.collectAsState(initial = null)
        LaunchedEffect(open, present) {
            if (PaneRules.keepSelection(present)) return@LaunchedEffect
            if (sessions.forCoffee(open) != null) sessions.clear()
            if (selection.id == open) selection.clear()
        }
    }
    ListDetailPanes(
        split,
        list = {
            HistoryScreen(
                onAdd = onAdd,
                onOpen = { id -> selection.open(id) },
                onOpenRatingEditor = { id -> selection.open(id, onRatingEditor = true) },
                onSettings = onSettings,
                onInsights = onInsights,
                pinnedAdd = true,
                selectedId = shown,
                vm = historyVm,
            )
        },
        detail = {
            // Null only for the moment the newest coffee takes to load.
            if (shown == null) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {}
            else key(shown) {
                DetailScreen(
                    id = shown, editRating = selection.editRating, inPane = true, onBack = { selection.clear() },
                    layoutSwitched = layoutSwitched, onRatingRequestTaken = { selection.editRating = false },
                )
            }
        },
    )
}

/**
 * Moves the open coffee when the window changes between one and two panes (rotation, fold,
 * resize): a phone page becomes the right pane, the right pane becomes a phone page. An edit in
 * progress travels too (EditSessions); the page being torn down hands it over.
 */
@Composable
internal fun PaneHandOffEffect(twoPane: Boolean, nav: NavHostController, sessions: EditSessions, selection: PaneSelection) {
    LaunchedEffect(twoPane) {
        val entry = nav.currentBackStackEntry ?: return@LaunchedEffect
        if (twoPane) {
            if (entry.destination.hasRoute<Detail>()) {
                val route = entry.toRoute<Detail>()
                sessions.handingOver = true
                nav.popBackStack<History>(inclusive = false)
                selection.open(route.id)
            }
        } else {
            val id = selection.id
            if (id != null && entry.destination.hasRoute<History>()) {
                sessions.handingOver = true
                nav.navigate(Detail(id))
            }
            selection.clear()
        }
    }
}
