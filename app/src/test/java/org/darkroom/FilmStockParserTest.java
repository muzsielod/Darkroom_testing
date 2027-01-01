package org.darkroom;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilmStockParserTest {
    @Test public void newLooksAreDistinctAndGrouped() throws Exception {
        int[] source = new int[256];
        for (int i=0; i<256; i++) source[i] = 0xff000000 | i<<16 | (255-i)<<8 | ((i*7)&255);
        java.util.Set<Integer> renders = new java.util.HashSet<Integer>();
        for (String id : new String[]{"f3fsday","f3fsnight","f3irdeep","astia","classicchrome","classicneg","eterna","bleach","nostalgicneg","proneg","realaace","vision800t"}) {
            FilmStock film = readBuiltIn(id);
            assertFalse(film.name.contains("(F3)"));
            assertEquals(id.startsWith("f3") ? "Special" : id.equals("vision800t") ? "Kodak" : "Fujifilm",
                FilmGrid.brandName(film));
            assertTrue(id, renders.add(java.util.Arrays.hashCode(develop(film, source))));
        }
    }

    @Test public void allBuiltInProfilesParse() throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        File[] files = directory.listFiles();
        assertNotNull(files);
        int count = 0;
        for (File file : files) {
            if (!file.getName().endsWith(".film")) continue;
            FileInputStream in = new FileInputStream(file);
            try {
                FilmStock stock = FilmStock.read(file.getName(), in, true);
                assertTrue(stock.builtIn);
                assertEquals(file.getName().substring(0, file.getName().length() - 5), stock.id);
                assertFalse(stock.name.isEmpty());
                assertEquals(stock.id, stock.artwork);
                assertTrue(stock.id, FilmCardArtwork.supports(stock.artwork));
                count++;
            } finally {
                in.close();
            }
        }
        assertEquals(38, count);
    }

    @Test public void everyBuiltInDevelopsColorInputWithoutCameraLink() throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        File[] files = directory.listFiles();
        assertNotNull(files);
        int[] source = new int[256];
        for (int i = 0; i < source.length; i++) {
            int r = 30 + (i * 3) % 190, g = 35 + (i * 5) % 180, b = 25 + (i * 7) % 180;
            source[i] = 0xff000000 | r << 16 | g << 8 | b;
        }
        int count = 0;
        for (File file : files) {
            if (!file.getName().endsWith(".film")) continue;
            FilmStock stock = readBuiltIn(file.getName().substring(0, file.getName().length() - 5));
            int[] output = develop(stock, source);
            assertFalse(stock.id, java.util.Arrays.equals(source, output));
            boolean colored = false;
            for (int pixel : output) {
                int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
                if (stock.bw) {
                    assertEquals(stock.id, r, g);
                    assertEquals(stock.id, g, b);
                } else if (r != g || g != b) colored = true;
            }
            if (!stock.bw) assertTrue(stock.id, colored);
            count++;
        }
        assertEquals(38, count);
    }

    @Test public void portraitAndMotionPictureProfilesUseRevisedDefaults() throws Exception {
        assertEquals(5, readBuiltIn("portra160").profileRevision);
        assertEquals(5, readBuiltIn("portra400").profileRevision);
        assertEquals(5, readBuiltIn("portra800").profileRevision);
        assertEquals(5, readBuiltIn("pro400h").profileRevision);
        assertEquals(5, readBuiltIn("vision250d").profileRevision);
        for (String id : new String[] { "portra160", "portra400", "portra800", "pro400h", "vision250d" }) {
            FilmStock stock = readBuiltIn(id);
            assertTrue(id, DevelopSettings.forStock(stock).contrast < 50);
            assertTrue(id, DevelopSettings.forStock(stock).saturation < 50);
        }
    }

    @Test public void customProfileUsesSameParserAndLegacyDefaults() throws Exception {
        FilmStock stock = read("name=Custom\ncontrast=1.2\ngrain=0.6\nbw=true\n");
        assertEquals("custom", stock.id);
        assertEquals("Custom", stock.name);
        assertFalse(stock.builtIn);
        assertTrue(stock.bw);
        assertEquals(1.2, stock.contrast, 0.0001);
        assertEquals(0.6, stock.grain, 0.0001);
        assertEquals(0, stock.highlightRolloff);
        assertEquals(1, stock.profileRevision);
    }

    @Test public void newProfilesProduceDistinctColorAndMonochromeLooks() throws Exception {
        FilmStock hp5 = readBuiltIn("hp5plus400");
        FilmStock ultramax = readBuiltIn("ultramax400");
        FilmStock tmax = readBuiltIn("tmax400");
        FilmStock gold = readBuiltIn("gold200");
        assertTrue(hp5.bw);
        assertFalse(ultramax.bw);
        assertTrue(DevelopSettings.forStock(hp5).grain > DevelopSettings.forStock(tmax).grain);
        assertTrue(DevelopSettings.forStock(ultramax).saturation > DevelopSettings.forStock(gold).saturation);

        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xffc08040);
        int[] mono = develop(hp5, source);
        int[] color = develop(ultramax, source);
        int[] oldMono = develop(tmax, source);
        int[] oldColor = develop(gold, source);
        for (int pixel : mono) {
            assertEquals((pixel >> 16) & 255, (pixel >> 8) & 255);
            assertEquals((pixel >> 8) & 255, pixel & 255);
        }
        assertFalse(java.util.Arrays.equals(mono, oldMono));
        assertFalse(java.util.Arrays.equals(color, oldColor));
        assertNotEquals((color[0] >> 16) & 255, color[0] & 255);
    }

    @Test public void additionalProfilesDevelopWithExpectedColorMode() throws Exception {
        String[] ids = { "apx100", "vista200", "cine400d", "pro400h", "provia100f",
            "superia400", "velvia50", "fp4plus125", "kodachrome64", "ektar100",
            "plusx125", "trix400", "vision250d", "lomo800" };
        java.util.Set<String> monochrome = new java.util.HashSet<String>(
            java.util.Arrays.asList("apx100", "fp4plus125", "plusx125", "trix400"));
        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xffc08040);
        for (String id : ids) {
            FilmStock stock = readBuiltIn(id);
            assertEquals(id, monochrome.contains(id), stock.bw);
            int[] output = develop(stock, source);
            assertEquals(256, output.length);
            for (int pixel : output) {
                if (stock.bw) {
                    assertEquals(id, (pixel >> 16) & 255, (pixel >> 8) & 255);
                    assertEquals(id, (pixel >> 8) & 255, pixel & 255);
                }
            }
            if (!stock.bw) assertNotEquals(id, (output[0] >> 16) & 255, output[0] & 255);
        }
    }

    @Test public void invalidProfileValuesAreRejected() throws Exception {
        for (String value : new String[] {
                "profileRevision=0", "profileRevision=NaN", "highlightRolloff=101", "grain=invalid" }) {
            try {
                read(value);
                fail("Expected invalid profile to fail: " + value);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test public void catalogGroupsColourFirstThenSortsByOrderAndName() {
        FilmStock mono = new FilmStock("m", "Mono", "");
        FilmStock zebra = new FilmStock("z", "zebra", "");
        FilmStock apple = new FilmStock("a", "Apple", "");
        FilmStock appleLower = new FilmStock("b", "apple", "");
        mono.bw = true;
        mono.order = 0;
        zebra.order = 1;
        java.util.List<FilmStock> films = new java.util.ArrayList<FilmStock>();
        films.add(mono);
        films.add(zebra);
        films.add(appleLower);
        films.add(apple);
        FilmCatalog.sortFilms(films);
        assertEquals("z", films.get(0).id);
        assertEquals("a", films.get(1).id);
        assertEquals("b", films.get(2).id);
        assertEquals("m", films.get(3).id);
    }

    @Test public void builtInCarouselHasFullNamesArtworkAndCuratedOrder() throws Exception {
        String[] ids = { "gold200", "portra400", "portra160", "portra800", "ultramax400", "colorplus200", "cine800t",
            "superia400", "ektar100", "cine400d", "velvia50", "pro400h", "provia100f",
            "lomo800", "kodachrome64", "vision250d", "vista200", "vista100",
            "hp5plus400", "trix400", "tmax400", "delta3200", "acros100ii",
            "fp4plus125", "apx100", "plusx125" };
        java.util.List<FilmStock> films = new java.util.ArrayList<FilmStock>();
        java.util.Set<String> artwork = new java.util.HashSet<String>();
        for (String id : ids) {
            FilmStock stock = readBuiltIn(id);
            assertEquals(id, stock.artwork);
            assertTrue(id, FilmCardArtwork.supports(stock.artwork));
            assertTrue(id, artwork.add(stock.artwork));
            films.add(stock);
        }
        java.util.Collections.reverse(films);
        FilmCatalog.sortFilms(films);
        for (int i = 0; i < ids.length; i++) {
            assertEquals(ids[i], films.get(i).id);
            assertEquals(ids[i], i >= 18, films.get(i).bw);
            assertTrue(ids[i], films.get(i).name.indexOf(' ') > 0);
        }

        assertEquals("CineStill 800T", readBuiltIn("cine800t").name);
        assertEquals("CineStill 400D", readBuiltIn("cine400d").name);
        assertFalse(FilmCardArtwork.supports("unknown"));
        assertFalse(FilmCardArtwork.supports(null));
    }

    @Test public void newFilmsDevelopWithExpectedModesGrainAndNoHalation() throws Exception {
        int[] pixels = new int[256];
        java.util.Arrays.fill(pixels, 0xffc08040);
        String[] ids = { "portra160", "portra800", "delta3200", "acros100ii" };
        for (int i = 0; i < ids.length; i++) {
            FilmStock stock = readBuiltIn(ids[i]);
            assertEquals(ids[i], i >= 2, stock.bw);
            DevelopSettings settings = DevelopSettings.forStock(stock);
            assertEquals(ids[i], 0, settings.halation);
            assertFalse(ids[i], new FilmLook(stock, settings, 1, 16, 16).wantsGlow());
            int[] output = develop(stock, pixels);
            for (int pixel : output) {
                if (stock.bw) {
                    assertEquals(ids[i], (pixel >> 16) & 255, (pixel >> 8) & 255);
                    assertEquals(ids[i], (pixel >> 8) & 255, pixel & 255);
                }
            }
            if (!stock.bw) assertNotEquals(ids[i], (output[0] >> 16) & 255, output[0] & 255);
        }
        assertTrue(readBuiltIn("portra800").grain > readBuiltIn("portra160").grain);
        assertTrue(readBuiltIn("delta3200").grain > readBuiltIn("acros100ii").grain);
    }

    private static FilmStock read(String text) throws Exception {
        ByteArrayInputStream in = new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
        return FilmStock.read("custom.film", in, false);
    }

    private static FilmStock readBuiltIn(String id) throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        FileInputStream in = new FileInputStream(new File(directory, id + ".film"));
        try {
            return FilmStock.read(id + ".film", in, true);
        } finally {
            in.close();
        }
    }

    private static int[] develop(FilmStock stock, int[] source) {
        int[] output = new int[source.length];
        new FilmLook(stock, DevelopSettings.forStock(stock), 9, 16, 16)
            .process(source, 16, 16, 0, 16, output, 0);
        return output;
    }

    @Test public void filmsWithoutHalationSkipTheGlowPass() throws Exception {
        for (String id : new String[] { "tmax400", "hp5plus400", "apx100", "vista100",
                "vista200", "kodachrome64", "velvia50", "provia100f", "ektar100" }) {
            FilmStock stock = readBuiltIn(id);
            assertEquals(id, 0, DevelopSettings.forStock(stock).halation);
            assertFalse(id, new FilmLook(stock, DevelopSettings.forStock(stock), 1, 8, 8).wantsGlow());
        }
        FilmStock cine = readBuiltIn("cine800t");
        assertTrue(new FilmLook(cine, DevelopSettings.forStock(cine), 1, 8, 8).wantsGlow());
        FilmStock daylight = readBuiltIn("cine400d");
        assertTrue(new FilmLook(daylight, DevelopSettings.forStock(daylight), 1, 8, 8).wantsGlow());
    }

    @Test public void referenceTunedProfilesUseNewRevisionAndStayDistinct() throws Exception {
        for (String id : new String[] { "cine800t", "cine400d", "vista100", "vista200" })
            assertEquals(id, 5, readBuiltIn(id).profileRevision);
        assertEquals(4, readBuiltIn("apx100").profileRevision);
        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xffb08050);
        assertFalse(java.util.Arrays.equals(develop(readBuiltIn("vista100"), source),
            develop(readBuiltIn("vista200"), source)));
        assertFalse(java.util.Arrays.equals(develop(readBuiltIn("cine400d"), source),
            develop(readBuiltIn("cine800t"), source)));
    }

    @Test public void colourMixShiftsHueAndKeepsGreyNeutral() {
        FilmStock plain = new FilmStock("a", "A", "");
        FilmStock mixed = new FilmStock("b", "B", "");
        mixed.mixRG = 0.2;
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        int[] green = { 0xff40a040 }, grey = { 0xff808080 }, a = new int[1], b = new int[1], g = new int[1];
        new FilmLook(plain, s, 1, 1, 1).process(green, 1, 1, 0, 1, a, 0);
        new FilmLook(mixed, s, 1, 1, 1).process(green, 1, 1, 0, 1, b, 0);
        assertTrue(((b[0] >> 16) & 255) > ((a[0] >> 16) & 255));
        new FilmLook(mixed, s, 1, 1, 1).process(grey, 1, 1, 0, 1, g, 0);
        assertEquals((g[0] >> 16) & 255, g[0] & 255);
    }

    @Test public void highlightSaturationRollOffDesaturatesBrightColour() {
        FilmStock plain = new FilmStock("a", "A", "");
        FilmStock rolled = new FilmStock("b", "B", "");
        rolled.satHigh = -1;
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        int[] bright = { 0xffffe0b0 }, a = new int[1], b = new int[1];
        new FilmLook(plain, s, 1, 1, 1).process(bright, 1, 1, 0, 1, a, 0);
        new FilmLook(rolled, s, 1, 1, 1).process(bright, 1, 1, 0, 1, b, 0);
        assertTrue((b[0] >> 16 & 255) - (b[0] & 255) < (a[0] >> 16 & 255) - (a[0] & 255));
    }

    @Test public void colouredGrainDiffersPerChannelButMonoGrainDoesNot() {
        FilmStock mono = new FilmStock("a", "A", "");
        FilmStock coloured = new FilmStock("b", "B", "");
        coloured.grainColor = 1;
        DevelopSettings s = new DevelopSettings();
        s.grain = 100;
        int[] flat = new int[64 * 64];
        java.util.Arrays.fill(flat, 0xff808080);
        int[] m = new int[flat.length], c = new int[flat.length];
        new FilmLook(mono, s, 1, 64, 64).process(flat, 64, 64, 0, 64, m, 0);
        new FilmLook(coloured, s, 1, 64, 64).process(flat, 64, 64, 0, 64, c, 0);
        boolean colourDiffers = false;
        for (int i = 0; i < m.length; i++) {
            assertEquals((m[i] >> 16) & 255, m[i] & 255);
            if (((c[i] >> 16) & 255) != (c[i] & 255)) colourDiffers = true;
        }
        assertTrue(colourDiffers);
    }

    @Test public void haloTintAndRadiusParse() throws Exception {
        FilmStock stock = read("name=H\nhalationRadius=0.05\nhalationR=1\nhalationG=0.2\nhalationB=0\nmixGR=0.04\nsatHigh=-0.2\ngrainColor=0.5\n");
        assertEquals(0.05, stock.halationRadius, 0.0001);
        assertEquals(0.2, stock.halationG, 0.0001);
        assertEquals(0.04, stock.mixGR, 0.0001);
        assertEquals(-0.2, stock.satHigh, 0.0001);
        assertEquals(0.5, stock.grainColor, 0.0001);
    }

    @Test public void halationResponseParametersParseAndValidate() throws Exception {
        FilmStock stock = read("name=H\nhalationThreshold=0.61\nhalationSoftness=0.24\nhalationBloom=0.72\n");
        assertEquals(0.61, stock.halationThreshold, 0.0001);
        assertEquals(0.24, stock.halationSoftness, 0.0001);
        assertEquals(0.72, stock.halationBloom, 0.0001);
        for (String property : new String[] { "halationThreshold=0.1", "halationSoftness=0.8", "halationBloom=1.1", "halationBloom=NaN" }) {
            try {
                read("name=Bad\n" + property + "\n");
                fail("Expected invalid halation parameter: " + property);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

}
