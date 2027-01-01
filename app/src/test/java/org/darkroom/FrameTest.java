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

    @Test public void stableCameraStartsAfterQuietPeriodAndCaptureInterrupts() {
        CaptureQuietPeriod quiet = new CaptureQuietPeriod(15000,0);
        quiet.scanFinished(false,0);
        quiet.activity(3000);
        quiet.scanFinished(true,3000);
        quiet.scanFinished(false,6000);
        for (long t=9000; t<=21000; t+=3000) quiet.scanFinished(false,t);
        assertEquals(-1L,quiet.readyGeneration(20999));
        long token = quiet.readyGeneration(21000);
        assertTrue(token>=0);
        assertFalse(quiet.interrupted(token));
        quiet.activity(22000);
        assertTrue(quiet.interrupted(token));
    }
}
