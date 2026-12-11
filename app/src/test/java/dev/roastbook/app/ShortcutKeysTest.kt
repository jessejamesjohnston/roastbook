package dev.roastbook.app

import android.view.KeyEvent
import dev.roastbook.app.ui.nav.Shortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which Ctrl+key presses the activity forwards as shortcuts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShortcutKeysTest {
    @Test fun ctrlNAddsCtrlCommaOpensSettingsAndCtrlZUndoes() {
        assertEquals(Shortcut.NEW_COFFEE, MainActivity.shortcutFor(KeyEvent.KEYCODE_N, shift = false))
        assertEquals(Shortcut.SETTINGS, MainActivity.shortcutFor(KeyEvent.KEYCODE_COMMA, shift = false))
        assertEquals(Shortcut.UNDO, MainActivity.shortcutFor(KeyEvent.KEYCODE_Z, shift = false))
    }

    @Test fun ctrlShiftZIsNotUndo() {
        assertNull(MainActivity.shortcutFor(KeyEvent.KEYCODE_Z, shift = true))
    }

    @Test fun anyOtherKeyIsLeftToTheSystem() {
        assertNull(MainActivity.shortcutFor(KeyEvent.KEYCODE_Y, shift = false))
        assertNull(MainActivity.shortcutFor(KeyEvent.KEYCODE_ESCAPE, shift = false))
    }
}
