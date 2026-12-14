package dev.roastbook.app.ui.detail;

import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowKeyCharacterMap;

/**
 * Robolectric's key character map with Android's rule for held modifiers: a key pressed with Ctrl,
 * Alt or Meta has no character of its own, since the platform's key maps define none for those
 * states. Robolectric's map ignores them, so Ctrl+Z would type a z. Java, because the shadowed
 * method is static and Kotlin cannot hide a static it inherits.
 */
@Implements(KeyCharacterMap.class)
public class CtrlAwareKeyCharacterMap extends ShadowKeyCharacterMap {
    private static final int HELD = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON;

    @Implementation
    protected static char nativeGetCharacter(long ptr, int keyCode, int metaState) {
        if ((metaState & HELD) != 0) return 0;
        return ShadowKeyCharacterMap.nativeGetCharacter(ptr, keyCode, metaState);
    }
}
