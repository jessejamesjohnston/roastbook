package dev.roastbook.app.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How the History screen splits the window. [listWidth] is the left pane; [gap] is the space a
 * physical hinge takes (0 on a seamless fold); the detail pane takes the rest.
 */
data class PaneSplit(val twoPane: Boolean, val listWidth: Dp = 0.dp, val gap: Dp = 0.dp)

/** The pure rules for one pane or two, kept apart from Compose so they are unit-testable. */
object PaneRules {
    /** Width at which the list and a coffee's page sit side by side regardless of orientation. */
    val EXPANDED = 840.dp
    /** Below this width a split pane is too narrow to read. */
    val MEDIUM = 600.dp
    /** Landscape windows shorter than this (a phone on its side) stay single-pane. */
    val MIN_LANDSCAPE_HEIGHT = 480.dp

    /**
     * Two panes on: any window at least [EXPANDED] wide (a tablet in landscape, a desktop
     * window); a landscape window at least [MEDIUM] wide that is not a phone on its side; and any
     * window at least [MEDIUM] wide on a device with a vertical fold, split at the fold.
     *
     * [hingeLeft]/[hingeRight] are a vertical hinge's edges in this window, in dp, or null.
     */
    fun split(width: Dp, height: Dp, hingeLeft: Dp?, hingeRight: Dp?): PaneSplit {
        val hinge = hingeLeft != null && hingeRight != null && hingeLeft > 0.dp && hingeRight < width
        val twoPane = width >= EXPANDED ||
            (width >= MEDIUM && width > height && height >= MIN_LANDSCAPE_HEIGHT) ||
            (width >= MEDIUM && hinge)
        if (!twoPane) return PaneSplit(false)
        return if (hinge) PaneSplit(true, listWidth = hingeLeft, gap = hingeRight - hingeLeft)
        else PaneSplit(true, listWidth = listWidth(width))
    }

    /**
     * The list's share of a window without a hinge: half of a narrow one, then two fifths. A row reads
     * well at a phone's width, and the page beside it has more to do with the room.
     */
    fun listWidth(width: Dp): Dp = if (width < EXPANDED) width / 2 else (width * 0.4f).coerceIn(360.dp, 480.dp)

    /**
     * Whether the right pane keeps showing the coffee it has open. [present] is null while its row
     * is still loading, true while it exists, false once it is gone (deleted, or replaced by a
     * restore): only "gone" closes the pane.
     */
    fun keepSelection(present: Boolean?): Boolean = present != false
}

/** The split for this window: size from the caller's constraints, the fold from Jetpack WindowManager. */
@Composable
fun rememberPaneSplit(width: Dp, height: Dp): PaneSplit {
    val hinge = currentWindowAdaptiveInfoV2().windowPosture.hingeList.firstOrNull { it.isVertical }
    val density = LocalDensity.current
    val (left, right) = if (hinge == null) null to null else with(density) { hinge.bounds.left.toDp() to hinge.bounds.right.toDp() }
    return PaneRules.split(width, height, left, right)
}

/** The list on the left, a coffee's page on the right, a hairline or the hinge between. */
@Composable
fun ListDetailPanes(split: PaneSplit, list: @Composable () -> Unit, detail: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.width(split.listWidth).fillMaxHeight()) { list() }
        if (split.gap > 0.dp) Spacer(Modifier.width(split.gap))
        else Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Box(Modifier.weight(1f).fillMaxHeight()) { detail() }
    }
}
