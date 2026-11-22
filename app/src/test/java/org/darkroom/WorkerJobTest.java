package org.darkroom;

import org.junit.Test;
import java.io.File;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class WorkerJobTest {
    @Test public void filmAndLookSnapshotsRoundTripInWireOrder() {
        double[] film = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15 };
        double[] look = { 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37 };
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
        assertEquals(35, stock.halationThreshold, 0);
        assertEquals(36, stock.halationSoftness, 0);
        assertEquals(37, stock.halationBloom, 0);
        assertArrayEquals(film, WorkerJob.filmValues(stock), 0);
        assertArrayEquals(look, WorkerJob.lookValues(stock), 0);
    }


    @Test public void legacyLookSnapshotKeepsSafeHalationDefaults() {
        FilmStock decoded = new FilmStock("legacy", "Legacy", "");
        WorkerJob.applyLookValues(decoded, new double[] { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.033, 1, 0.35, 0.10 });
        assertEquals(0.68, decoded.halationThreshold, 0);
        assertEquals(0.20, decoded.halationSoftness, 0);
        assertEquals(0.35, decoded.halationBloom, 0);
    }

    @Test public void workerJobSnapshotCarriesHalationResponseEndToEnd() {
        FilmStock original = new FilmStock("cine", "Cine", "");
        original.halationThreshold = 0.54;
        original.halationSoftness = 0.24;
        original.halationBloom = 0.62;
        WorkerJob.Snapshot snapshot = WorkerJob.snapshot(new File("in.jpg"), new File("out.jpg"),
            null, original, new DevelopSettings(), true, false);
        FilmStock decoded = WorkerJob.film(snapshot);
        assertEquals(original.halationThreshold, decoded.halationThreshold, 0);
        assertEquals(original.halationSoftness, decoded.halationSoftness, 0);
        assertEquals(original.halationBloom, decoded.halationBloom, 0);
    }

    @Test public void colourResponseSnapshotRoundTripsAcrossWorkerBoundary() {
        FilmStock original = new FilmStock("colour", "Colour", "");
        original.hueShift[1] = -2.5;
        original.hueShift[5] = 3.0;
        original.hueSat[3] = -0.12;
        original.hueSat[6] = 0.08;
        original.toneToe = 0.035;
        original.toneShoulder = 0.42;
        original.bwRedSensitivity = 0.32;
        original.bwGreenSensitivity = 0.57;
        original.bwBlueSensitivity = 0.11;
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
        settings.setSliderValue(8, 4);
        assertArrayEquals(new int[] { 11, 12, 13, 14, 15, 16, 17, 18, 4 },
            WorkerJob.settingsValues(settings));
        DevelopSettings decoded = new DevelopSettings();
        WorkerJob.applySettingsValues(decoded, WorkerJob.settingsValues(settings));
        assertArrayEquals(WorkerJob.settingsValues(settings), WorkerJob.settingsValues(decoded));
        assertEquals(4, decoded.bwFilter);
    }

    @Test public void legacyEightValueSettingsSnapshotDefaultsToNeutralFilter() {
        DevelopSettings decoded = new DevelopSettings();
        WorkerJob.applySettingsValues(decoded, new int[] { 50, 50, 20, 50, 0, 50, 50, 0 });
        assertEquals(0, decoded.bwFilter);
    }

    @Test public void workerJobSnapshotCarriesMonochromeResponseAndFilterEndToEnd() {
        FilmStock original = new FilmStock("hp5", "HP5", "");
        original.bw = true;
        original.bwRedSensitivity = 0.32;
        original.bwGreenSensitivity = 0.57;
        original.bwBlueSensitivity = 0.11;
        DevelopSettings settings = new DevelopSettings();
        settings.bwFilter = 3;
        WorkerJob.Snapshot snapshot = WorkerJob.snapshot(new File("in.jpg"), new File("out.jpg"),
            null, original, settings, true, false);
        FilmStock decoded = WorkerJob.film(snapshot);
        DevelopSettings decodedSettings = WorkerJob.settings(snapshot);
        assertArrayEquals(WorkerJob.bwValues(original), WorkerJob.bwValues(decoded), 0);
        assertEquals(3, decodedSettings.bwFilter);
    }

    @Test public void monochromeProfileResponseSnapshotRoundTrips() {
        FilmStock original = new FilmStock("bw", "BW", "");
        original.bwRedSensitivity = 0.33;
        original.bwGreenSensitivity = 0.56;
        original.bwBlueSensitivity = 0.11;
        FilmStock decoded = new FilmStock("bw", "BW", "");
        WorkerJob.applyBwValues(decoded, WorkerJob.bwValues(original));
        assertArrayEquals(WorkerJob.bwValues(original), WorkerJob.bwValues(decoded), 0);
    }
}
