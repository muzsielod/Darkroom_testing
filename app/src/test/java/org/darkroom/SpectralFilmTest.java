package org.darkroom;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpectralFilmTest {
    private static final String[] IR_IDS = { "fullspectrum", "ir665", "ir720", "ir850" };

    @Test public void ordinaryFilmsHaveNoSpectralStage() throws Exception {
        assertFalse(read("name=Plain\ncontrast=1.1\n").spectral);
        assertFalse(readProfile("portra400").spectral);
        assertFalse(readProfile("hp5plus400").spectral);
        assertEquals(50, readProfile("portra400").detail);
    }

    @Test public void infraredKeysParseWithDefaultsAndIdentityRows() throws Exception {
        FilmStock s = read("name=IR\nirGreen=2.5\nirOutR=0.1,0.2,0.3,0.4\n");
        assertTrue(s.spectral);
        assertEquals(2.5, s.irGreen, 1e-9);
        assertEquals(1.8, s.irBlue, 1e-9);
        assertEquals(0.5, s.irRed, 1e-9);
        assertArrayEquals(new double[] { 0.1, 0.2, 0.3, 0.4,  0, 1, 0, 0,  0, 0, 1, 0 }, s.irOut, 1e-9);
    }

    @Test public void invalidInfraredAndDetailValuesAreRejected() {
        for (String value : new String[] { "irOutR=1,2,3", "irOutG=a,b,c,d", "irOutB=1,0,0,9",
                "irGreen=-1", "irBlue=5", "irRed=NaN", "detail=101", "detail=12.5" }) {
            try {
                read("name=Bad\n" + value + "\n");
                fail("Expected invalid profile to fail: " + value);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            } catch (Exception other) {
                fail("Unexpected " + other + " for " + value);
            }
        }
    }

    @Test public void legacyInfraredFilmsAreSetUpAsDocumented() throws Exception {
        for (String id : IR_IDS) {
            FilmStock stock = readProfile(id);
            assertTrue(id, stock.spectral);
            assertTrue(id, stock.builtIn);
            assertEquals(id, 35, DevelopSettings.forStock(stock).detail);
        }
        assertTrue(readProfile("ir850").bw);
        assertFalse(readProfile("ir720").bw);
        assertFalse(readProfile("ir665").bw);
        assertFalse(readProfile("fullspectrum").bw);
        assertEquals("IR 830-850 nm", readProfile("ir850").name);
    }

    @Test public void greysStayGreyFoliageGlowsAndClearSkyDarkens() throws Exception {
        for (String id : IR_IDS) {
            FilmStock neutral = neutralToneCopyOf(readProfile(id));
            for (int v = 0; v <= 255; v += 15) {
                int[] out = develop(neutral, 0xff000000 | v << 16 | v << 8 | v);
                assertEquals(id + " grey " + v, v, out[0] & 255);
                assertEquals(id + " grey " + v, v, out[0] >> 8 & 255);
                assertEquals(id + " grey " + v, v, out[0] >> 16 & 255);
            }
            int foliage = luma(develop(neutral, 0xff3c642d)[0]); // (60,100,45)
            assertTrue(id + " foliage", foliage > luma(0xff3c642d) + 20);
            if (!id.equals("fullspectrum")) {
                int sky = luma(develop(neutral, 0xff5a8cdc)[0]); // (90,140,220)
                assertTrue(id + " sky", sky < luma(0xff5a8cdc) - 20);
            }
            int purple = luma(develop(neutral, 0xff783c96)[0]); // (120,60,150) is not sky and should not go black
            assertTrue(id + " purple", purple > 40);
        }
    }

    @Test public void deepInfraredIsMonochromeAndFoliageOutshinesSky() throws Exception {
        FilmStock stock = readProfile("ir850");
        int[] out = develop(stock, 0xff3c642d, 0xff5a8cdc);
        for (int pixel : out) {
            assertEquals((pixel >> 16) & 255, (pixel >> 8) & 255);
            assertEquals((pixel >> 8) & 255, pixel & 255);
        }
        assertTrue((out[0] & 255) > (out[1] & 255) + 80);
    }

    @Test public void theFourLooksHaveDistinctFoliageAndSkyResponses() throws Exception {
        int leaf = 0xff3c642d;       // medium green foliage
        int sky = 0xff5a8cdc;        // clear blue sky
        int leafLuma = luma(leaf), skyLuma = luma(sky);

        FilmStock full = neutralToneCopyOf(readProfile("fullspectrum"));
        int[] fullOut = develop(full, leaf, sky);
        assertTrue("full-spectrum should gently lift foliage", luma(fullOut[0]) > leafLuma + 15);
        assertTrue("full-spectrum should retain a bright blue sky", luma(fullOut[1]) > skyLuma - 25);
        assertTrue("full-spectrum foliage should retain visible green", (fullOut[0] >> 8 & 255) > (fullOut[0] & 255));

        FilmStock aero = neutralToneCopyOf(readProfile("ir665"));
        int[] aeroOut = develop(aero, leaf, sky);
        assertTrue("665 nm foliage should be golden", (aeroOut[0] >> 16 & 255) > (aeroOut[0] >> 8 & 255)
                && (aeroOut[0] >> 8 & 255) > (aeroOut[0] & 255));
        assertTrue("665 nm sky should stay strongly blue", (aeroOut[1] & 255) > (aeroOut[1] >> 16 & 255) * 2);

        FilmStock classic = neutralToneCopyOf(readProfile("ir720"));
        int[] classicOut = develop(classic, leaf, sky);
        int leafMax = Math.max(classicOut[0] >> 16 & 255,
                Math.max(classicOut[0] >> 8 & 255, classicOut[0] & 255));
        int leafMin = Math.min(classicOut[0] >> 16 & 255,
                Math.min(classicOut[0] >> 8 & 255, classicOut[0] & 255));
        assertTrue("720 nm foliage should approach cream/white", leafMax - leafMin < 55);
        assertTrue("720 nm foliage should be much brighter than the source", luma(classicOut[0]) > leafLuma + 70);
        assertTrue("720 nm sky should remain blue", (classicOut[1] & 255) > (classicOut[1] >> 16 & 255));
        assertTrue("720 nm clear sky should be darker than its source", luma(classicOut[1]) < skyLuma - 45);

        FilmStock deep = neutralToneCopyOf(readProfile("ir850"));
        int[] deepOut = develop(deep, leaf, sky);
        for (int pixel : deepOut) {
            assertEquals((pixel >> 16) & 255, (pixel >> 8) & 255);
            assertEquals((pixel >> 8) & 255, pixel & 255);
        }
        assertTrue("850 nm foliage should strongly outshine the sky", luma(deepOut[0]) > luma(deepOut[1]) + 100);
    }

    @Test public void warmSkinAndPurpleAreNotMistakenForFoliageOrClearSky() throws Exception {
        FilmStock stock = neutralToneCopyOf(readProfile("ir720"));
        int[] out = develop(stock, 0xff3c642d, 0xffb4826e, 0xff78285a, 0xff5a8cdc, 0xff286496);
        assertTrue("foliage should lift more than skin", luma(out[0]) > luma(out[1]) + 30);
        assertTrue("purple should not be crushed like clear sky", luma(out[2]) > luma(out[3]) + 10);
        assertTrue("purple should retain usable midtone detail", luma(out[2]) > 45);
        assertTrue("water should be treated more gently than clear sky", luma(out[4]) > luma(out[3]) + 10);
    }

    @Test public void legacySpectralMatricesPreserveNeutralsWithoutNegativeChannelWeights() throws Exception {
        for (String id : IR_IDS) {
            FilmStock stock = readProfile(id);
            for (int row = 0; row < 3; row++) {
                double sum = 0;
                for (int column = 0; column < 4; column++) {
                    double value = stock.irOut[row * 4 + column];
                    assertTrue(id + " matrix coefficient", value >= 0);
                    sum += value;
                }
                assertEquals(id + " matrix row " + row, 1.0, sum, 1e-9);
            }
            assertEquals(id + " profile revision", 2, stock.profileRevision);
        }
    }

    @Test public void workerSnapshotKeepsInfraredValues() throws Exception {
        FilmStock source = readProfile("ir720");
        double[] values = WorkerJob.spectralValues(source);
        assertEquals(15, values.length);
        FilmStock copy = new FilmStock("x", "X", "");
        assertFalse(copy.spectral);
        WorkerJob.applySpectralValues(copy, values);
        assertTrue(copy.spectral);
        assertEquals(source.irGreen, copy.irGreen, 0);
        assertEquals(source.irBlue, copy.irBlue, 0);
        assertEquals(source.irRed, copy.irRed, 0);
        assertArrayEquals(source.irOut, copy.irOut, 0);
        assertArrayEquals(values, WorkerJob.spectralValues(copy), 0);
    }

    @Test public void glowSharpenAndStripsWorkWithTheInfraredStage() throws Exception {
        FilmStock stock = readProfile("ir850");
        DevelopSettings s = DevelopSettings.forStock(stock);
        s.detail = 70;
        s.halation = 10;
        s.grain = 0;
        int w = 41, h = 37;
        int[] input = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) input[y * w + x] = x < w / 2 ? 0xff3c642d : 0xff5a8cdc;
        int[] small = new int[8 * 6];
        java.util.Arrays.fill(small, 0xff78a050);
        FilmLook whole = new FilmLook(stock, s, 5, w, h);
        assertTrue(whole.wantsGlow());
        whole.setGlow(small, 8, 6);
        int[] expected = new int[w * h];
        whole.process(input, w, h, 0, h, expected, 0);

        FilmLook strips = new FilmLook(stock, s, 5, w, h);
        strips.setGlow(small, 8, 6);
        int[] actual = new int[w * h];
        int margin = strips.margin(), step = 8;
        for (int row = 0; row < h; row += step) {
            int rows = Math.min(step, h - row);
            int top = Math.max(0, row - margin), bottom = Math.min(h, row + rows + margin);
            int[] src = new int[w * (bottom - top)], dst = new int[w * rows];
            System.arraycopy(input, top * w, src, 0, src.length);
            strips.process(src, w, bottom - top, row - top, rows, dst, row);
            System.arraycopy(dst, 0, actual, row * w, dst.length);
        }
        assertArrayEquals(expected, actual);
    }

    /** The infrared stage and nothing else: no tone curve, tint, grain, glow or saturation change. */
    private static FilmStock neutralToneCopyOf(FilmStock ir) {
        FilmStock s = new FilmStock("t", "T", "");
        s.spectral = true;
        s.irGreen = ir.irGreen; s.irBlue = ir.irBlue; s.irRed = ir.irRed;
        System.arraycopy(ir.irOut, 0, s.irOut, 0, 12);
        s.bw = ir.bw;
        return s;
    }

    private static int[] develop(FilmStock stock, int... pixels) {
        DevelopSettings settings = DevelopSettings.forStock(stock);
        settings.grain = 0;
        settings.halation = 0;
        settings.detail = 50;
        int[] output = new int[pixels.length];
        new FilmLook(stock, settings, 1, pixels.length, 1).process(pixels, pixels.length, 1, 0, 1, output, 0);
        return output;
    }

    private static int luma(int pixel) {
        return (77 * (pixel >> 16 & 255) + 151 * (pixel >> 8 & 255) + 28 * (pixel & 255)) >> 8;
    }

    private static FilmStock read(String text) throws Exception {
        ByteArrayInputStream in = new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
        return FilmStock.read("custom.film", in, false);
    }

    private static FilmStock readProfile(String id) throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        if (java.util.Arrays.asList(IR_IDS).contains(id)) {
            directory = new File("src/test/resources/legacy");
            if (!directory.isDirectory()) directory = new File("app/src/test/resources/legacy");
        }
        FileInputStream in = new FileInputStream(new File(directory, id + ".film"));
        try {
            return FilmStock.read(id + ".film", in, true);
        } finally {
            in.close();
        }
    }
}
