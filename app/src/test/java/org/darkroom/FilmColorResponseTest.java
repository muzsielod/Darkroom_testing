package org.darkroom;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilmColorResponseTest {
    @Test public void legacyCustomProfilesKeepNeutralHueResponse() throws Exception {
        FilmStock stock = read("name=Legacy\ncontrast=1.1\n");
        for (int i = 0; i < 8; i++) {
            assertEquals(0, stock.hueShift[i], 0);
            assertEquals(0, stock.hueSat[i], 0);
        }
        int[] source = { 0xff808080, 0xffd08040 };
        int[] output = develop(stock, source);
        FilmStock legacyWithoutHue = new FilmStock("plain", "Plain", "");
        int[] baseline = develop(legacyWithoutHue, source);
        assertArrayEquals(baseline, output);
    }

    @Test public void parserAcceptsHueResponseAndRejectsUnsafeValues() throws Exception {
        FilmStock stock = read("name=Hue\nhueShiftOrange=4.5\nhueSatGreen=-0.2\n");
        assertEquals(4.5, stock.hueShift[1], 0.0001);
        assertEquals(-0.2, stock.hueSat[3], 0.0001);
        for (String property : new String[] { "hueShiftBlue=31", "hueSatRed=-0.51", "hueSatCyan=NaN",
                "toneToe=0.13", "toneShoulder=0.81" }) {
            try {
                read("name=Bad\n" + property + "\n");
                fail("Expected invalid hue property: " + property);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test public void hueSaturationTargetsItsOwnColourFamilyAndPreservesGreys() throws Exception {
        FilmStock stock = read("name=Red boost\nhueSatRed=0.35\nhueSatOrange=0.35\n");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        settings.halation = 0;
        settings.saturation = 50;
        int[] source = { 0xffd07858, 0xff40b060, 0xff808080 };
        int[] output = new int[3];
        new FilmLook(stock, settings, 1, 3, 1).process(source, 3, 1, 0, 1, output, 0);
        int sourceRedChroma = ((source[0] >> 16) & 255) - (source[0] & 255);
        int outputRedChroma = ((output[0] >> 16) & 255) - (output[0] & 255);
        assertTrue("red/orange chroma should increase", outputRedChroma > sourceRedChroma);
        assertEquals("neutral stays neutral", (output[2] >> 16) & 255, output[2] & 255);
        assertTrue("green should not be accidentally boosted", Math.abs(((output[1] >> 16) & 255) - (output[1] & 255))
            <= Math.abs(((source[1] >> 16) & 255) - (source[1] & 255)) + 1);
    }

    @Test public void builtInColourStocksHaveDistinctResponsesAndBwStocksRemainUntouched() throws Exception {
        FilmStock portra = readBuiltIn("portra400");
        FilmStock gold = readBuiltIn("gold200");
        FilmStock velvia = readBuiltIn("velvia50");
        FilmStock hp5 = readBuiltIn("hp5plus400");
        assertEquals(4, portra.profileRevision);
        assertEquals(4, gold.profileRevision);
        assertEquals(4, velvia.profileRevision);
        assertTrue(portra.hueSat[3] < 0); // muted greens
        assertTrue(gold.hueSat[1] > 0);   // warm orange response
        assertTrue(velvia.hueSat[3] > portra.hueSat[3]);
        assertTrue(portra.toneToe > 0);
        assertTrue(portra.toneShoulder > velvia.toneShoulder);
        for (int i = 0; i < 8; i++) {
            assertEquals(0, hp5.hueShift[i], 0);
            assertEquals(0, hp5.hueSat[i], 0);
        }
    }

    @Test public void everyStandardColourProfileHasAnExplicitHueGrade() throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        File[] files = directory.listFiles();
        assertNotNull(files);
        int count = 0;
        for (File file : files) {
            if (!file.getName().endsWith(".film")) continue;
            FileInputStream in = new FileInputStream(file);
            FilmStock stock;
            try { stock = FilmStock.read(file.getName(), in, true); }
            finally { in.close(); }
            if (stock.bw || stock.spectral) continue;
            boolean active = stock.toneToe != 0 || stock.toneShoulder != 0;
            for (int i = 0; i < 8; i++) active |= stock.hueShift[i] != 0 || stock.hueSat[i] != 0;
            assertTrue(stock.id + " should have stock-specific colour response", active);
            count++;
        }
        assertEquals(18, count);
    }

    @Test public void filmToeLiftsShadowsAndShoulderCompressesHighlights() {
        FilmStock neutral = new FilmStock("neutral", "Neutral", "");
        FilmStock negative = new FilmStock("negative", "Negative", "");
        negative.toneToe = 0.05;
        negative.toneShoulder = 0.45;
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        settings.halation = 0;
        settings.contrast = 50;
        settings.saturation = 50;
        int[] source = { 0xff282828, 0xffe8e8e8 };
        int[] baseline = new int[2], developed = new int[2];
        new FilmLook(neutral, settings, 1, 2, 1).process(source, 2, 1, 0, 1, baseline, 0);
        new FilmLook(negative, settings, 1, 2, 1).process(source, 2, 1, 0, 1, developed, 0);
        assertTrue("toe should lift shadow density", (developed[0] & 255) > (baseline[0] & 255));
        assertTrue("shoulder should retain bright highlight detail", (developed[1] & 255) < (baseline[1] & 255));
    }

    private static FilmStock read(String text) throws Exception {
        return FilmStock.read("custom.film",
            new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII)), false);
    }

    private static FilmStock readBuiltIn(String id) throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        FileInputStream in = new FileInputStream(new File(directory, id + ".film"));
        try { return FilmStock.read(id + ".film", in, true); }
        finally { in.close(); }
    }

    private static int[] develop(FilmStock stock, int[] source) {
        int[] output = new int[source.length];
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        settings.halation = 0;
        settings.saturation = 50;
        new FilmLook(stock, settings, 3, source.length, 1)
            .process(source, source.length, 1, 0, 1, output, 0);
        return output;
    }
}
