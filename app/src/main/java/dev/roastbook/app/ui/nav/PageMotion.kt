package dev.roastbook.app.ui.nav

import androidx.activity.BackEventCompat
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.roastbook.app.ui.theme.Motion

/**
 * How one page replaces another. Opening a page moves the way reading does and Back moves the other
 * way: the page on screen fades out as it moves off, then the next one fades in as it settles, so two
 * pages of text are never drawn through each other. A back gesture drags the page off the one under it
 * instead, and the page follows the finger.
 *
 * [travel] is how far a page moves in pixels, positive toward the end of a line. With Android's
 * animations off every page simply appears; that is asked at each change, not once.
 */
internal class PageMotion(private val travel: Int, private val animationsOff: () -> Boolean) {
    val open: EnterTransition get() = arrive(from = travel)
    val openUnder: ExitTransition get() = leave(to = -travel)
    val back: EnterTransition get() = arrive(from = -travel)
    val backOver: ExitTransition get() = leave(to = travel)

    /** Under a page being dragged away: already there, and still. */
    val gestureUnder: EnterTransition get() = EnterTransition.None

    /** The dragged page: off the side the finger is moving to. Even speed, so it stays with the finger. */
    fun gestureOver(edge: Int): ExitTransition {
        if (animationsOff()) return ExitTransition.None
        return slideOutHorizontally(tween(SCREEN_MS, easing = LinearEasing)) { if (edge == BackEventCompat.EDGE_RIGHT) -it else it }
    }

    private fun arrive(from: Int): EnterTransition {
        if (animationsOff()) return EnterTransition.None
        return slideInHorizontally(tween(SCREEN_MS - LEAVE_MS, LEAVE_MS, EaseOut)) { from } + fadeIn(tween(SCREEN_MS - LEAVE_MS, LEAVE_MS, EaseOut))
    }

    private fun leave(to: Int): ExitTransition {
        if (animationsOff()) return ExitTransition.None
        return slideOutHorizontally(tween(LEAVE_MS, easing = LinearEasing)) { to } + fadeOut(tween(LEAVE_MS, easing = LinearEasing))
    }

    companion object {
        /** A whole page change. */
        const val SCREEN_MS = 300
        /** The part of it the old page takes to go. */
        const val LEAVE_MS = 80
        val TRAVEL = 48.dp
        private val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    }
}

@Composable
internal fun rememberPageMotion(): PageMotion {
    val context = LocalContext.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return remember(context, density, direction) {
        val travel = with(density) { PageMotion.TRAVEL.roundToPx() }
        PageMotion(if (direction == LayoutDirection.Rtl) -travel else travel) { Motion.animationsOff(context) }
    }
}
