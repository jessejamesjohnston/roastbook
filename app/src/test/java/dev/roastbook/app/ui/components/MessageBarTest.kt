package dev.roastbook.app.ui.components

import dev.roastbook.app.ui.theme.RoastbookTheme
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bottom message bar: timed by Android's recommended timeout, announced, reachable by keyboard, replaced by a new message. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MessageBarTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var message by mutableStateOf<BarMessage?>(null)
    private var actions by mutableIntStateOf(0)
    private lateinit var inputMode: InputModeManager

    /** As when the person asked Android for three times as long to act. */
    private val slower = object : AccessibilityManager {
        override fun calculateRecommendedTimeoutMillis(originalTimeoutMillis: Long, containsIcons: Boolean, containsText: Boolean, containsControls: Boolean) = originalTimeoutMillis * 3
    }

    private fun show(accessibility: AccessibilityManager? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides accessibility) {
                RoastbookTheme {
                    inputMode = LocalInputModeManager.current
                    Surface { MessageBar(message, onDismiss = { message = null }) }
                }
            }
        }
    }

    /** Shows [m] as the app would: the state changes on the main thread, then a frame composes it. */
    private fun post(m: BarMessage) {
        compose.runOnIdle {
            message = m
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aPlainAnswerLastsSixSeconds() {
        show()
        post(BarMessage("You have the latest version"))
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(5_500)
        assertTrue(shown("You have the latest version"))
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("gone after the house's 6 seconds", !shown("You have the latest version"))
        assertEquals(6_000L, barTimeoutMillis(null, hasAction = false))
    }

    @Test
    fun anAnswerWithViewReleaseLastsTenSeconds() {
        show()
        post(BarMessage("Version 9.0.0 is available", "View release", { actions++ }))
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(9_500)
        assertTrue(shown("Version 9.0.0 is available"))
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("gone after 10 seconds", !shown("Version 9.0.0 is available"))
    }

    @Test
    fun theTimeoutComesFromTheAccessibilityRecommendedValue() {
        show(slower)
        post(BarMessage("Version 9.0.0 is available", "View release", { actions++ }))
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(25_000)
        assertTrue("still shown at 25 s: 10 s with an action, times three", shown("Version 9.0.0 is available"))
        compose.mainClock.advanceTimeBy(6_000)
        assertTrue(!shown("Version 9.0.0 is available"))
        assertEquals(30_000L, barTimeoutMillis(slower, hasAction = true))
        assertEquals(10_000L, barTimeoutMillis(null, hasAction = true))
        assertEquals("a plain answer goes through the same recommendation", 18_000L, barTimeoutMillis(slower, hasAction = false))
    }

    @Test
    fun itIsAnnouncedAndItsActionWorksOnlyWhenPressed() {
        show()
        post(BarMessage("Version 9.0.0 is available", "View release", { actions++ }))
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0, actions)
        compose.onNode(hasText("View release") and hasClickAction()).performClick()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1, actions)
        assertTrue("the action closes the bar", !shown("Version 9.0.0 is available"))
    }

    @Test
    fun theBarIsALiveRegion() {
        show()
        post(BarMessage("No release is published yet"))
        compose.mainClock.advanceTimeByFrame()
        val live = compose.onAllNodes(hasText("No release is published yet", substring = true)).fetchSemanticsNodes()
        assertTrue(live.isNotEmpty())
        val announced = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("live region") { it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite }).fetchSemanticsNodes()
        assertEquals(1, announced.size)
    }

    @Test
    fun aKeyboardReachesTheActionAndTheBarWaitsWhileItHasFocus() {
        show()
        post(BarMessage("Version 9.0.0 is available", "View release", { actions++ }))
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        compose.onNode(hasText("View release") and hasClickAction()).requestFocus()
        compose.onNode(hasText("View release") and hasClickAction()).assertIsFocused()
        compose.mainClock.advanceTimeBy(60_000)
        assertTrue("it waits while the action has focus", shown("Version 9.0.0 is available"))
        compose.onNodeWithContentDescription("Close").performClick()
        compose.mainClock.advanceTimeByFrame()
        assertTrue("Close closes it", !shown("Version 9.0.0 is available"))
    }

    @Test
    fun aNewMessageReplacesTheOneShowing() {
        show()
        post(BarMessage("Couldn't reach GitHub. Check your connection and try again."))
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(3_000)
        post(BarMessage("You have the latest version"))
        compose.mainClock.advanceTimeByFrame()
        assertTrue(!shown("Couldn't reach GitHub. Check your connection and try again."))
        compose.mainClock.advanceTimeBy(3_000)
        assertTrue("the new message has its own full time", shown("You have the latest version"))
        compose.onNodeWithText("You have the latest version").assertExists()
    }
}
