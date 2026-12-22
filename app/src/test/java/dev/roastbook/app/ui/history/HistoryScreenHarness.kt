package dev.roastbook.app.ui.history

import android.os.Looper
import java.time.Duration
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltAndroidRule
import dev.roastbook.app.HiltTestActivity
import dev.roastbook.app.R
import dev.roastbook.app.data.backup.BackupPrefs
import dev.roastbook.app.data.db.CoffeeDao
import dev.roastbook.app.data.db.CoffeeEntity
import dev.roastbook.app.data.db.CoffeeState
import dev.roastbook.app.data.repo.CoffeeRepository
import dev.roastbook.app.reminders.PendingActions
import dev.roastbook.app.ui.theme.RoastbookTheme
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf

/** What the journal's screen tests share: the app's own journal in a Hilt test activity, seeded coffee by coffee. */
abstract class HistoryScreenHarness {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    // Effects run as soon as they are launched (the v1 rule's behavior). These screens collect Room and
    // Paging flows that emit from other threads; under the v2 rule's queued default the polling
    // in waitFor never sees their results.
    @OptIn(ExperimentalCoroutinesApi::class)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<HiltTestActivity>(effectContext = UnconfinedTestDispatcher())

    @Inject lateinit var repo: CoffeeRepository
    @Inject lateinit var dao: CoffeeDao
    @Inject lateinit var pending: PendingActions
    @Inject lateinit var backupPrefs: BackupPrefs

    protected val context get() = compose.activity
    protected fun str(id: Int, vararg args: Any) = context.getString(id, *args)
    protected fun coffees(n: Int) = context.resources.getQuantityString(R.plurals.coffees, n, n)

    protected val opened = mutableListOf<String>()
    protected val ratingEditorOpened = mutableListOf<String>()
    protected var adds = 0
        private set
    protected var settings = 0
        private set
    /** Permission requests the screen launched; each is answered "granted" at once. */
    protected val launched = mutableListOf<Any?>()

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        hilt.inject()
    }

    protected fun vm(triedSheetFor: String? = null) =
        HistoryViewModel(SavedStateHandle(mapOf("triedSheetFor" to triedSheetFor)), repo, pending, backupPrefs)

    protected fun insert(id: String, state: CoffeeState = CoffeeState.LOGGED, at: Long = 1_000, build: CoffeeEntity.() -> CoffeeEntity = { this }) =
        runBlocking { dao.insert(CoffeeEntity(id, at, at, at, state).build()) }

    protected fun row(id: String) = runBlocking { dao.get(id) }

    private val grantingRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            launched += input
            dispatchResult(requestCode, true)
        }
    }

    protected fun show(vm: HistoryViewModel, selectedId: String? = null, highContrast: Boolean = false, pinnedAdd: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides object : ActivityResultRegistryOwner {
                override val activityResultRegistry = grantingRegistry
            }) {
                RoastbookTheme(darkTheme = false, highContrast = highContrast) {
                    HistoryScreen(
                        onAdd = { adds++ }, onOpen = { opened += it }, onOpenRatingEditor = { ratingEditorOpened += it },
                        onSettings = { settings++ }, pinnedAdd = pinnedAdd, selectedId = selectedId, vm = vm,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    protected fun waitForText(text: String) = waitFor { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    protected fun waitGone(text: String) = waitFor { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty() }

    /**
     * Polls in real time (Room and DataStore work on their own threads) while moving the main
     * looper's clock forward (the search debounce and the sheet animations wait on it).
     */
    protected fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            compose.waitForIdle()
            if (condition()) return
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met within 15 s")
            Thread.sleep(5)
        }
    }

    /** The dropdown is the newest window, so its item is the last node with the text. */
    protected fun lastWithText(text: String) = compose.onAllNodesWithText(text).let { it[it.fetchSemanticsNodes().size - 1] }

    protected fun openFilters() {
        compose.onNodeWithContentDescription(str(R.string.history_filters)).performClick()
        waitForText(str(R.string.filter_title))
    }
}
