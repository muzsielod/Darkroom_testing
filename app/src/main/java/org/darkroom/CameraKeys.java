/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.view.KeyEvent;

/** Interprets Sony scan codes without changing normal Android key codes. */
final class CameraKeys {
    static int effective(int key, int scan) {
        if (key != KeyEvent.KEYCODE_UNKNOWN) return key;
        switch (scan) {
            case 595: return KeyEvent.KEYCODE_DEL;
            case 635: return KeyEvent.KEYCODE_DPAD_RIGHT;
            case 634: return KeyEvent.KEYCODE_DPAD_LEFT;
            default: return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    static boolean isShutter(int key, int scan) {
        return key == KeyEvent.KEYCODE_UNKNOWN && (scan == 516 || scan == 517);
    }

    static boolean isBack(int key) {
        return key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_DEL
            || key == KeyEvent.KEYCODE_FORWARD_DEL || key == KeyEvent.KEYCODE_ESCAPE;
    }

    static boolean isSelect(int key) {
        return key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
    }

    static int direction(int key) {
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_UP
                || key == KeyEvent.KEYCODE_PAGE_UP) return -1;
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_PAGE_DOWN) return 1;
        return 0;
    }

    private CameraKeys() {}
}
