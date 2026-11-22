package org.darkroom;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class MonochromeResponseTest {
    @Test public void filterWeightsAreNormalisedAndHaveExpectedOrdering() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        stock.bw = true;
        int[] neutral = FilmLook.monochromeWeights(stock, 0);
        int[] yellow = FilmLook.monochromeWeights(stock, 1);
        int[] orange = FilmLook.monochromeWeights(stock, 2);
        int[] red = FilmLook.monochromeWeights(stock, 3);
        int[] green = FilmLook.monochromeWeights(stock, 4);
        int[] blue = FilmLook.monochromeWeights(stock, 5);
        for (int[] weights : new int[][] { neutral, yellow, orange, red, green, blue }) {
            assertEquals(65536, weights[0] + weights[1] + weights[2]);
            assertTrue(weights[0] >= 0 && weights[1] >= 0 && weights[2] >= 0);
        }
        assertTrue(yellow[2] < neutral[2]);
        assertTrue(orange[2] < yellow[2]);
        assertTrue(red[2] < orange[2]);
        assertTrue(green[1] > neutral[1]);
        assertTrue(blue[2] > neutral[2]);
    }

    @Test public void neutralGreyIsPreservedByEveryFilter() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        for (int filter = 0; filter <= 5; filter++) {
            int[] w = FilmLook.monochromeWeights(stock, filter);
            assertEquals(128, FilmLook.monochromeLuma(128, 128, 128, w[0], w[1], w[2]));
        }
    }

    @Test public void redFilterDarkensBlueSkyMoreThanYellowAndOrange() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        stock.bw = true;
        DevelopSettings settings = cleanSettings();
        int pixel = 0xff3060d8;
        int neutral = developOne(stock, settings, 0, pixel);
        int yellow = developOne(stock, settings, 1, pixel);
        int orange = developOne(stock, settings, 2, pixel);
        int red = developOne(stock, settings, 3, pixel);
        assertTrue(neutral > yellow);
        assertTrue(yellow > orange);
        assertTrue(orange > red);
    }

    @Test public void redAndGreenFiltersChangeTheirCorrespondingSubjects() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        stock.bw = true;
        DevelopSettings settings = cleanSettings();
        int redSubject = 0xffd02018;
        int greenSubject = 0xff20c030;
        int neutralRed = developOne(stock, settings, 0, redSubject);
        int redFilteredRed = developOne(stock, settings, 3, redSubject);
        int greenFilteredRed = developOne(stock, settings, 4, redSubject);
        int neutralGreen = developOne(stock, settings, 0, greenSubject);
        int greenFilteredGreen = developOne(stock, settings, 4, greenSubject);
        assertTrue(redFilteredRed > neutralRed);
        assertTrue(greenFilteredRed < neutralRed);
        assertTrue(greenFilteredGreen > neutralGreen);
    }

    @Test public void everyFilterProducesStrictlyMonochromeOutput() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        stock.bw = true;
        DevelopSettings settings = cleanSettings();
        settings.saturation = 100;
        int[] source = { 0xffd02818, 0xff20c030, 0xff3060d8, 0xffc0b080 };
        for (int filter = 0; filter <= 5; filter++) {
            settings.bwFilter = filter;
            int[] output = new int[source.length];
            new FilmLook(stock, settings, 5, source.length, 1).process(
                source, source.length, 1, 0, 1, output, 0);
            for (int pixel : output) {
                int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
                assertEquals(r, g);
                assertEquals(g, b);
            }
        }
    }

    @Test public void profileSensitivityChangesTheNeutralRendering() {
        FilmStock warm = new FilmStock("warm", "Warm", "");
        warm.bw = true;
        warm.bwRedSensitivity = 0.36;
        warm.bwGreenSensitivity = 0.55;
        warm.bwBlueSensitivity = 0.09;
        FilmStock cool = new FilmStock("cool", "Cool", "");
        cool.bw = true;
        cool.bwRedSensitivity = 0.25;
        cool.bwGreenSensitivity = 0.58;
        cool.bwBlueSensitivity = 0.17;
        DevelopSettings settings = cleanSettings();
        int pixel = 0xffd040a0;
        int a = developOne(warm, settings, 0, pixel);
        int b = developOne(cool, settings, 0, pixel);
        assertNotEquals(a, b);
    }

    @Test public void builtInMonochromeStocksHaveDistinctNeutralResponses() throws Exception {
        String[] ids = { "acros100ii", "apx100", "delta3200", "fp4plus125",
            "hp5plus400", "plusx125", "tmax400", "trix400" };
        Set<String> fingerprints = new HashSet<String>();
        int[] source = new int[64];
        for (int i = 0; i < source.length; i++) {
            int r = i < 16 ? 200 : 40;
            int g = (i % 16) * 12 + 20;
            int b = i < 32 ? 30 : 210;
            source[i] = 0xff000000 | r << 16 | g << 8 | b;
        }
        for (String id : ids) {
            File file = new File("src/main/assets/films/" + id + ".film");
            if (!file.isFile()) file = new File("app/src/main/assets/films/" + id + ".film");
            FileInputStream input = new FileInputStream(file);
            FilmStock stock;
            try { stock = FilmStock.read(file.getName(), input, true); }
            finally { input.close(); }
            assertTrue(id, stock.bw);
            assertFalse(id, stock.spectral);
            assertTrue(id, stock.bwRedSensitivity + stock.bwGreenSensitivity + stock.bwBlueSensitivity > 0);
            DevelopSettings settings = cleanSettings();
            int[] output = new int[source.length];
            new FilmLook(stock, settings, 7, source.length, 1).process(
                source, source.length, 1, 0, 1, output, 0);
            MessageDigest digest = MessageDigest.getInstance("MD5");
            for (int pixel : output) {
                int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
                assertEquals(id, r, g);
                assertEquals(id, g, b);
                digest.update((byte) r);
            }
            StringBuilder fingerprint = new StringBuilder();
            for (byte value : digest.digest()) fingerprint.append(String.format("%02x", value & 255));
            assertTrue(id + " duplicated another stock's neutral response", fingerprints.add(fingerprint.toString()));
        }
    }

    @Test public void legacyCustomMonochromeProfileGetsNeutralDefaults() throws Exception {
        FilmStock stock = FilmStock.read("legacy.film", new ByteArrayInputStream(
            "name=Legacy\nbw=true\n".getBytes(StandardCharsets.UTF_8)), false);
        assertEquals(0.299, stock.bwRedSensitivity, 0.000001);
        assertEquals(0.587, stock.bwGreenSensitivity, 0.000001);
        assertEquals(0.114, stock.bwBlueSensitivity, 0.000001);
        int[] weights = FilmLook.monochromeWeights(stock, 0);
        assertEquals(65536, weights[0] + weights[1] + weights[2]);
    }

    @Test public void invalidMonochromeSensitivityIsRejected() throws Exception {
        for (String text : new String[] {
            "name=Bad\nbw=true\nbwRed=-0.1\n",
            "name=Bad\nbw=true\nbwRed=0\nbwGreen=0\nbwBlue=0\n"
        }) {
            try {
                FilmStock.read("bad.film", new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), false);
                fail("Expected invalid monochrome sensitivity to be rejected");
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test public void monochromeInfraredOutputIgnoresVisibleColourFilter() {
        FilmStock stock = new FilmStock("ir850", "IR 850", "");
        stock.bw = true;
        stock.spectral = true;
        stock.irOut = new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1 };
        DevelopSettings settings = cleanSettings();
        int pixel = 0xff40b080;
        int neutral = developOne(stock, settings, 0, pixel);
        int red = developOne(stock, settings, 3, pixel);
        assertEquals(neutral, red);
        assertTrue(stock.spectral);
    }

    @Test public void filterSettingsClampToSupportedRange() {
        DevelopSettings settings = new DevelopSettings();
        settings.setSliderValue(8, 99);
        assertEquals(5, settings.bwFilter);
        settings.setSliderValue(8, -10);
        assertEquals(0, settings.bwFilter);
    }

    private static DevelopSettings cleanSettings() {
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        settings.detail = 50;
        settings.contrast = 50;
        settings.saturation = 50;
        settings.halation = 0;
        settings.highlightTone = 50;
        settings.shadowTone = 50;
        return settings;
    }

    private static int developOne(FilmStock stock, DevelopSettings settings, int filter, int pixel) {
        settings.bwFilter = filter;
        int[] result = new int[1];
        new FilmLook(stock, settings, 7, 1, 1).process(new int[] { pixel }, 1, 1, 0, 1, result, 0);
        return result[0] & 255;
    }
}
