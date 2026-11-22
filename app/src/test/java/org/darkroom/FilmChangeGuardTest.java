package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class FilmChangeGuardTest {
    @Test public void onlyAllowsChangesWhenWatchingAndCompletelyIdle() {
        assertTrue(FilmChangeGuard.canChange(true, false, false, 0, 0, false));
        assertFalse(FilmChangeGuard.canChange(false, false, false, 0, 0, false));
        assertFalse(FilmChangeGuard.canChange(true, true, false, 0, 0, false));
        assertFalse(FilmChangeGuard.canChange(true, false, true, 0, 0, false));
        assertFalse(FilmChangeGuard.canChange(true, false, false, 1, 0, false));
        assertFalse(FilmChangeGuard.canChange(true, false, false, 0, 1, false));
        assertFalse(FilmChangeGuard.canChange(true, false, false, 0, 0, true));
    }
}
