package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class WorkerJobTest {
    @Test public void filmAndLookSnapshotsRoundTripInWireOrder() {
        double[] film = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15 };
        double[] look = { 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34 };
        FilmStock stock = new FilmStock("test", "Test", "");
        WorkerJob.applyFilmValues(stock, film);
        WorkerJob.applyLookValues(stock, look);
        assertEquals(1, stock.contrast, 0);
        assertEquals(7, stock.gammaB, 0);
        assertEquals(10, stock.shadowB, 0);
        assertEquals(15, stock.halation, 0);
        assertEquals(21, stock.mixRG, 0);
        assertEquals(27, stock.satShadow, 0);
        assertEquals(31, stock.halationRadius, 0);
        assertEquals(34, stock.halationB, 0);
        assertArrayEquals(film, WorkerJob.filmValues(stock), 0);
        assertArrayEquals(look, WorkerJob.lookValues(stock), 0);
    }

    @Test public void colourResponseSnapshotRoundTripsAcrossWorkerBoundary() {
        FilmStock original = new FilmStock("colour", "Colour", "");
        original.hueShift[1] = -2.5;
        original.hueShift[5] = 3.0;
        original.hueSat[3] = -0.12;
        original.hueSat[6] = 0.08;
        original.toneToe = 0.035;
        original.toneShoulder = 0.42;
        FilmStock decoded = new FilmStock("colour", "Colour", "");
        WorkerJob.applyColorValues(decoded, WorkerJob.colorValues(original));
        assertArrayEquals(original.hueShift, decoded.hueShift, 0);
        assertArrayEquals(original.hueSat, decoded.hueSat, 0);
        assertEquals(original.toneToe, decoded.toneToe, 0);
        assertEquals(original.toneShoulder, decoded.toneShoulder, 0);
    }

    @Test public void legacyColourSnapshotDefaultsToneControls() {
        FilmStock decoded = new FilmStock("legacy", "Legacy", "");
        double[] legacy = new double[16];
        legacy[1] = 2.0;
        legacy[11] = 0.1;
        WorkerJob.applyColorValues(decoded, legacy);
        assertEquals(2.0, decoded.hueShift[1], 0);
        assertEquals(0.1, decoded.hueSat[3], 0);
        assertEquals(0, decoded.toneToe, 0);
        assertEquals(0, decoded.toneShoulder, 0);
    }

    @Test public void settingsSnapshotKeepsSliderWireOrder() {
        DevelopSettings settings = new DevelopSettings();
        for (int i = 0; i < 8; i++) settings.setSliderValue(i, 11 + i);
        assertArrayEquals(new int[] { 11, 12, 13, 14, 15, 16, 17, 18 },
            WorkerJob.settingsValues(settings));
        DevelopSettings decoded = new DevelopSettings();
        WorkerJob.applySettingsValues(decoded, WorkerJob.settingsValues(settings));
        assertArrayEquals(WorkerJob.settingsValues(settings), WorkerJob.settingsValues(decoded));
    }
}
