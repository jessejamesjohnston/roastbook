package dev.roastbook.app.ui.nav

import androidx.activity.BackEventCompat
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Page changes: short, one direction out and the other back, and none at all with Android's animations off. */
class PageMotionTest {
    private var off = false
    private val motion = PageMotion(48) { off }
    private val enters get() = listOf(motion.open, motion.back)
    private val exits get() = listOf(motion.openUnder, motion.backOver, motion.gestureOver(BackEventCompat.EDGE_LEFT))

    @Test fun aPageChangeIsShort() = assertTrue(PageMotion.LEAVE_MS < PageMotion.SCREEN_MS && PageMotion.SCREEN_MS <= 400)

    /** Asked at each change: turning animations off takes effect without leaving the app. */
    @Test fun withAnimationsOffPagesSimplyAppear() {
        enters.forEach { assertNotEquals(EnterTransition.None, it) }
        exits.forEach { assertNotEquals(ExitTransition.None, it) }
        off = true
        enters.forEach { assertEquals(EnterTransition.None, it) }
        exits.forEach { assertEquals(ExitTransition.None, it) }
    }

    @Test fun thePageUnderABackGestureIsAlreadyThere() = assertEquals(EnterTransition.None, motion.gestureUnder)
}
