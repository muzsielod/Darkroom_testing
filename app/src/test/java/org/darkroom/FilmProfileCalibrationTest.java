package org.darkroom;

import java.io.File;
import java.io.FileInputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

/** Guardrails for the stock-family tuning pass. Values are creative targets, not lab data. */
public class FilmProfileCalibrationTest {
    private static final String[] COLOUR_IDS = {
        "cine400d", "cine800t", "colorplus200", "ektar100", "gold200", "kodachrome64",
        "lomo800", "portra160", "portra400", "portra800", "pro400h", "provia100f",
        "superia400", "ultramax400", "velvia50", "vision250d", "vista100", "vista200"
    };
    private static final String[] BW_IDS = {
        "acros100ii", "apx100", "delta3200", "fp4plus125", "hp5plus400", "plusx125", "tmax400", "trix400"
    };
    private static final String[] SPECTRAL_IDS = { "fullspectrum", "ir665", "ir720", "ir850" };

    @Test public void profileRevisionsResetOnlyTheProfilesChangedInTheirTuningPasses() throws Exception {
        for (String id : COLOUR_IDS) {
            FilmStock stock = readBuiltIn(id);
            assertEquals(id, 5, stock.profileRevision);
            assertFalse(id + " should be colour", stock.bw);
            assertFalse(id + " should not be spectral", stock.spectral);
        }
        Map<String, Integer> bwRevisions = new HashMap<String, Integer>();
        bwRevisions.put("acros100ii", 2);
        bwRevisions.put("apx100", 4);
        bwRevisions.put("delta3200", 2);
        bwRevisions.put("fp4plus125", 3);
        bwRevisions.put("hp5plus400", 3);
        bwRevisions.put("plusx125", 3);
        bwRevisions.put("tmax400", 3);
        bwRevisions.put("trix400", 3);
        for (Map.Entry<String, Integer> entry : bwRevisions.entrySet()) {
            FilmStock stock = readBuiltIn(entry.getKey());
            assertEquals(entry.getKey(), (int) entry.getValue(), stock.profileRevision);
            assertTrue(entry.getKey() + " should be monochrome", stock.bw);
            assertFalse(entry.getKey() + " should not be spectral", stock.spectral);
        }
        for (String id : SPECTRAL_IDS) {
            FilmStock stock = readBuiltIn(id);
            assertEquals(id, 3, stock.profileRevision);
            assertTrue(id + " should use the spectral stage", stock.spectral);
        }
        assertEquals(30, COLOUR_IDS.length + BW_IDS.length + SPECTRAL_IDS.length);
    }

    @Test public void negativeAndConsumerColourFamiliesHaveOrderedDefaults() throws Exception {
        FilmStock p160 = readBuiltIn("portra160");
        FilmStock p400 = readBuiltIn("portra400");
        FilmStock p800 = readBuiltIn("portra800");
        assertTrue(p160.sat < p400.sat && p400.sat < p800.sat);
        assertTrue(p160.grain < p400.grain && p400.grain < p800.grain);
        assertTrue(p160.toneShoulder < p400.toneShoulder);

        FilmStock colorPlus = readBuiltIn("colorplus200");
        FilmStock gold = readBuiltIn("gold200");
        FilmStock ultra = readBuiltIn("ultramax400");
        assertTrue(colorPlus.sat < gold.sat && gold.sat < ultra.sat);
        assertTrue(colorPlus.grain < ultra.grain);
        assertTrue(gold.hueSat[1] > colorPlus.hueSat[1]);
    }

    @Test public void slideAndMotionPictureStocksRemainVisuallyDistinct() throws Exception {
        FilmStock provia = readBuiltIn("provia100f");
        FilmStock ektar = readBuiltIn("ektar100");
        FilmStock velvia = readBuiltIn("velvia50");
        assertTrue(provia.sat < ektar.sat && ektar.sat < velvia.sat);
        assertTrue(provia.contrast < velvia.contrast);
        assertTrue(velvia.hueSat[3] > provia.hueSat[3]);

        FilmStock vision = readBuiltIn("vision250d");
        FilmStock daylight = readBuiltIn("cine400d");
        FilmStock tungsten = readBuiltIn("cine800t");
        assertTrue(vision.contrast < daylight.contrast);
        assertTrue(tungsten.halation > vision.halation);
        assertTrue(tungsten.grain > daylight.grain);
    }

    @Test public void monochromeStocksKeepDistinctGrainAndSensitivityTargets() throws Exception {
        FilmStock acros = readBuiltIn("acros100ii");
        FilmStock fp4 = readBuiltIn("fp4plus125");
        FilmStock hp5 = readBuiltIn("hp5plus400");
        FilmStock triX = readBuiltIn("trix400");
        FilmStock delta = readBuiltIn("delta3200");
        assertTrue(acros.grain < fp4.grain && fp4.grain < hp5.grain);
        assertTrue(hp5.grain < triX.grain && triX.grain < delta.grain);
        for (String id : BW_IDS) {
            FilmStock stock = readBuiltIn(id);
            assertTrue(id, stock.bw);
            double total = stock.bwRedSensitivity + stock.bwGreenSensitivity + stock.bwBlueSensitivity;
            assertEquals(id, 1.0, total, 0.0001);
        }
    }

    @Test public void profileGradesSeparateRepresentativeColourSwatches() throws Exception {
        int[] source = {
            0xffd7a47d, // skin / warm neutral
            0xff4f8a45, // foliage
            0xff6da8d8, // blue sky
            0xffe6a34a, // warm light
            0xff9e5aa3, // purple flower
            0xff808080  // neutral grey
        };
        int[] portra = develop(readBuiltIn("portra400"), source);
        int[] gold = develop(readBuiltIn("gold200"), source);
        int[] velvia = develop(readBuiltIn("velvia50"), source);
        assertFalse("Portra and Gold should not collapse to the same grade", Arrays.equals(portra, gold));
        assertFalse("Ektar-like vivid response should differ from pastel Portra", Arrays.equals(
            develop(readBuiltIn("ektar100"), source), portra));
        assertFalse("Velvia response should differ from Provia", Arrays.equals(velvia,
            develop(readBuiltIn("provia100f"), source)));
        assertFalse("consumer and motion-picture stocks should remain different", Arrays.equals(gold,
            develop(readBuiltIn("vision250d"), source)));
    }

    @Test public void monochromeProfileWeightsProduceDistinctTonalSeparations() throws Exception {
        int[] source = { 0xffcc4545, 0xff45b65a, 0xff477ed0, 0xffc4c4c4 };
        int[] acros = develop(readBuiltIn("acros100ii"), source);
        int[] trix = develop(readBuiltIn("trix400"), source);
        int[] delta = develop(readBuiltIn("delta3200"), source);
        assertFalse(Arrays.equals(acros, trix));
        assertFalse(Arrays.equals(trix, delta));
        for (int[] pixels : new int[][] { acros, trix, delta }) {
            for (int pixel : pixels) {
                assertEquals((pixel >> 16) & 255, (pixel >> 8) & 255);
                assertEquals((pixel >> 8) & 255, pixel & 255);
            }
        }
    }

    private static int[] develop(FilmStock stock, int[] source) {
        DevelopSettings settings = DevelopSettings.forStock(stock);
        settings.grain = 0;
        settings.halation = 0;
        settings.detail = 50;
        int[] output = new int[source.length];
        new FilmLook(stock, settings, 19, source.length, 1)
            .process(source, source.length, 1, 0, 1, output, 0);
        return output;
    }

    private static FilmStock readBuiltIn(String id) throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        FileInputStream in = new FileInputStream(new File(directory, id + ".film"));
        try { return FilmStock.read(id + ".film", in, true); }
        finally { in.close(); }
    }
}
