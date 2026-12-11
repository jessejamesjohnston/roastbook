package dev.roastbook.app.ui.components

import dev.roastbook.app.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * One message for the bottom message bar: [text], and an optional action ([actionLabel], [onAction]).
 * [id] tells a new message from an old one with the same words, so a repeat restarts the bar.
 */
data class BarMessage(val text: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null, val id: Long = System.nanoTime())

/**
 * The app's bottom message bar: a snackbar drawn inside the app's own layout, never a system toast.
 *
 * - It shows for Android's recommended time for its content ([barTimeoutMillis]): longer when the
 *   person asked Android for more time to act, and longer with an action than without.
 * - It is announced to screen readers when it appears.
 * - Its action and its Close button are focusable, so a keyboard reaches them while it shows, and
 *   it stays while either has focus.
 * - A new message replaces the one showing.
 *
 * The caller places it above the system bars and inside its content column.
 */
/**
 * Where the bar sits in the keyboard's Tab order: right after the control whose answer it shows
 * ([before], given to that control), and before the control that follows it ([after]). The bar
 * never takes focus by itself; when it closes while one of its buttons has focus, focus goes back
 * to [before].
 */
class BarFocusOrder {
    val before = FocusRequester()
    val after = FocusRequester()
    internal val action = FocusRequester()
    internal val close = FocusRequester()
    /** Whether a bar is showing, and whether it has an action; read by the controls around it. */
    var showing by mutableStateOf(false)
        internal set
    var hasAction by mutableStateOf(false)
        internal set
    /** The bar's first Tab stop: its action when it has one, else Close. */
    val first: FocusRequester get() = if (hasAction) action else close
}

@Composable
fun MessageBar(message: BarMessage?, onDismiss: () -> Unit, modifier: Modifier = Modifier, order: BarFocusOrder? = null) {
    if (order != null) {
        val hasAction = message?.actionLabel != null && message.onAction != null
        SideEffect { order.showing = message != null; order.hasAction = hasAction }
    }
    if (message == null) return
    val accessibility = LocalAccessibilityManager.current
    var focused by remember(message.id) { mutableStateOf(false) }
    // Closing with a button focused hands focus back to the control the answer belongs to.
    val close = {
        val hadFocus = focused
        onDismiss()
        if (hadFocus && order != null) runCatching { order.before.requestFocus() }
    }
    val timeout = barTimeoutMillis(accessibility, hasAction = message.actionLabel != null)
    LaunchedEffect(message.id, focused) {
        // While the person is on the bar with the keyboard, it waits for them.
        if (focused) return@LaunchedEffect
        delay(timeout)
        onDismiss()
    }
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.onFocusChanged { focused = it.hasFocus },
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            if (message.actionLabel != null && message.onAction != null) {
                TextButton(
                    onClick = { message.onAction.invoke(); close() },
                    modifier = Modifier.heightIn(min = 48.dp)
                        .then(if (order == null) Modifier else Modifier.focusRequester(order.action).focusProperties { previous = order.before; next = order.close })
                        .focusRing(CircleShape)
                ) {
                    Text(message.actionLabel, color = MaterialTheme.colorScheme.inversePrimary)
                }
            }
            IconButton(
                onClick = close,
                modifier = Modifier
                    .then(
                        if (order == null) Modifier
                        else Modifier.focusRequester(order.close).focusProperties {
                            previous = if (order.hasAction) order.action else order.before
                            next = order.after
                        }
                    )
                    .focusRing(CircleShape),
            ) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
    }
}

/**
 * How long a bar shows: Android's recommended timeout (the person's "time to take action" setting)
 * for a bar of text with a Close icon, and controls when it has an action, from the durations
 * every Merriment Labs app uses: 6 seconds for a plain answer, 10 seconds with an action.
 */
internal fun barTimeoutMillis(accessibility: AccessibilityManager?, hasAction: Boolean): Long {
    val base = if (hasAction) LONG_MS else SHORT_MS
    return accessibility?.calculateRecommendedTimeoutMillis(base, containsIcons = true, containsText = true, containsControls = hasAction) ?: base
}

private const val SHORT_MS = 6_000L
private const val LONG_MS = 10_000L
