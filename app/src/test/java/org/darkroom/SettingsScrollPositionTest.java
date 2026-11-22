package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SettingsScrollPositionTest {
    @Test public void returningToFirstPropertyShowsTheHeader() {
        assertEquals(0, SettingsScrollPosition.forProperty(250, 300, 100, 145, true));
    }

    @Test public void scrollingUpRevealsTheLabelNotJustTheSlider() {
        assertEquals(120, SettingsScrollPosition.forProperty(140, 300, 120, 170, false));
    }

    @Test public void scrollingDownRevealsTheSlider() {
        assertEquals(180, SettingsScrollPosition.forProperty(100, 300, 430, 480, false));
    }

    @Test public void visiblePropertyDoesNotMove() {
        assertEquals(100, SettingsScrollPosition.forProperty(100, 300, 150, 200, false));
    }

    @Test public void oversizedPropertyKeepsItsLabelVisible() {
        assertEquals(120, SettingsScrollPosition.forProperty(100, 300, 120, 500, false));
    }
}
