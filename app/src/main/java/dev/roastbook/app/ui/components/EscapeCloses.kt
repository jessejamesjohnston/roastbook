package dev.roastbook.app.ui.components

import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Escape calls [onClose] while the dialog window this is composed in is in front. For a bottom
 * sheet: Material's sheet is a dialog window that leaves Escape to Android's dialog, and with the
 * app's predictive Back turned on, that dialog no longer turns Escape into Back, so the sheet
 * stayed open. The key is taken at the dialog itself, before its content, so it works whether
 * focus is on the drag handle, on a row, or (opened with a tap) nowhere at all. The press is taken
 * whole and the sheet closes when the key comes up, so no half of it reaches the window
 * underneath, where Escape means Back. Call it from the sheet's content.
 */
@Composable
fun CloseOnEscape(onClose: () -> Unit) {
    val close by rememberUpdatedState(onClose)
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        // Android's Dialog is its window's callback; its key listener sees each key first.
        val dialog = window?.callback as? Dialog
        dialog?.setOnKeyListener { _, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_ESCAPE || !event.hasNoModifiers()) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
            true
        }
        onDispose { dialog?.setOnKeyListener(null) }
    }
}
