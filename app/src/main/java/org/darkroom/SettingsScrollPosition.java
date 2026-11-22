/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

final class SettingsScrollPosition {
    private SettingsScrollPosition() {}

    static int forProperty(int scrollY, int viewportHeight, int labelTop, int sliderBottom,
            boolean first) {
        if (first) return 0;
        if (labelTop < scrollY) return labelTop;
        if (sliderBottom > scrollY + viewportHeight) {
            return Math.min(labelTop, sliderBottom - viewportHeight);
        }
        return scrollY;
    }
}
