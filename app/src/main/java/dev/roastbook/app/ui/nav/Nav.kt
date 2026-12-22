package dev.roastbook.app.ui.nav

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.roastbook.app.reminders.PendingActions
import dev.roastbook.app.ui.add.AddScreen
import dev.roastbook.app.ui.detail.DetailScreen
import dev.roastbook.app.ui.detail.rememberEditSessions
import dev.roastbook.app.ui.onboarding.OnboardingScreen
import dev.roastbook.app.ui.settings.LicenseTextScreen
import dev.roastbook.app.ui.settings.LicensesScreen
import dev.roastbook.app.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.Serializable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.roastbook.app.ui.insights.InsightsScreen
import dev.roastbook.app.ui.insights.InsightsViewModel

/**
 * Type-safe navigation routes, one per screen. [History] can carry a just-added coffee whose "Have
 * you tried it yet?" sheet should open; [Detail] can open straight into the rating editor.
 */
@Serializable data class History(val triedSheetFor: String? = null)
@Serializable object Add
@Serializable data class Detail(val id: String, val editRating: Boolean = false)
@Serializable object Settings
@Serializable object Insights
@Serializable object Onboarding
/** The intro again, from Settings; it returns to Settings when it ends. */
@Serializable object IntroReplay
@Serializable object Licenses
/** A license page: [sections] of the license texts joined by ";", or the third-party notices when blank. */
@Serializable data class LicenseText(val title: String, val sections: String = "")

/** Hardware-keyboard shortcuts the activity forwards (Ctrl+N, Ctrl+comma, Ctrl+Z). */
enum class Shortcut { NEW_COFFEE, SETTINGS, UNDO }

/**
 * The app's navigation graph, with History as the root of the back stack (after onboarding on a
 * first start). Also routes a reminder tap back to History's rating sheet, handles keyboard
 * shortcuts on History when no edit is open (undo goes to the capture screen instead), and lays out
 * one or two panes by window size.
 */
@Composable
fun RoastbookNavHost(pending: PendingActions, showOnboarding: Boolean, shortcuts: Flow<Shortcut> = emptyFlow()) {
    val nav = rememberNavController()
    val sessions = rememberEditSessions()
    // Large screens: the coffee open in the right-hand pane. Saved, so it survives rotation and folds.
    val selectedId = rememberSaveable { mutableStateOf<String?>(null) }
    val selectedEditRating = rememberSaveable { mutableStateOf(false) }
    val selection = remember { PaneSelection(selectedId, selectedEditRating) }
    // The averages live as long as the window and are worked out while the journal shows, so Insights
    // opens with its answer instead of an empty page.
    val insights: InsightsViewModel = hiltViewModel()
    LaunchedEffect(insights) { insights.state.collect {} }

    // A notification tap can land while the app sits on Detail, Add or Settings: return to History
    // (always the root of the stack), then hand History's ViewModel the sheet request.
    LaunchedEffect(nav) {
        pending.rateCoffee.collect { id ->
            if (id != null) {
                pending.rateCoffee.value = null
                nav.popBackStack<History>(inclusive = false)
                pending.showRatingSheet.value = id
            }
        }
    }
    LaunchedEffect(nav) {
        shortcuts.collect { s ->
            val onHistory = nav.currentBackStackEntry?.destination?.hasRoute<History>() == true
            if (!onHistory || sessions.session.value != null) return@collect
            when (s) {
                Shortcut.NEW_COFFEE -> nav.navigate(Add)
                Shortcut.SETTINGS -> nav.navigate(Settings)
                Shortcut.UNDO -> Unit // the capture screen's own: it collects the same flow
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = rememberPaneSplit(maxWidth, maxHeight)
        val twoPane by rememberUpdatedState(split.twoPane)

        PaneHandOffEffect(split.twoPane, nav, sessions, selection)

        val motion = rememberPageMotion()
        NavHost(
            navController = nav, startDestination = if (showOnboarding) Onboarding else History(),
            // A saved coffee returns to a new journal page, so it moves as Back does.
            enterTransition = { if (initialState.destination.hasRoute<Add>()) motion.back else motion.open },
            exitTransition = { if (initialState.destination.hasRoute<Add>()) motion.backOver else motion.openUnder },
            popEnterTransition = { motion.back }, popExitTransition = { motion.backOver },
            predictivePopEnterTransition = { motion.gestureUnder }, predictivePopExitTransition = { edge -> motion.gestureOver(edge) },
        ) {
            composable<Onboarding> { entry ->
                // The intro shows once, on the first start; History replaces it.
                OnboardingScreen(onDone = { nav.from(entry) { navigate(History()) { popUpTo<Onboarding> { inclusive = true } } } })
            }
            composable<History> { entry ->
                HistoryDestination(
                    split, wide = maxWidth >= PaneRules.MEDIUM, selection, sessions,
                    onAdd = { nav.from(entry) { navigate(Add) } },
                    onOpenPage = { id, editRating -> nav.from(entry) { navigate(Detail(id, editRating = editRating)) } },
                    onSettings = { nav.from(entry) { navigate(Settings) } },
                    onInsights = { nav.from(entry) { navigate(Insights) } },
                    layoutSwitched = { !twoPane },
                )
            }
            composable<Add> { entry ->
                AddScreen(
                    shortcuts = shortcuts,
                    onCancel = { nav.leave(entry) },
                    onCreated = { id ->
                        // On a large screen the new coffee opens beside the list straight away.
                        if (twoPane) selection.open(id)
                        nav.navigate(History(triedSheetFor = id)) { popUpTo<History> { inclusive = true } }
                    },
                )
            }
            composable<Insights> { entry ->
                InsightsScreen(
                    onBack = { nav.leave(entry) },
                    vm = insights,
                    onShowCoffees = {
                        // The page beside the list follows the coffees just chosen, not one picked before.
                        selection.clear()
                        nav.popBackStack<History>(inclusive = false)
                    },
                )
            }
            composable<Settings> { entry ->
                SettingsScreen(
                    onBack = { nav.leave(entry) },
                    onLicenses = { nav.from(entry) { navigate(Licenses) } },
                    onReplayIntro = { nav.from(entry) { navigate(IntroReplay) } },
                )
            }
            composable<IntroReplay> { entry ->
                OnboardingScreen(onDone = { nav.leave(entry) })
            }
            composable<Licenses> { entry ->
                LicensesScreen(
                    onBack = { nav.leave(entry) },
                    onOpen = { title, sections -> nav.from(entry) { navigate(LicenseText(title, sections.joinToString(";"))) } },
                )
            }
            composable<LicenseText> { entry ->
                val route = entry.toRoute<LicenseText>()
                LicenseTextScreen(route.title, route.sections.split(';').filter { it.isNotBlank() }, onBack = { nav.leave(entry) })
            }
            composable<Detail> { entry ->
                val route = entry.toRoute<Detail>()
                // In a two-pane window this page is about to move into the right pane (the effect
                // above pops it). Composing it for that one frame would let it claim, then commit,
                // an edit that should carry over, so it stays empty until then.
                if (!split.twoPane) {
                    DetailScreen(id = route.id, editRating = route.editRating, onBack = { nav.leave(entry) }, layoutSwitched = { twoPane })
                }
            }
        }
    }
}

/**
 * Goes on from [entry]'s page only while it is the current one. A page still takes taps while it is on
 * its way out, so the second tap of a quick double tap would otherwise open the same page twice, or go
 * back twice and leave the app with no page at all.
 */
private inline fun NavHostController.from(entry: NavBackStackEntry, go: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == entry.id) go()
}

private fun NavHostController.leave(entry: NavBackStackEntry) = from(entry) { popBackStack() }
