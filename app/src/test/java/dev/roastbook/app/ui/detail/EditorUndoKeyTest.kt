package dev.roastbook.app.ui.detail

import android.view.KeyEvent
import android.view.View
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.roastbook.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ctrl+Z in an entry's text field undoes the typing, as key events from a keyboard arrive: through
 * the window the editor is in (the page itself on a phone, the editing dialog beside the list),
 * typed key by key. The field consumes the shortcut, so the activity's own Ctrl+Z (undo a photo
 * removal) never sees it.
 *
 * Android's key map gives no character for a key pressed with Ctrl, which is how a text field tells
 * Ctrl+Z from typing a z. Robolectric's stand-in map ignores Ctrl and would type the z, so these
 * tests use [CtrlAwareKeyCharacterMap].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h2000dp", shadows = [CtrlAwareKeyCharacterMap::class])
class EditorUndoKeyTest : DetailScreenTestBase() {
    private val roaster get() = compose.onNode(hasSetTextAction() and hasText(str(R.string.field_roaster)))
    private fun roasterText() = roaster.fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** The front-most dialog window, found through the window manager's view list (no public API reaches it). */
    private fun topDialog(): ComponentDialog {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val views = (global.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<*>)
            .filterIsInstance<View>()
        return views.asReversed().firstNotNullOf { v ->
            runCatching { (v.javaClass.getDeclaredField("mWindow").apply { isAccessible = true }.get(v) as Window).callback as? ComponentDialog }.getOrNull()
        }
    }

    /** Presses [keyCode] down and up through [send]; true when the press was handled (its key down). */
    private fun press(send: (KeyEvent) -> Boolean, keyCode: Int, meta: Int = 0): Boolean {
        var handled = true
        compose.runOnUiThread {
            handled = send(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
            send(KeyEvent(0, 0, KeyEvent.ACTION_UP, keyCode, 0, meta))
        }
        compose.waitForIdle()
        return handled
    }

    private fun typingIsUndone(inPane: Boolean) {
        insert { copy(roaster = "Northwind", coffeeName = "Cloud Terrace") }
        show(inPane = inPane)
        compose.onNodeWithContentDescription(str(R.string.detail_edit_section, str(R.string.detail_facts))).performClick()
        roaster.performClick()
        val send: (KeyEvent) -> Boolean = if (inPane) topDialog()::dispatchKeyEvent else compose.activity::dispatchKeyEvent
        press(send, KeyEvent.KEYCODE_MOVE_END)
        for (k in listOf(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_L)) press(send, k)
        assertEquals("Northwind hill", roasterText())
        assertTrue("the field takes Ctrl+Z", press(send, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
        assertEquals("Northwind", roasterText())
    }

    @Test fun onAPhoneCtrlZUndoesTypingInTheEditor() = typingIsUndone(inPane = false)
    @Config(qualifiers = "w900dp-h2600dp")
    @Test fun besideTheListCtrlZUndoesTypingInTheEditingDialog() = typingIsUndone(inPane = true)
}

