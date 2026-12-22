package dev.roastbook.app.ui.nav

import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dev.roastbook.app.HiltTestActivity
import dev.roastbook.app.R
import dev.roastbook.app.data.db.CoffeeDao
import dev.roastbook.app.data.db.CoffeeEntity
import dev.roastbook.app.data.db.CoffeeState
import dev.roastbook.app.data.db.ExtractionSource
import dev.roastbook.app.reminders.PendingActions
import dev.roastbook.app.ui.detail.EditSession
import dev.roastbook.app.ui.detail.EditSessions
import dev.roastbook.app.ui.insights.InsightsViewModel
import dev.roastbook.app.ui.theme.RoastbookTheme
import java.io.File
import java.time.Duration
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The app's navigation: where it starts, the notification and keyboard hand-offs, and the
 * phone page versus the list-and-pane layout, including a coffee moving between them when the
 * window changes. The host sits in a box of a chosen size inside a large window, so a test can
 * switch between one and two panes by resizing the box.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w1200dp-h900dp")
class NavHostTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    // Effects run as soon as they are launched (the v1 rule's behavior). These screens collect Room and
    // Paging flows that emit from other threads; under the v2 rule's queued default the polling
    // in waitFor never sees their results.
    @OptIn(ExperimentalCoroutinesApi::class)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<HiltTestActivity>(effectContext = UnconfinedTestDispatcher())

    @Inject lateinit var pending: PendingActions
    @Inject lateinit var dao: CoffeeDao

    private val context get() = compose.activity
    private fun str(id: Int, vararg args: Any) = context.getString(id, *args)

    private val shortcuts = MutableSharedFlow<Shortcut>(extraBufferCapacity = 1)
    private var size by mutableStateOf(PHONE)

    /** Answers the photo picker with one staged JPEG and any permission request with "granted". */
    private val registry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            val result: Any = when (contract) {
                is ActivityResultContracts.PickMultipleVisualMedia -> listOf(Uri.fromFile(jpeg()))
                else -> true
            }
            dispatchResult(requestCode, result)
        }
    }

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        hilt.inject()
    }

    private fun jpeg(): File = File(context.cacheDir, "picked.jpg").apply {
        outputStream().use { Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun insert(id: String, name: String, build: CoffeeEntity.() -> CoffeeEntity = { this }) = runBlocking {
        dao.insert(CoffeeEntity(id, 1_000, 1_000, 1_000, CoffeeState.LOGGED, roaster = "Northwind", coffeeName = name, extractionSource = ExtractionSource.OCR).build())
    }

    private fun host(showOnboarding: Boolean = false, window: DpSize = PHONE, keyboard: Boolean = true) {
        size = window
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry
            }) {
                RoastbookTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(size)) {
                        if (keyboard) RoastbookNavHost(pending, showOnboarding, shortcuts) else RoastbookNavHost(pending, showOnboarding)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Polls in real time (Room works on its own threads) while moving the main looper's clock on. */
    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            compose.waitForIdle()
            if (condition()) return
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met within 15 s")
            Thread.sleep(5)
        }
    }

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size
    private fun countDescribed(text: String) = compose.onAllNodes(hasContentDescription(text)).fetchSemanticsNodes().size
    private fun waitForText(text: String) = waitFor { count(text) > 0 }
    private fun waitGone(text: String) = waitFor { count(text) == 0 }

    /** The add button: a floating icon on a phone, a labeled button beside a page and on an empty journal. */
    private fun addButton() = (hasContentDescription(str(R.string.fab_add_coffee)) or hasText(str(R.string.fab_add_coffee))) and hasClickAction()
    private fun onHistory() = compose.onAllNodes(addButton()).fetchSemanticsNodes().isNotEmpty()
    /** How often [name] shows: once in the list, and again as the title of the page beside it. */
    private fun waitForPageOf(name: String) = waitFor { count(name) >= 2 }
    private fun onDetailPage() = countDescribed(str(R.string.detail_back)) > 0 && count(str(R.string.settings_title)) == 0
    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    private fun roasterField() = compose.onNode(hasSetTextAction() and hasText(str(R.string.field_roaster)))
    private fun editSessions() = ViewModelProvider(compose.activity)[EditSessions::class.java]

    // Start destination

    @Test fun theFirstStartShowsTheIntroAndHistoryReplacesIt() {
        host(showOnboarding = true)
        waitForText(str(R.string.onboarding_1_title))
        compose.onNodeWithText(str(R.string.onboarding_skip)).performClick()
        // The add button is there before the journal has been read; the empty title comes with the answer.
        waitForText(str(R.string.history_empty_title))
        assertEquals(true, onHistory())
        compose.onNodeWithText(str(R.string.onboarding_1_title)).assertDoesNotExist()
    }

    @Test fun laterStartsOpenOnHistoryEvenWithNoKeyboardShortcuts() {
        host(keyboard = false)
        waitFor { onHistory() }
        compose.onNodeWithText(str(R.string.onboarding_skip)).assertDoesNotExist()
    }

    // One pane

    @Test fun onAPhoneACoffeeOpensAsItsOwnPageAndBackReturns() {
        insert("c1", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        compose.onNodeWithText("Harbor Fog").performClick()
        waitFor { onDetailPage() }
        assertEquals(false, onHistory())
        compose.onNodeWithContentDescription(str(R.string.detail_back)).performClick()
        waitFor { onHistory() }
    }

    @Test fun settingsLeadsToTheLicensesAndEachBackButtonReturnsOneStep() {
        host()
        waitFor { onHistory() }
        compose.onNodeWithContentDescription(str(R.string.history_settings)).performClick()
        waitForText(str(R.string.settings_title))
        compose.onNodeWithText(str(R.string.settings_licenses), useUnmergedTree = true).performScrollTo().performClick()
        waitForText(str(R.string.licenses_intro))
        compose.onNode(hasText(str(R.string.app_name)) and hasText(str(R.string.licenses_own_license))).performClick()
        waitGone(str(R.string.licenses_intro))

        compose.onNodeWithContentDescription(str(R.string.detail_back)).performClick()
        waitForText(str(R.string.licenses_intro))
        compose.onNodeWithContentDescription(str(R.string.detail_back)).performClick()
        waitForText(str(R.string.settings_title))
        // Settings comes back scrolled to where it was; its bar scrolls with the page.
        compose.onNodeWithContentDescription(str(R.string.detail_back)).performScrollTo().performClick()
        waitFor { onHistory() }
    }

    @Test fun aRatingNotificationReturnsToHistoryAndOpensTheSheet() {
        insert("c1", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        compose.onNodeWithContentDescription(str(R.string.history_settings)).performClick()
        waitForText(str(R.string.settings_title))

        pending.rateCoffee.value = "c1"
        waitForText(str(R.string.rate_title))
        compose.onNodeWithText(str(R.string.settings_title)).assertDoesNotExist()
        assertNull("the request is consumed", pending.rateCoffee.value)
        assertNull(pending.showRatingSheet.value)
    }

    @Test fun addDetailsFromTheSheetOpensTheCoffeesPageOnAPhone() {
        insert("c1", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
        waitForText(str(R.string.rate_more))
        compose.onNodeWithText(str(R.string.rate_more)).performClick()
        waitFor { onDetailPage() }
    }

    @Test fun aCoffeeAddedOnAPhoneReturnsToHistoryAndAsksWhetherItWasTried() {
        host()
        waitFor { onHistory() }
        compose.onNode(addButton()).performClick()
        waitFor { countDescribed(str(R.string.add_library)) > 0 }
        compose.onNodeWithContentDescription(str(R.string.add_library)).performClick()
        waitFor { compose.onNodeWithContentDescription(str(R.string.add_done)).fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled).not() }
        compose.onNodeWithContentDescription(str(R.string.add_done)).performClick()
        waitForText(str(R.string.sheet_tried_title))
        waitFor { onHistory() }
        assertEquals(1, runBlocking { dao.count().first() })
    }

    // Keyboard shortcuts

    @Test fun shortcutsOpenAddAndSettingsFromHistory() {
        host()
        waitFor { onHistory() }
        shortcuts.tryEmit(Shortcut.NEW_COFFEE)
        waitFor { countDescribed(str(R.string.add_library)) > 0 }

        // Off History a shortcut does nothing.
        shortcuts.tryEmit(Shortcut.SETTINGS)
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.settings_title)).assertDoesNotExist()

        compose.onNodeWithContentDescription(str(R.string.detail_cancel)).performClick()
        waitFor { onHistory() }
        shortcuts.tryEmit(Shortcut.SETTINGS)
        waitForText(str(R.string.settings_title))
    }

    @Test fun shortcutsWaitWhileAnEditIsOpen() {
        host()
        waitFor { onHistory() }
        editSessions().start(EditSession("c1", "facts"))
        shortcuts.tryEmit(Shortcut.NEW_COFFEE)
        compose.waitForIdle()
        assertEquals(0, countDescribed(str(R.string.add_library)))
        assertEquals(true, onHistory())
    }

    @Test fun theUndoShortcutPutsARemovedPhotoBackWhileUndoIsOffered() {
        val remove = str(R.string.remove_photo, str(R.string.role_front))
        val removed = context.resources.getQuantityString(R.plurals.add_photos_removed, 1, 1)
        host()
        waitFor { onHistory() }
        // With nothing to undo, on History or on the capture screen, the shortcut does nothing.
        shortcuts.tryEmit(Shortcut.UNDO)
        compose.onNode(addButton()).performClick()
        waitFor { countDescribed(str(R.string.add_library)) > 0 }
        compose.onNodeWithContentDescription(str(R.string.add_library)).performClick()
        waitFor { countDescribed(remove) == 1 }
        shortcuts.tryEmit(Shortcut.UNDO)
        compose.waitForIdle()
        assertEquals(1, countDescribed(remove))

        compose.onNodeWithContentDescription(remove).performClick()
        waitForText(removed)
        assertEquals(0, countDescribed(remove))
        shortcuts.tryEmit(Shortcut.UNDO)
        waitFor { countDescribed(remove) == 1 }
        waitGone(removed)
        compose.onNodeWithText(str(R.string.add_photo_undo)).assertDoesNotExist()
    }

    // Two panes

    @Test fun aLargeScreenOpensOnTheNewestCoffeeAndShowsTheOnePicked() {
        insert("old", "Harbor Fog")
        insert("new", "Copper Kettle") { copy(loggedAt = 2_000) }
        host(window = WIDE)
        waitForPageOf("Copper Kettle")
        assertEquals(1, count("Harbor Fog"))
        compose.onNodeWithContentDescription(str(R.string.detail_back)).assertDoesNotExist()

        compose.onNodeWithText("Harbor Fog").performClick()
        waitForPageOf("Harbor Fog")
        assertEquals(1, count("Copper Kettle"))

        // Back returns to the newest one before it would leave the app.
        back()
        waitForPageOf("Copper Kettle")
    }

    @Test fun onALargeScreenWithNoCoffeesTheWholeWindowSaysHowToStart() {
        host(window = WIDE)
        waitForText(str(R.string.history_empty_title))
        val box = compose.onNodeWithText(str(R.string.history_empty_title)).fetchSemanticsNode().boundsInRoot
        val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals("centered in the window, not in half of it", window.center.x, box.center.x, 2f)
        compose.onNode(addButton()).performClick()
        waitFor { countDescribed(str(R.string.add_library)) > 0 }
    }

    @Test fun insightsOpensTheJournalOnTheCoffeesBehindAnAverage() {
        insert("a", "Harbor Fog") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 5f) }
        insert("b", "Copper Kettle") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 4f) }
        insert("c", "Quiet Harbor") { copy(state = CoffeeState.RATED, originCountry = "Peru", overall = 3f) }
        host()
        waitForText("Quiet Harbor")
        compose.onNodeWithContentDescription(str(R.string.insights_title)).performClick()
        waitFor { countDescribed(str(R.string.insights_row_description, "Ethiopia", "4.5", "2 rated")) > 0 }
        compose.onNodeWithContentDescription("Ethiopia", substring = true).performClick()
        waitForText(str(R.string.filter_showing, "Ethiopia"))
        waitGone("Quiet Harbor")
        assertEquals(1, count("Harbor Fog"))
        // Insights is behind the journal's back button no longer: it closed on the way here.
        compose.onNodeWithText(str(R.string.insights_title)).assertDoesNotExist()
    }

    @Test fun aFilterFromInsightsMovesThePageBesideTheListToo() {
        insert("k", "Copper Kettle") { copy(state = CoffeeState.RATED, originCountry = "Kenya", overall = 3f, loggedAt = 3_000) }
        insert("e1", "Harbor Fog") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 5f, loggedAt = 2_000) }
        insert("e2", "Quiet Harbor") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 4f) }
        host(window = WIDE)
        waitForPageOf("Copper Kettle")
        compose.onNodeWithText("Quiet Harbor").performClick()
        waitForPageOf("Quiet Harbor")
        compose.onNodeWithContentDescription(str(R.string.insights_title)).performClick()
        waitFor { countDescribed(str(R.string.insights_row_description, "Ethiopia", "4.5", "2 rated")) > 0 }
        compose.onNodeWithContentDescription("Ethiopia", substring = true).performClick()
        waitForPageOf("Harbor Fog")
        waitGone("Copper Kettle")
    }

    // Quick taps, and where the list stands on return

    @Test fun theAveragesAreReadyBeforeInsightsOpens() {
        insert("a", "Harbor Fog") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 5f) }
        host()
        waitForText("Harbor Fog")
        waitFor { ViewModelProvider(compose.activity)[InsightsViewModel::class.java].state.value?.insights?.rated == 1 }
        compose.onNodeWithContentDescription(str(R.string.insights_title)).performClick()
        compose.waitForIdle()
        waitForText(str(R.string.insights_no_favorite_title))
    }

    // Which way pages move

    private fun left(text: String): Float? = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.x

    /** Runs [change] frame by frame; returns how far each title stood from its resting place, where it stood off it. */
    private fun offsets(vararg rest: Pair<String, Float>, change: () -> Unit): Map<String, List<Float>> {
        compose.mainClock.autoAdvance = false
        val seen = rest.associate { it.first to mutableListOf<Float>() }
        change()
        repeat(30) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
            for ((text, x) in rest) left(text)?.let { if (kotlin.math.abs(it - x) > 0.5f) seen.getValue(text) += it - x }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return seen
    }

    @Test fun pagesOpenOneWayAndGoBackTheOther() {
        insert("a", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        val journal = str(R.string.app_name)
        val insights = str(R.string.insights_title)
        val journalRest = left(journal)!!
        compose.onNodeWithContentDescription(insights).performClick()
        waitForText(insights)
        val insightsRest = left(insights)!!
        fun moves(change: () -> Unit) = offsets(journal to journalRest, insights to insightsRest, change = change)

        val back = moves { back() }
        assertTrue("the journal comes in from the left: $back", back.getValue(journal).let { it.isNotEmpty() && it.all { x -> x < 0 } })
        assertTrue("Insights leaves to the right: $back", back.getValue(insights).let { it.isNotEmpty() && it.all { x -> x > 0 } })

        val open = moves { compose.onNodeWithContentDescription(insights).performClick() }
        assertTrue("Insights comes in from the right: $open", open.getValue(insights).let { it.isNotEmpty() && it.all { x -> x > 0 } })
        assertTrue("the journal leaves to the left: $open", open.getValue(journal).let { it.isNotEmpty() && it.all { x -> x < 0 } })
    }

    @Test fun aBackGestureDragsThePageTheWayTheFingerGoes() {
        insert("a", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        val journal = str(R.string.app_name)
        val insights = str(R.string.insights_title)
        val journalRest = left(journal)!!
        compose.onNodeWithContentDescription(insights).performClick()
        waitForText(insights)
        val rest = left(insights)!!
        val dispatcher = compose.activity.onBackPressedDispatcher
        for ((edge, sign) in listOf(BackEventCompat.EDGE_LEFT to 1, BackEventCompat.EDGE_RIGHT to -1)) {
            compose.runOnUiThread {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, edge))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 400f, 0.5f, edge))
            }
            waitFor { kotlin.math.abs(left(insights)!! - rest) > 20f }
            assertTrue("edge $edge moved ${left(insights)!! - rest}", (left(insights)!! - rest) * sign > 0)
            assertEquals("the page under it is still", journalRest, left(journal)!!, 0.5f)
            compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
            waitFor { left(insights) == rest }
        }
    }

    /** Two taps before the page has gone: a page on its way out still takes them. */
    private fun doubleTap(node: SemanticsNodeInteraction) {
        val tap = node.fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { tap(); tap() }
    }

    @Test fun aDoubleTapOpensAPageOnceAndADoubleTapOnItsArrowLeavesItOnce() {
        insert("a", "Harbor Fog") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 5f) }
        host()
        waitForText("Harbor Fog")
        for ((button, title) in listOf(R.string.insights_title to R.string.insights_title, R.string.history_settings to R.string.settings_title)) {
            doubleTap(compose.onNodeWithContentDescription(str(button)))
            waitForText(str(title))
            back()
            waitFor { onHistory() }
            compose.onNodeWithText(str(title)).assertDoesNotExist()

            compose.onNodeWithContentDescription(str(button)).performClick()
            waitForText(str(title))
            doubleTap(compose.onNodeWithContentDescription(str(R.string.detail_back)))
            waitFor { onHistory() }
            waitForText("Harbor Fog")
        }
        doubleTap(compose.onNodeWithText("Harbor Fog"))
        waitFor { onDetailPage() }
        back()
        waitFor { onHistory() && !onDetailPage() }
    }

    @Test fun insightsReturnsToTheListWhereItWasAndAChoiceStartsItFromTheTop() {
        repeat(20) { i -> insert("k$i", "Kenya $i") { copy(state = CoffeeState.RATED, originCountry = "Kenya", overall = 3f, loggedAt = 1_000L + i) } }
        repeat(12) { i -> insert("e$i", "Ethiopia $i") { copy(state = CoffeeState.RATED, originCountry = "Ethiopia", overall = 5f, loggedAt = 100L + i) } }
        host()
        waitForText("Kenya 19")
        fun titleTop() = compose.onNodeWithText(str(R.string.app_name)).fetchSemanticsNode().positionInRoot.y
        val atRest = titleTop()
        // As far as the header's buttons still show.
        compose.onNodeWithText("Kenya 19").performTouchInput { down(center); moveBy(Offset(0f, -viewConfiguration.touchSlop - 10f), 100); moveBy(Offset(0f, 0f), 200); up() }
        compose.waitForIdle()
        val scrolled = titleTop()
        assertTrue("$scrolled above $atRest", scrolled < atRest - 5f)

        compose.onNodeWithContentDescription(str(R.string.insights_title)).performClick()
        waitForText(str(R.string.insights_title))
        back()
        waitForText("Kenya 19")
        assertEquals("Back finds the list where it was", scrolled, titleTop(), 0.5f)

        compose.onNodeWithContentDescription(str(R.string.insights_title)).performClick()
        waitFor { countDescribed(str(R.string.insights_row_description, "Ethiopia", "5.0", "12 rated")) > 0 }
        compose.onNodeWithContentDescription("Ethiopia", substring = true).performClick()
        waitForText("Ethiopia 11")
        assertEquals("a choice shows its coffees from the top", atRest, titleTop(), 0.5f)
    }

    @Test fun backLeavesAtOnceWhenThePickedCoffeeIsTheNewest() {
        insert("old", "Harbor Fog")
        insert("new", "Copper Kettle") { copy(loggedAt = 2_000) }
        host(window = WIDE)
        waitForPageOf("Copper Kettle")
        compose.onAllNodesWithText("Copper Kettle")[0].performClick()
        compose.waitForIdle()
        assertEquals("nothing for Back to undo", false, compose.runOnUiThread { compose.activity.onBackPressedDispatcher.hasEnabledCallbacks() })
        compose.onNodeWithText("Harbor Fog").performClick()
        waitForPageOf("Harbor Fog")
        assertEquals(true, compose.runOnUiThread { compose.activity.onBackPressedDispatcher.hasEnabledCallbacks() })
    }

    @Test fun whenTheOpenCoffeeDisappearsThePaneShowsTheNewestAndItsEditIsDropped() {
        insert("c1", "Harbor Fog")
        insert("c2", "Copper Kettle") { copy(loggedAt = 2_000) }
        host(window = WIDE)
        waitForPageOf("Copper Kettle")
        compose.onNodeWithText("Harbor Fog").performClick()
        waitForPageOf("Harbor Fog")
        editSessions().start(EditSession("c1", "facts", drafts = mapOf("roaster" to "Larkmoor")))

        runBlocking { dao.delete(dao.get("c1")!!) }
        waitForPageOf("Copper Kettle")
        assertNull(editSessions().session.value)
    }

    @Test fun anEditOnAnotherCoffeeSurvivesTheOpenOneDisappearing() {
        insert("c1", "Harbor Fog")
        insert("c2", "Copper Kettle")
        insert("c3", "Quiet Harbor") { copy(loggedAt = 2_000) }
        host(window = WIDE)
        waitForPageOf("Quiet Harbor")
        compose.onNodeWithText("Harbor Fog").performClick()
        waitForPageOf("Harbor Fog")
        val other = EditSession("c2", "facts", drafts = mapOf("roaster" to "Larkmoor"))
        editSessions().start(other)

        runBlocking { dao.delete(dao.get("c1")!!) }
        waitForPageOf("Quiet Harbor")
        assertEquals(other, editSessions().session.value)
    }

    @Test fun editingTheCoffeeThatOpenedByItselfPicksItSoTheEditTravels() {
        insert("c1", "Harbor Fog")
        host(window = WIDE)
        waitForPageOf("Harbor Fog")
        compose.onNodeWithContentDescription(str(R.string.detail_edit_section, str(R.string.detail_facts))).performClick()
        waitFor { count(str(R.string.detail_save)) > 0 }
        roasterField().performTextReplacement("Larkmoor")

        // A coffee logged since doesn't take the page away from the edit.
        insert("c2", "Copper Kettle") { copy(loggedAt = 2_000) }
        waitForText("Copper Kettle")
        assertEquals("Larkmoor", editSessions().forCoffee("c1")?.drafts?.get("roaster"))

        size = PHONE
        waitFor { onDetailPage() }
        assertEquals("Larkmoor", editSessions().forCoffee("c1")?.drafts?.get("roaster"))
    }

    @Test fun addDetailsFromTheSheetOpensTheCoffeeBesideTheList() {
        insert("c1", "Harbor Fog")
        insert("c2", "Copper Kettle") { copy(state = CoffeeState.RATED, overall = 4f, loggedAt = 2_000) }
        host(window = WIDE)
        waitForPageOf("Copper Kettle")
        waitForText(str(R.string.row_unrated_cta))
        compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
        waitForText(str(R.string.rate_more))
        compose.onNodeWithText(str(R.string.rate_more)).performClick()
        waitForPageOf("Harbor Fog")
        compose.onNodeWithContentDescription(str(R.string.detail_back)).assertDoesNotExist()
    }

    @Test fun addDetailsAgainForTheCoffeeAlreadyBesideTheListOpensTheEditorAgain() {
        insert("c1", "Harbor Fog")
        host(window = WIDE)
        fun addDetails() {
            waitForText(str(R.string.row_unrated_cta))
            compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
            waitForText(str(R.string.rate_more))
            compose.onNodeWithText(str(R.string.rate_more)).performClick()
            waitForText(str(R.string.detail_save))
        }
        addDetails()
        // Closed with nothing chosen: the coffee stays unrated and open beside the list.
        compose.onNodeWithText(str(R.string.detail_cancel)).performClick()
        waitGone(str(R.string.detail_save))
        addDetails()
        assertEquals("c1", editSessions().session.value?.coffeeId)
    }

    @Test fun onALargeScreenAddAndSettingsStillNavigate() {
        host(window = WIDE)
        waitFor { onHistory() }
        compose.onNodeWithContentDescription(str(R.string.history_settings)).performClick()
        waitForText(str(R.string.settings_title))
        compose.onNodeWithContentDescription(str(R.string.detail_back)).performClick()
        waitFor { onHistory() }
        compose.onNode(addButton()).performClick()
        waitFor { countDescribed(str(R.string.add_library)) > 0 }
    }

    @Test fun aCoffeeAddedOnALargeScreenOpensBesideTheList() {
        host(window = WIDE)
        waitForText(str(R.string.history_empty_title))
        compose.onNode(addButton()).performClick()
        waitFor { countDescribed(str(R.string.add_library)) > 0 }
        compose.onNodeWithContentDescription(str(R.string.add_library)).performClick()
        waitFor { compose.onNodeWithContentDescription(str(R.string.add_done)).fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled).not() }
        compose.onNodeWithContentDescription(str(R.string.add_done)).performClick()
        waitForText(str(R.string.sheet_tried_title))
        waitGone(str(R.string.history_empty_title))
        compose.onNodeWithContentDescription(str(R.string.detail_more)).assertExists() // its page, beside the list
    }

    // The window changing between one and two panes

    @Test fun aCoffeePageMovesIntoTheRightPaneWhenTheWindowWidensAndBackWhenItNarrows() {
        insert("c1", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        compose.onNodeWithText("Harbor Fog").performClick()
        waitFor { onDetailPage() }

        size = WIDE
        waitFor { onHistory() }
        waitFor { count("Harbor Fog") >= 2 }
        compose.onNodeWithContentDescription(str(R.string.detail_back)).assertDoesNotExist()

        size = PHONE
        waitFor { onDetailPage() }
        compose.onNodeWithContentDescription(str(R.string.detail_back)).performClick()
        waitFor { onHistory() }
        // Back on the list, nothing is left picked: narrowing again stays on the list.
        size = WIDE
        waitForPageOf("Harbor Fog")
        size = PHONE
        waitFor { count("Harbor Fog") == 1 }
        assertEquals(true, onHistory())
    }

    @Test fun anOpenEditMovesWithTheCoffeeBetweenLayoutsWithoutBeingSavedOnTheWay() {
        insert("c1", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        compose.onNodeWithText("Harbor Fog").performClick()
        waitFor { onDetailPage() }
        compose.onNodeWithContentDescription(str(R.string.detail_edit_section, str(R.string.detail_facts))).performScrollTo().performClick()
        roasterField().performTextReplacement("Larkmoor")

        // Widening hands the edit to the dialog over both panes: still open, nothing written.
        size = WIDE
        waitFor { onHistory() && count("Harbor Fog") >= 2 }
        assertEquals("Larkmoor", editSessions().forCoffee("c1")?.drafts?.get("roaster"))
        waitFor { count(str(R.string.detail_save)) > 0 }
        assertEquals("Larkmoor", roasterField().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        assertEquals("Northwind", runBlocking { dao.get("c1")!!.roaster })

        // Narrowing hands it back to the phone page, still unsaved.
        size = PHONE
        waitFor { onDetailPage() && count(str(R.string.detail_save)) == 0 }
        assertEquals("Larkmoor", editSessions().forCoffee("c1")?.drafts?.get("roaster"))
        assertEquals("Larkmoor", roasterField().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        assertEquals("Northwind", runBlocking { dao.get("c1")!!.roaster })
    }

    @Test fun widenAndNarrowWithNothingOpenStaysOnTheList() {
        insert("c1", "Harbor Fog")
        host()
        waitForText("Harbor Fog")
        size = WIDE
        waitForPageOf("Harbor Fog")
        size = PHONE
        waitFor { count("Harbor Fog") == 1 }
        assertEquals(true, onHistory())
        compose.onNodeWithContentDescription(str(R.string.detail_back)).assertDoesNotExist()
    }

    private companion object {
        val PHONE = DpSize(400.dp, 800.dp)
        val WIDE = DpSize(1100.dp, 800.dp)
    }
}
