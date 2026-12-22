package dev.roastbook.app.ui.history

import android.Manifest
import android.os.Looper
import java.time.Duration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dev.roastbook.app.R
import dev.roastbook.app.data.db.CoffeeState
import dev.roastbook.app.data.db.DateRange
import dev.roastbook.app.data.db.ExtractionSource
import dev.roastbook.app.ui.components.PermissionAsks
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config

/** The sheets the History list opens: filters, the rating, and "Have you tried it yet?". */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = HiltTestApplication::class)
class HistorySheetsTest : HistoryScreenHarness() {
    // Filters

    @Test fun whileNoCoffeeHasADetailItsPickerSaysNoneYet() {
        insert("a") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        openFilters()
        // Where it came from, roaster, country, process and roast level.
        compose.onAllNodesWithText(str(R.string.filter_none_yet)).assertCountEquals(5)
        compose.onNodeWithText(str(R.string.filter_clear)).assertDoesNotExist()
    }

    @Test fun theUnratedFilterNarrowsTheListAndTheHeaderNamesIt() {
        insert("a") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("b", CoffeeState.RATED) { copy(coffeeName = "Copper Kettle", overall = 4f, extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Copper Kettle")
        openFilters()
        compose.onNodeWithText(str(R.string.filter_unrated)).performClick()
        waitGone("Copper Kettle")
        compose.onNodeWithText(str(R.string.filter_showing, str(R.string.filter_unrated))).assertExists()
        assertTrue(vm.filter.value.unratedOnly)

        // Clear, inside the sheet, lifts it again.
        compose.onNodeWithText(str(R.string.filter_clear)).performScrollTo().performClick()
        waitForText("Copper Kettle")
        assertFalse(vm.filter.value.isActive)
    }

    // A tall window, so every row is composed and a row missing after filtering was filtered out.
    @Config(qualifiers = "w400dp-h1600dp")
    @Test fun buyAgainAndADateRangeShowInTheHeaderAndClearFromIt() {
        val now = System.currentTimeMillis()
        insert("a", CoffeeState.RATED, at = now) {
            copy(coffeeName = "Harbor Fog", overall = 4f, buyAgain = true, extractionSource = ExtractionSource.OCR)
        }
        // Each of these fails exactly one of the two filters.
        insert("old", CoffeeState.RATED, at = now - 400L * 24 * 60 * 60 * 1000) {
            copy(coffeeName = "Copper Kettle", overall = 4f, buyAgain = true, extractionSource = ExtractionSource.OCR)
        }
        insert("meh", CoffeeState.RATED, at = now) {
            copy(coffeeName = "Salt Flats", overall = 2f, buyAgain = false, extractionSource = ExtractionSource.OCR)
        }
        val vm = vm()
        show(vm)
        listOf("Harbor Fog", "Copper Kettle", "Salt Flats").forEach { waitForText(it) }
        openFilters()
        compose.onNodeWithText(str(R.string.filter_buy_again)).performClick()
        compose.onNodeWithText(str(R.string.filter_date_30)).performClick()
        waitForText(str(R.string.filter_showing, str(R.string.filter_buy_again) + " · " + str(R.string.filter_date_30)))
        assertTrue(vm.filter.value.buyAgainOnly)
        assertEquals(DateRange.DAYS_30, vm.filter.value.dateRange)
        waitGone("Copper Kettle")
        waitGone("Salt Flats")
        compose.onNodeWithText("Harbor Fog").assertExists()

        compose.onNodeWithText(str(R.string.filter_clear_short)).performClick()
        waitFor { !vm.filter.value.isActive }
        compose.onNodeWithText(coffees(3)).assertExists()
    }

    /**
     * On a laptop window (1040 x 700 dp, as Roastbook declares) and shorter, and on a small phone, the
     * filter sheet's last row, the date chips, can be brought fully inside the window.
     */
    private fun theLastDateChipIsReachable() {
        insert("a") { copy(roaster = "Northwind", coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        openFilters()
        compose.waitForIdle()
        val last = compose.onNodeWithText(str(R.string.filter_date_year), useUnmergedTree = true)
        last.performScrollTo()
        compose.waitForIdle()
        val chip = last.fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
        val window = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().maxOf { it.size.height }
        assertTrue("the last chip ends inside the window: $chip <= $window", chip <= window + 1f)
    }

    @Config(qualifiers = "w1040dp-h700dp")
    @Test fun onALaptopWindowTheFilterSheetsLastRowIsReachable() = theLastDateChipIsReachable()

    @Config(qualifiers = "w1040dp-h480dp")
    @Test fun inAShortWindowTheFilterSheetsLastRowIsReachable() = theLastDateChipIsReachable()

    @Config(qualifiers = "w360dp-h560dp")
    @Test fun onASmallPhoneTheFilterSheetsLastRowIsReachable() = theLastDateChipIsReachable()

    /** Every row of the filter sheet reads in one style, and each date choice is a chip, spaced alike. */
    @Config(qualifiers = "w400dp-h1600dp")
    @Test fun theFilterSheetsRowsShareOneStyleAndEveryDateChoiceIsAChip() {
        insert("a") { copy(roaster = "Northwind", coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        openFilters()
        fun size(text: String): Float {
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layout)
            return layout.single().layoutInput.style.fontSize.value
        }
        assertEquals("Date reads like the other rows", size(str(R.string.field_roaster)), size(str(R.string.filter_logged)))
        assertEquals(size(str(R.string.filter_unrated)), size(str(R.string.filter_logged)))
        val chips = DateRange.entries.map { str(it.label()) }
        // Each choice, "Any time" included, is a selectable chip (one of several: a radio button).
        for (label in chips) {
            compose.onNode(hasText(label) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,
                androidx.compose.ui.semantics.Role.RadioButton)).assertExists()
        }
        compose.onNode(hasText(str(R.string.filter_date_any)) and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)).assertIsSelected()
        // The chips sit the same distance apart.
        val bounds = chips.map { label ->
            compose.onNode(hasText(label) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,
                androidx.compose.ui.semantics.Role.RadioButton)).fetchSemanticsNode().boundsInRoot
        }
        // A chip narrower than its 48dp touch target sits centered in a 48dp slot; the gaps are between slots.
        val target = 48 * context.resources.displayMetrics.density
        fun slot(r: androidx.compose.ui.geometry.Rect): Pair<Float, Float> {
            val pad = maxOf(0f, (target - r.width) / 2)
            return (r.left - pad) to (r.right + pad)
        }
        val gaps = bounds.zipWithNext().filter { (a, b) -> a.top == b.top }.map { (a, b) -> slot(b).first - slot(a).second }
        assertTrue("gaps $gaps bounds $bounds", gaps.isNotEmpty() && gaps.all { kotlin.math.abs(it - gaps.first()) <= 1f })
    }

    /**
     * Escape closes a sheet however it was opened and wherever focus sits: opened with a tap,
     * nothing in it holds focus; opened from the keyboard, focus is on the drag handle; or on a row
     * after Tab. The keys go to the sheet's own window, as a keyboard's do. Escape is taken only
     * bare and only on its way up: Shift+Escape and the press alone leave the sheet open, and Tab
     * still reaches the sheet's content and moves focus. [open] opens the sheet for "tap", "enter"
     * or "row"; [title] is text only the sheet shows; [closed] checks what closing it left behind.
     */
    private fun escapeClosesEachWay(title: String, open: (way: String) -> Unit, closed: () -> Unit) {
        for (way in listOf("tap", "enter", "row")) {
            // A tap puts the device in touch mode, where opening a sheet focuses nothing in it.
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(way == "tap")
            open(way)
            waitForText(title)
            val sheet = ShadowDialog.getLatestDialog()
            fun send(action: Int, code: Int, meta: Int = 0) = compose.runOnUiThread {
                sheet.dispatchKeyEvent(android.view.KeyEvent(0, 0, action, code, 0, meta))
            }
            // Unmerged: a row that merges its parts (a score row) reports focus on the part that holds it.
            fun focusedInSheet() = compose.onAllNodes(isFocused() and hasAnyAncestor(isDialog()), useUnmergedTree = true).fetchSemanticsNodes().map { it.id }
            if (way == "row") {
                val before = focusedInSheet()
                send(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_TAB)
                send(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_TAB)
                compose.waitForIdle()
                assertTrue("Tab did not move focus in the sheet: $before", focusedInSheet().let { it.isNotEmpty() && it != before })
            }
            assertEquals("focus in the sheet after $way", way != "tap", focusedInSheet().isNotEmpty())
            // Lets any slide a key started run to its end, then checks the sheet is still there.
            fun assertStillOpen(after: String) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000))
                compose.waitForIdle()
                assertTrue("$after closed the sheet after $way", compose.onAllNodes(hasText(title, substring = true)).fetchSemanticsNodes().isNotEmpty())
            }
            send(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ESCAPE, android.view.KeyEvent.META_SHIFT_ON)
            send(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ESCAPE, android.view.KeyEvent.META_SHIFT_ON)
            assertStillOpen("Shift+Escape")
            send(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ESCAPE)
            assertStillOpen("Escape's press, before the key came up,")
            send(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ESCAPE)
            try { waitGone(title) } catch (e: AssertionError) { throw AssertionError("Escape left the sheet open after $way", e) }
            closed()
        }
    }

    /**
     * A second Escape while the sheet slides away starts a new slide, which cuts the first one
     * short. The sheet closes only when a slide ends with it hidden, as Material's own dismiss does:
     * a slide cut short (by that Escape, or by a finger that catches the sheet) closes nothing. The
     * clock is held so the check runs mid-slide. [isOpen] reads the screen's record that the sheet
     * is open.
     */
    private fun aCutShortSlideClosesNothing(title: String, open: () -> Unit, isOpen: () -> Boolean) {
        open()
        waitForText(title)
        val sheet = ShadowDialog.getLatestDialog()
        fun escape() = compose.runOnUiThread {
            sheet.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ESCAPE))
            sheet.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ESCAPE))
        }
        compose.mainClock.autoAdvance = false
        try {
            escape()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            escape()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            assertTrue("the sheet closed when its first slide was cut short", isOpen())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        // The second slide runs to the end and closes it.
        waitGone(title)
        assertFalse(isOpen())
    }

    @Test fun theFilterSheetClosesOnlyWhenItsSlideEnds() {
        insert("a") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        val title = str(R.string.filter_title)
        aCutShortSlideClosesNothing(title, open = { openFilters() },
            isOpen = { compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty() })
    }

    @Test fun theRatingSheetClosesOnlyWhenItsSlideEnds() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Harbor Fog")
        aCutShortSlideClosesNothing(str(R.string.rate_title),
            open = { compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick() },
            isOpen = { vm.ratingTarget.value != null })
    }

    @Test fun theTriedQuestionClosesOnlyWhenItsSlideEnds() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        val vm = vm(triedSheetFor = "c1")
        show(vm)
        aCutShortSlideClosesNothing(str(R.string.sheet_tried_title), open = {}, isOpen = { vm.triedSheetFor.value != null })
    }

    /** Taps [node], or focuses it and presses Enter, as [way] says. */
    private fun tapOrEnter(node: androidx.compose.ui.test.SemanticsNodeInteraction, way: String) {
        if (way == "tap") node.performClick() else {
            node.requestFocus()
            node.performKeyInput { pressKey(Key.Enter) }
        }
    }

    @Test fun escapeClosesTheFilterSheetWithNothingFocusedOnTheDragHandleOrOnARow() {
        insert("a") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        escapeClosesEachWay(
            str(R.string.filter_title),
            open = { way -> tapOrEnter(compose.onNodeWithContentDescription(str(R.string.history_filters)), way) },
            closed = { compose.onNodeWithText("Harbor Fog").assertExists() },
        )
    }

    @Test fun theRoasterPickerListsTheBooksRoastersAndAnyLiftsIt() {
        insert("a") { copy(roaster = "Northwind", coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("b") { copy(roaster = "Sable & Rye", coffeeName = "Copper Kettle", extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Copper Kettle")
        openFilters()
        compose.onNodeWithText(str(R.string.field_roaster)).performClick()
        lastWithText("Sable & Rye").performClick()
        waitFor { vm.filter.value.roaster == "Sable & Rye" }
        waitGone("Harbor Fog")
        compose.onNodeWithText(str(R.string.filter_showing, "Sable & Rye")).assertExists()

        compose.onNodeWithText(str(R.string.field_roaster)).performClick()
        lastWithText(str(R.string.filter_any)).performClick()
        waitFor { vm.filter.value.roaster == null }
        waitForText("Harbor Fog")
    }

    @Config(qualifiers = "w400dp-h1600dp")
    @Test fun originProcessAndSourcePickersFilterByWhatTheBookHolds() {
        insert("a") { copy(roaster = "Larkmoor", coffeeName = "Harbor Fog", originCountry = "Kenya", process = "Washed", extractionSource = ExtractionSource.OCR) }
        // Each of these fails exactly one of the three filters: origin, process, source.
        insert("b") { copy(roaster = "Larkmoor", coffeeName = "Copper Kettle", originCountry = "Brazil", process = "Washed", extractionSource = ExtractionSource.OCR) }
        insert("c") { copy(roaster = "Larkmoor", coffeeName = "Salt Flats", originCountry = "Kenya", process = "Natural", extractionSource = ExtractionSource.OCR) }
        insert("d") { copy(roaster = "Larkmoor", coffeeName = "Night Owl", originCountry = "Kenya", process = "Washed", extractionSource = ExtractionSource.OCR) }
        runBlocking { listOf("a", "b", "c").forEach { repo.setSource(it, "Market stall") } }
        val vm = vm()
        show(vm)
        listOf("Harbor Fog", "Copper Kettle", "Salt Flats", "Night Owl").forEach { waitForText(it) }
        openFilters()

        fun pick(label: Int, value: String) {
            compose.onNodeWithText(str(label)).performClick()
            lastWithText(value).performClick()
            compose.waitForIdle()
        }
        pick(R.string.field_origin_country, "Kenya")
        pick(R.string.field_process, "Washed")
        pick(R.string.filter_source, "Market stall")
        waitFor { vm.filter.value.sourceId != null }
        assertEquals("Kenya", vm.filter.value.originCountry)
        assertEquals("Washed", vm.filter.value.process)
        waitGone("Copper Kettle")
        waitGone("Salt Flats")
        waitGone("Night Owl")
        compose.onNodeWithText("Harbor Fog").assertExists()
        waitForText(str(R.string.filter_showing, "Market stall · Kenya · Washed"))
    }

    // The rating sheet from a row

    @Test fun theRateButtonOpensTheSheetAndSavingRatesTheCoffee() {
        insert("c1") { copy(coffeeName = "Harbor Fog", aroma = 4, flavor = 5, finish = 3, extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Harbor Fog")
        compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
        waitForText(str(R.string.rate_title))
        compose.onNodeWithText(str(R.string.rate_save)).performClick()
        waitFor { row("c1")?.state == CoffeeState.RATED }
        assertEquals(4f, row("c1")!!.overall!!, 0.001f)
        // The sheet closes on its own after the reaction.
        compose.mainClock.advanceTimeBy(2_000)
        waitFor { vm.ratingTarget.value == null }
    }

    @Test fun cancelClosesTheSheetWithoutRating() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Harbor Fog")
        compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
        waitForText(str(R.string.rate_title))
        compose.onNodeWithText(str(R.string.detail_cancel)).performClick()
        waitGone(str(R.string.rate_title))
        assertEquals(CoffeeState.LOGGED, row("c1")!!.state)
    }

    @Test fun escapeClosesTheRatingSheetWithoutRatingWithNothingFocusedOnTheDragHandleOrOnARow() {
        insert("c1") { copy(coffeeName = "Harbor Fog", aroma = 4, flavor = 4, finish = 4, extractionSource = ExtractionSource.OCR) }
        val vm = vm()
        show(vm)
        waitForText("Harbor Fog")
        escapeClosesEachWay(
            str(R.string.rate_title),
            open = { way -> tapOrEnter(compose.onNodeWithText(str(R.string.row_unrated_cta)), way) },
            closed = {
                waitFor { vm.ratingTarget.value == null }
                assertEquals(CoffeeState.LOGGED, row("c1")!!.state)
            },
        )
    }

    @Test fun addDetailsWithAnIncompleteRatingHandsTheDraftToTheEditorWithoutSaving() {
        insert("c1") { copy(coffeeName = "Harbor Fog", aroma = 4, extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
        waitForText(str(R.string.rate_more))
        compose.onNodeWithText(str(R.string.rate_more)).performClick()
        waitFor { ratingEditorOpened == listOf("c1") }
        assertEquals("c1", pending.ratingDraft.value?.coffeeId)
        assertEquals(4, pending.ratingDraft.value?.draft?.aroma)
        assertEquals(CoffeeState.LOGGED, row("c1")!!.state)
        waitGone(str(R.string.rate_title))
    }

    @Test fun addDetailsWithACompleteRatingSavesItFirst() {
        insert("c1") { copy(coffeeName = "Harbor Fog", aroma = 4, flavor = 4, finish = 4, extractionSource = ExtractionSource.OCR) }
        show(vm())
        waitForText("Harbor Fog")
        compose.onNodeWithText(str(R.string.row_unrated_cta)).performClick()
        waitForText(str(R.string.rate_more))
        compose.onNodeWithText(str(R.string.rate_more)).performClick()
        waitFor { row("c1")?.state == CoffeeState.RATED }
        assertEquals(listOf("c1"), ratingEditorOpened)
        assertNotNull(pending.ratingDraft.value)
    }

    // "Have you tried it yet?"

    private fun showTriedSheet(): HistoryViewModel {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        val vm = vm(triedSheetFor = "c1")
        show(vm)
        waitForText(str(R.string.sheet_tried_title))
        return vm
    }

    @Test fun rateNowClosesTheQuestionAndOpensTheRatingSheet() {
        val vm = showTriedSheet()
        compose.onNodeWithText(str(R.string.sheet_rate_now)).performClick()
        waitForText(str(R.string.rate_title))
        compose.onNodeWithText(str(R.string.sheet_tried_title)).assertDoesNotExist()
        assertNull(vm.triedSheetFor.value)
        assertNull(row("c1")!!.remindAt)
    }

    @Test fun aFirstReminderExplainsNotificationsThenAsksAndClosesOnTheAnswer() {
        val vm = showTriedSheet()
        val before = System.currentTimeMillis()
        compose.onNodeWithText(str(R.string.sheet_remind_tomorrow)).performClick()
        waitForText(str(R.string.notif_why_reminder))
        // The reminder is stored at the tap, before Android asks.
        waitFor { row("c1")?.remindAt != null }
        val day = 24L * 60 * 60 * 1000
        assertTrue(row("c1")!!.remindAt!! in before + day..System.currentTimeMillis() + day)

        compose.onNodeWithText(str(R.string.permission_continue)).performClick()
        waitGone(str(R.string.notif_why_reminder))
        assertEquals(listOf<Any?>(Manifest.permission.POST_NOTIFICATIONS), launched)
        assertTrue(PermissionAsks.asked(context, Manifest.permission.POST_NOTIFICATIONS))
        assertNull(vm.triedSheetFor.value)
    }

    /**
     * The explanation is a Material dialog: a title, the reason, then Not now and Continue together at
     * the bottom end, Continue last. Not now keeps the reminder and asks nothing.
     */
    @Test fun theReminderExplanationIsADialogWithItsActionsAtTheBottomEnd() {
        val vm = showTriedSheet()
        compose.onNodeWithText(str(R.string.sheet_remind_tomorrow)).performClick()
        waitForText(str(R.string.notif_reason_reminder_title))
        compose.onNode(androidx.compose.ui.test.isDialog()).assertExists()
        compose.onNodeWithText(str(R.string.sheet_tried_title)).assertDoesNotExist()
        fun box(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val title = box(str(R.string.notif_reason_reminder_title))
        val reason = box(str(R.string.notif_why_reminder))
        val notNow = box(str(R.string.permission_not_now))
        val go = box(str(R.string.permission_continue))
        assertTrue("reason under the title", reason.top >= title.bottom)
        assertTrue("actions under the reason", notNow.top >= reason.bottom && go.top >= reason.bottom)
        assertTrue("Not now beside Continue, Continue at the end", notNow.right <= go.left && kotlin.math.abs(notNow.top - go.top) < 2f)
        assertTrue("actions at the end", go.right >= reason.right - 1f)
        compose.onNodeWithText(str(R.string.permission_not_now)).performClick()
        waitGone(str(R.string.notif_why_reminder))
        assertTrue(launched.isEmpty())
        assertTrue(row("c1")!!.remindAt != null)
        assertNull(vm.triedSheetFor.value)
    }

    /**
     * The question opens on its own after a coffee is logged, so "tap" and "enter" here mean it
     * opened in touch mode or with a keyboard in use. Escape answers nothing and sets no reminder.
     */
    @Test fun escapeClosesTheTriedQuestionWithNothingFocusedOnTheDragHandleOrOnARow() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        val handle = SavedStateHandle(mapOf("triedSheetFor" to null))
        val vm = HistoryViewModel(handle, repo, pending, backupPrefs)
        show(vm)
        waitForText("Harbor Fog")
        escapeClosesEachWay(
            str(R.string.sheet_tried_title),
            open = { compose.runOnIdle { handle["triedSheetFor"] = "c1" } },
            closed = {
                assertNull(vm.triedSheetFor.value)
                assertNull(vm.ratingTarget.value)
                assertNull(row("c1")!!.remindAt)
            },
        )
    }

    /** Not now is remembered: the next reminder is stored without the reason or Android's question. */
    @Test fun afterNotNowTheNextReminderAsksNothing() {
        insert("c1") { copy(coffeeName = "Harbor Fog", extractionSource = ExtractionSource.OCR) }
        insert("c2", at = 2_000) { copy(coffeeName = "Tide Line", extractionSource = ExtractionSource.OCR) }
        val handle = SavedStateHandle(mapOf("triedSheetFor" to "c1"))
        val vm = HistoryViewModel(handle, repo, pending, backupPrefs)
        show(vm)
        waitForText(str(R.string.sheet_tried_title))
        compose.onNodeWithText(str(R.string.sheet_remind_tomorrow)).performClick()
        waitForText(str(R.string.notif_reason_reminder_title))
        compose.onNodeWithText(str(R.string.permission_not_now)).performClick()
        waitGone(str(R.string.notif_why_reminder))
        compose.runOnIdle { handle["triedSheetFor"] = "c2" }
        waitForText(str(R.string.sheet_tried_title))
        compose.onNodeWithText(str(R.string.sheet_remind_tomorrow)).performClick()
        waitGone(str(R.string.sheet_tried_title))
        compose.onNodeWithText(str(R.string.notif_reason_reminder_title)).assertDoesNotExist()
        assertTrue(launched.isEmpty())
        waitFor { row("c2")?.remindAt != null }
    }

    @Test fun withNotificationsAllowedNextWeekJustSetsTheReminder() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val vm = showTriedSheet()
        val before = System.currentTimeMillis()
        compose.onNodeWithText(str(R.string.sheet_remind_next_week)).performClick()
        waitGone(str(R.string.sheet_tried_title))
        waitFor { row("c1")?.remindAt != null }
        assertTrue(row("c1")!!.remindAt!! >= before + 7L * 24 * 60 * 60 * 1000)
        compose.onNodeWithText(str(R.string.notif_why_reminder)).assertDoesNotExist()
        assertTrue(launched.isEmpty())
        assertNull(vm.triedSheetFor.value)
    }

    @Test fun illLetYouKnowAndNoReminderStoreNoReminder() {
        val vm = showTriedSheet()
        runBlocking { repo.setReminder("c1", 42L) }
        compose.onNodeWithText(str(R.string.sheet_ill_let_you_know)).performClick()
        waitGone(str(R.string.sheet_tried_title))
        waitFor { row("c1")?.remindAt == null }
        assertNull(vm.triedSheetFor.value)
        assertTrue(launched.isEmpty())
    }

    @Test fun noReminderClosesTheQuestion() {
        val vm = showTriedSheet()
        compose.onNodeWithText(str(R.string.sheet_no_reminder)).performClick()
        waitGone(str(R.string.sheet_tried_title))
        assertNull(vm.triedSheetFor.value)
        assertNull(row("c1")!!.remindAt)
    }
}
