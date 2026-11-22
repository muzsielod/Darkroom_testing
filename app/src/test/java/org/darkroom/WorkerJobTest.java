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
