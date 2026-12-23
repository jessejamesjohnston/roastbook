package dev.roastbook.app.ui.history

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dev.roastbook.app.R
import dev.roastbook.app.data.backup.BackupOff
import dev.roastbook.app.data.db.CoffeeState
import dev.roastbook.app.data.db.ExtractionSource
import dev.roastbook.app.data.db.HistorySort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The History list: rows, search, sort and the backup banner. The sheets it opens: [HistorySheetsTest]. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = HiltTestApplication::class)
class HistoryScreenTest : HistoryScreenHarness() {
    // Empty book, header, banner

    /**
     * With a keyboard attached, Android gives a window its default focus as it opens (and on the
     * first Tab when nothing holds focus), which reaches Compose as a search downward from the top
     * left. On a wide window that search prefers the search field, close to the left edge, over
     * the top bar's buttons at the far end, so those came last. Reading order starts at the top bar.
     */
    @Config(qualifiers = "w1280dp-h800dp")
    @Test fun aWindowsDefaultFocusIsTheTopBarNotTheSearchField() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        show(vm())
        waitForText("Harbor Fog")
        compose.runOnUiThread { compose.activity.window.decorView.restoreDefaultFocus() }
        compose.waitForIdle()
        val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config }
        assertTrue("focus went to $focused", focused.any { it.getOrElseNullable(SemanticsProperties.ContentDescription) { null } == listOf(str(R.string.insights_title)) })
    }

    /** Only the window's default focus and Tab are sent to Filters: selecting the search field focuses it. */
    @Config(qualifiers = "w1280dp-h800dp")
    @Test fun selectingTheSearchFieldStillFocusesIt() {
        insert("a") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test fun anEmptyBookShowsTheWelcomeAndNoBackupBanner() {
        show(vm())
        waitForText(str(R.string.history_empty_title))
        compose.onNodeWithText(str(R.string.history_empty_subtitle)).assertExists()
        compose.onNodeWithText(str(R.string.banner_no_folder)).assertDoesNotExist()
    }

    /** Nothing to search, sort, filter or compare yet: the title, Settings and the way to start. */
    @Test fun anEmptyBookShowsNoSearchSortFilterOrInsights() {
        show(vm())
        waitFor { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText(str(R.string.sort_recent)).assertDoesNotExist()
        compose.onNodeWithText(coffees(0)).assertDoesNotExist()
        for (gone in listOf(R.string.history_filters, R.string.insights_title)) {
            compose.onNodeWithContentDescription(str(gone)).assertDoesNotExist()
        }
        compose.onNodeWithContentDescription(str(R.string.history_settings)).assertExists()

        // The first coffee brings them all.
        insert("a") { copy(coffeeName = "Harbor Fog") }
        waitForText("Harbor Fog")
        compose.onNode(hasSetTextAction()).assertExists()
        compose.onNodeWithContentDescription(str(R.string.history_filters)).assertExists()
    }

    @Config(qualifiers = "w640dp-h300dp-land", fontScale = 1.3f)
    @Test fun inAShortWindowAnEmptyBooksOnlyButtonKeepsItsHeight() {
        show(vm())
        waitForText(str(R.string.history_empty_title))
        val button = compose.onNode(hasText(str(R.string.fab_add_coffee)) and hasClickAction()).performScrollTo()
        val height = with(compose.density) { button.fetchSemanticsNode().size.height.toDp() }
        assertTrue("$height", height >= 48.dp)
        button.performClick()
        assertEquals(1, adds)
    }

    // Native graphics: the default renderer measures text about one pixel a letter, and nothing would be squeezed.
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h740dp")
    @Test fun aLongRoasterNameLeavesClearInReach() {
        insert("a") { copy(roaster = "The Very Long Named Coffee Roasting Company of the Harbor", coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Harbor Fog")
        vm.setRoaster("The Very Long Named Coffee Roasting Company of the Harbor")
        waitForText("Showing:")
        val clear = compose.onNodeWithText(str(R.string.filter_clear_short))
        val width = with(compose.density) { clear.fetchSemanticsNode().size.width.toDp() }
        assertTrue("the whole word, not a sliver of it: $width", width >= 36.dp)
        clear.performClick()
        assertEquals(null, vm.filter.value.roaster)
    }

    @Config(qualifiers = "w480dp-h600dp")
    @Test fun onAWideWindowTheAddButtonHasARowOfItsOwnBelowEveryCoffee() {
        repeat(20) { i -> insert("c$i", at = 1_000L + i) { copy(coffeeName = "Coffee $i", extractionSource = ExtractionSource.OCR) } }
        show(vm(), pinnedAdd = true)
        waitForText("Coffee 19")
        val add = compose.onNode(hasText(str(R.string.fab_add_coffee)) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val rows = compose.onAllNodes(hasText("Coffee ", substring = true) and hasClickAction()).fetchSemanticsNodes()
        assertTrue(rows.size > 2)
        rows.forEach { row -> assertTrue("a coffee at ${row.boundsInRoot} under the button at $add", row.boundsInRoot.bottom <= add.top) }
    }

    @Test fun theHeaderCountsCoffeesAndHowManyAreLeftToRate() {
        insert("a") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("b", CoffeeState.RATED) { copy(coffeeName = "Copper Kettle", overall = 4f, extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText(str(R.string.history_count_to_rate, coffees(2), 1))
    }

    @Test fun aFullyRatedBookShowsOnlyTheCount() {
        insert("b", CoffeeState.RATED) { copy(coffeeName = "Copper Kettle", overall = 4f, extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Copper Kettle")
        compose.onNodeWithText(coffees(1)).assertExists()
    }

    @Test fun withNoBackupFolderTheBannerSaysSoAndOpensSettings() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        show(vm())
        waitForText(str(R.string.banner_no_folder))
        compose.onNodeWithText(str(R.string.banner_no_folder)).performClick()
        assertEquals(1, settings)
    }

    @Test fun aFolderThatNeverFinishedABackupStillAsksForOne() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        runBlocking { backupPrefs.setFolder("content://backups/tree") }
        show(vm())
        waitForText(str(R.string.banner_no_folder))
    }

    @Test fun aStaleBackupNamesHowManyDaysAgo() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        runBlocking {
            backupPrefs.setFolder("content://backups/tree")
            backupPrefs.recordSuccess(System.currentTimeMillis() - 5L * 24 * 60 * 60 * 1000 - 60_000, "roastbook.zip", 10, 1)
        }
        show(vm())
        waitForText(context.resources.getQuantityString(R.plurals.banner_no_backup, 5, 5))
    }

    @Test fun withBackupsOffTheBannerSaysSoAndLeadsToChoosingAFolder() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        runBlocking {
            backupPrefs.setFolder("content://backups/tree")
            // A recent backup doesn't make it safe: nothing will back up until a folder is chosen.
            backupPrefs.recordSuccess(System.currentTimeMillis(), "roastbook.zip", 10, 1)
            backupPrefs.folderUnusable("content://backups/tree", BackupOff.FOLDER_GONE)
        }
        show(vm())
        waitForText(str(R.string.banner_backup_off))
        compose.onNodeWithText(str(R.string.banner_no_folder)).assertDoesNotExist()
        compose.onAllNodesWithText(str(R.string.banner_back_up)).assertCountEquals(0)
        compose.onNodeWithText(str(R.string.settings_choose_folder)).assertExists()
        compose.onNodeWithText(str(R.string.banner_backup_off)).performClick()
        assertEquals(1, settings)
    }

    @Config(qualifiers = "w360dp-h740dp")
    @Test fun onASmallPhoneTheBackupsOffBannerIsOneLineWithRoomBeforeItsAction() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        runBlocking {
            backupPrefs.setFolder("content://backups/tree")
            backupPrefs.folderUnusable("content://backups/tree", BackupOff.FOLDER_GONE)
        }
        show(vm())
        waitForText(str(R.string.banner_backup_off))
        val lines = mutableListOf<TextLayoutResult>()
        val said = compose.onNodeWithText(str(R.string.banner_backup_off), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }.getBoundsInRoot()
        val action = compose.onNodeWithText(str(R.string.settings_choose_folder), useUnmergedTree = true).getBoundsInRoot()
        assertEquals(1, lines.single().lineCount)
        assertTrue("only ${action.left - said.right} between them", action.left - said.right >= 16.dp)
    }

    @Test fun choosingAFolderAgainTakesTheBackupsOffBannerAway() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        runBlocking {
            backupPrefs.setFolder("content://backups/tree")
            backupPrefs.folderUnusable("content://backups/tree", BackupOff.FOLDER_REFUSED)
        }
        show(vm())
        waitForText(str(R.string.banner_backup_off))
        runBlocking { backupPrefs.setFolder("content://backups/other") }
        waitForText(str(R.string.banner_no_folder))
        compose.onNodeWithText(str(R.string.banner_backup_off)).assertDoesNotExist()
    }

    @Test fun aRecentBackupShowsNoBanner() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        runBlocking {
            backupPrefs.setFolder("content://backups/tree")
            backupPrefs.recordSuccess(System.currentTimeMillis(), "roastbook.zip", 10, 1)
        }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNodeWithText(str(R.string.banner_no_folder)).assertDoesNotExist()
        compose.onAllNodesWithText(str(R.string.banner_back_up)).assertCountEquals(0)
    }

    @Test fun theAddButtonAndTheSettingsButtonCallBack() {
        insert("a") { copy(coffeeName = "Harbor Fog") }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNodeWithContentDescription(str(R.string.fab_add_coffee)).performClick()
        compose.onNodeWithContentDescription(str(R.string.history_settings)).performClick()
        assertEquals(1, adds)
        assertEquals(1, settings)
    }

    // Rows

    @Test fun aNamedCoffeeShowsItsNotesRoasterAndTheRateButton() {
        insert("c1") { copy(roaster = "Northwind", coffeeName = "Harbor Fog", tastingNotes = listOf("Cocoa", "Plum"), extractionSource = ExtractionSource.NANO) }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNodeWithText("Cocoa · Plum", substring = true).assertExists()
        compose.onNodeWithText("Northwind · ", substring = true).assertExists()
        compose.onNodeWithText(str(R.string.row_unrated_cta)).assertExists()
    }

    @Test fun aRatedCoffeeShowsItsScoreForTalkBackAndNoRateButton() {
        insert("c1", CoffeeState.RATED) { copy(roaster = "Larkmoor", coffeeName = "Ember Ridge", overall = 4.2f, extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Ember Ridge")
        compose.onNode(hasContentDescription(str(R.string.row_rating_description, "%.1f".format(4.2f)))).assertExists()
        compose.onNodeWithText(str(R.string.row_unrated_cta)).assertDoesNotExist()
    }

    @Test fun aCoffeeWithOnlyARoasterIsTitledByTheRoaster() {
        insert("c1") { copy(roaster = "Stillwick Roasters", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Stillwick Roasters")
        compose.onNodeWithText("Stillwick Roasters · ", substring = true).assertDoesNotExist()
    }

    @Test fun aCoffeeWithNothingReadIsUntitled() {
        insert("c1", CoffeeState.DRAFT) { copy(extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText(str(R.string.detail_untitled))
        compose.onNodeWithText(str(R.string.row_unrated_cta)).assertDoesNotExist()
    }

    @Test fun aFailedReadSaysSoAndOffersTheFix() {
        insert("c1") { copy(extractionSource = ExtractionSource.NONE) }
        show(vm())
        waitForText(str(R.string.row_extract_failed))
        compose.onNodeWithText(str(R.string.row_extract_failed_subtitle)).assertExists()
    }

    @Test fun aCoffeeBeingReadShowsTheReadingLinesAndItsPhotoCount() {
        insert("c1", CoffeeState.EXTRACTING)
        show(vm())
        waitForText(str(R.string.row_extracting))
        compose.onNodeWithText(str(R.string.row_extracting_subtitle)).assertExists()
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.photos, 0, 0) + " · " + str(R.string.row_just_now)).assertExists()
        compose.onNodeWithText(str(R.string.row_unrated_cta)).assertDoesNotExist()
    }

    @Test fun tappingARowOpensThatCoffee() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNodeWithText("Harbor Fog").performClick()
        assertEquals(listOf("c1"), opened)
    }

    @Test fun onlyTheCoffeeOpenBesideTheListIsMarkedSelected() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("c2") { copy(coffeeName = "Copper Kettle", extractionSource = ExtractionSource.OCR) }
        show(vm(), selectedId = "c2")
        waitForText("Copper Kettle")
        compose.onNodeWithText("Copper Kettle").assertIsSelected()
        compose.onNodeWithText("Harbor Fog").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
    }

    @Test fun inHighContrastTheSelectedCoffeeIsStillTheOnlySelectedOne() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("c2") { copy(coffeeName = "Copper Kettle", extractionSource = ExtractionSource.OCR) }
        show(vm(), selectedId = "c1", highContrast = true)
        waitForText("Copper Kettle")
        compose.onNodeWithText("Harbor Fog").assertIsSelected()
        compose.onNodeWithText("Copper Kettle").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
    }

    // Search and sort

    @Test fun searchNarrowsTheListAndSaysWhenNothingMatches() {
        insert("c1") { copy(roaster = "Northwind", coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("c2") { copy(roaster = "Larkmoor", coffeeName = "Copper Kettle", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Copper Kettle")
        compose.onNode(hasSetTextAction()).performTextInput("Harbor")
        waitGone("Copper Kettle")
        compose.onNodeWithText("Harbor Fog").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("zzz")
        waitForText(str(R.string.history_no_matches))
        compose.onNodeWithText(str(R.string.history_empty_title)).assertDoesNotExist()
    }

    @Test fun tappingASortChipSortsByItAndTappingAgainFlipsTheDirection() {
        insert("lo", CoffeeState.RATED, at = 2_000) { copy(coffeeName = "Low Tide", overall = 2f, extractionSource = ExtractionSource.OCR) }
        insert("hi", CoffeeState.RATED, at = 1_000) { copy(coffeeName = "High Noon", overall = 5f, extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("High Noon")
        fun top(name: String) = compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.top
        assertTrue("newest first by default", top("Low Tide") < top("High Noon"))
        // Each chip is a button, and the chosen one's state says its direction: Android offers a screen
        // reader no press on a radio button already chosen, and pressing this one turns the order round.
        fun chosen(label: Int, direction: Int) = compose.onNodeWithContentDescription(str(label)).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, str(R.string.sort_selected, str(direction))),
        ).assertHasClickAction()
        chosen(R.string.sort_recent, R.string.sort_descending)

        // A score (or price) sort names its direction by value, not by date.
        val overall = str(R.string.sort_overall)
        compose.onNodeWithContentDescription(overall).performClick()
        waitFor { top("High Noon") < top("Low Tide") }
        chosen(R.string.sort_overall, R.string.sort_value_descending).performClick()
        waitFor { top("Low Tide") < top("High Noon") }
        chosen(R.string.sort_overall, R.string.sort_value_ascending)
        assertEquals(HistorySort.OVERALL, vm.sort.value)
        assertFalse(vm.descending.value)
    }
}
