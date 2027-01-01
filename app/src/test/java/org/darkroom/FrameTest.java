/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FrameTest {
    @Test public void brandsRememberRowsAndWrap() {
        FilmGrid grid = new FilmGrid(Arrays.asList(
            new FilmStock("a","Kodak Gold",""), new FilmStock("b","CineStill 800T",""),
            new FilmStock("c","Kodak Portra",""), new FilmStock("d","Fujifilm Pro","")),0);
        grid.move(0,-1);
        assertEquals(2,grid.at(0,0));
        grid.move(1,0);
        assertEquals("CineStill",grid.brand(0));
        assertEquals(1,grid.at(0,1));
        grid.move(1,0);
        assertEquals(3,grid.at(0,0));
        grid.move(1,0);
        assertEquals(2,grid.at(0,0));
    }

    @Test public void pauseDoesNotInvalidateCurrentAttempt() throws Exception {
        WatchPause gate = new WatchPause();
        long token = gate.awaitReady();
        assertTrue(gate.startAttempt(token));
        assertFalse(gate.pauseIfIdle());
        assertFalse(gate.interrupted(token));
        gate.finishAttempt();
        assertFalse(gate.startAttempt(token));
        assertTrue(gate.pauseIfIdle());
        assertTrue(gate.isQuiescent());
    }

    @Test public void pendingPhotoKeepsOriginalOutputChoices() {
        DevelopSettings s = new DevelopSettings();
        s.detail = 66;
        s.grain = 21;
        s.bwFilter = 3;
        String encoded = PendingPhotos.encode(s,true,false);
        s.detail = 15;
        DevelopSettings restored = PendingPhotos.decode(encoded);
        assertEquals(66,restored.detail);
        assertEquals(21,restored.grain);
        assertEquals(3,restored.bwFilter);
        assertTrue(restored.queuedFull);
        assertFalse(restored.queuedImprint);
    }
}
