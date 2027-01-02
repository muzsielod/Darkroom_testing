package org.darkroom;

import android.content.SharedPreferences;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilmSettingsTest {
    @Test public void sliderIndicesUpdateCorrespondingSettings() {
        DevelopSettings settings = new DevelopSettings();
        for (int i = 0; i < 8; i++) settings.setSliderValue(i, 10 + i);
        assertEquals(10, settings.highlightTone);
        assertEquals(11, settings.shadowTone);
        assertEquals(12, settings.grain);
        assertEquals(13, settings.detail);
        assertEquals(14, settings.halation);
        assertEquals(15, settings.contrast);
        assertEquals(16, settings.saturation);
        assertEquals(17, settings.highlightRolloff);
        settings.setSliderValue(8, 4);
        assertEquals(4, settings.bwFilter);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnknownSliderIndex() {
        new DevelopSettings().setSliderValue(9, 50);
    }

    @Test public void dateImprintDefaultsOffAndRespectsSavedChoice() {
        final Map<String, Boolean> values = new HashMap<String, Boolean>();
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            FilmSettingsTest.class.getClassLoader(), new Class<?>[] { SharedPreferences.class },
            new InvocationHandler() {
                public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("getBoolean".equals(method.getName())) {
                        Boolean value = values.get((String) args[0]);
                        return value != null ? value : args[1];
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
            });
        assertFalse(Prefs.dateImprint(prefs));
        values.put("dateImprint", true);
        assertTrue(Prefs.dateImprint(prefs));
        values.put("dateImprint", false);
        assertFalse(Prefs.dateImprint(prefs));
    }

    @Test public void initialValuesReflectStock() {
        FilmStock stock = new FilmStock("gold", "Gold", "");
        stock.grain = 0.45;
        stock.halation = 0.35;
        stock.contrast = 1.08;
        stock.sat = 1.14;
        DevelopSettings s = DevelopSettings.forStock(stock);
        assertEquals(23, s.grain);
        assertEquals(4, s.halation);
        assertEquals(54, s.contrast);
        assertEquals(57, s.saturation);
        assertEquals(50, s.highlightTone);
    }

    @Test public void grainSliderChangesActualOutput() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xff808080);
        int[] clean = new int[256], grain = new int[256];
        new FilmLook(stock, s, 9, 16, 16).process(source, 16, 16, 0, 16, clean, 0);
        s.grain = 100;
        new FilmLook(stock, s, 9, 16, 16).process(source, 16, 16, 0, 16, grain, 0);
        assertFalse(java.util.Arrays.equals(clean, grain));
    }

    @Test public void grainHasSpatiallyClusteredTexture() {
        int width = 128, height = 96;
        int[] source = new int[width * height], result = new int[source.length];
        java.util.Arrays.fill(source, 0xff808080);
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 100;
        new FilmLook(stock, settings, 17, width, height).process(source, width, height, 0, height, result, 0);

        long adjacentDifference = 0, distantDifference = 0;
        int adjacentCount = 0, distantCount = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width - 24; x++) {
                adjacentDifference += Math.abs((result[y * width + x] & 255)
                    - (result[y * width + x + 1] & 255));
                distantDifference += Math.abs((result[y * width + x] & 255)
                    - (result[y * width + x + 24] & 255));
                adjacentCount++;
                distantCount++;
            }
        }
        assertTrue("nearby grain should vary more smoothly",
            adjacentDifference * distantCount < distantDifference * adjacentCount);
    }

    @Test public void grainIsReducedInDeepShadowsAndHighlights() {
        int width = 128, height = 96;
        int[] dark = new int[width * height], mid = new int[dark.length], bright = new int[dark.length];
        java.util.Arrays.fill(dark, 0xff101010);
        java.util.Arrays.fill(mid, 0xff808080);
        java.util.Arrays.fill(bright, 0xfff0f0f0);
        int[] darkResult = new int[dark.length], midResult = new int[dark.length], brightResult = new int[dark.length];
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 100;
        FilmLook look = new FilmLook(stock, settings, 23, width, height);
        look.process(dark, width, height, 0, height, darkResult, 0);
        look.process(mid, width, height, 0, height, midResult, 0);
        look.process(bright, width, height, 0, height, brightResult, 0);
        assertTrue(variance(midResult) > variance(darkResult));
        assertTrue(variance(midResult) > variance(brightResult));
    }

    @Test public void grainIsConsistentAcrossStripBoundaries() {
        int width = 40, height = 31, stripRows = 7;
        int[] source = new int[width * height], whole = new int[source.length], strips = new int[source.length];
        java.util.Arrays.fill(source, 0xff808080);
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 100;
        new FilmLook(stock, settings, 31, width, height).process(source, width, height, 0, height, whole, 0);
        FilmLook stripLook = new FilmLook(stock, settings, 31, width, height);
        for (int y = 0; y < height; y += stripRows) {
            int rows = Math.min(stripRows, height - y);
            int[] input = new int[width * rows], output = new int[width * rows];
            System.arraycopy(source, y * width, input, 0, input.length);
            stripLook.process(input, width, rows, 0, rows, output, y);
            System.arraycopy(output, 0, strips, y * width, output.length);
        }
        assertArrayEquals(whole, strips);
    }

    private static double variance(int[] pixels) {
        double mean = 0;
        for (int pixel : pixels) mean += pixel & 255;
        mean /= pixels.length;
        double variance = 0;
        for (int pixel : pixels) {
            double difference = (pixel & 255) - mean;
            variance += difference * difference;
        }
        return variance / pixels.length;
    }

    @Test public void blackAndWhiteStaysMonochromeAtMaximumSaturation() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        stock.bw = true;
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        s.saturation = 100;
        int[] result = new int[1];
        new FilmLook(stock, s, 1, 1, 1).process(new int[] {0xffee3311}, 1, 1, 0, 1, result, 0);
        assertEquals((result[0] >> 16) & 255, (result[0] >> 8) & 255);
        assertEquals((result[0] >> 8) & 255, result[0] & 255);
    }

    @Test public void contrastAndSaturationControlsChangeOutput() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        int[] source = { 0xffc86432 };
        int[] low = new int[1], high = new int[1];
        s.contrast = 25;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, low, 0);
        s.contrast = 75;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, high, 0);
        assertTrue(((high[0] >> 16) & 255) > ((low[0] >> 16) & 255));
        s.contrast = 50;
        s.saturation = 0;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, low, 0);
        s.saturation = 50;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, high, 0);
        assertEquals((low[0] >> 16) & 255, low[0] & 255);
        assertTrue(((high[0] >> 16) & 255) > (high[0] & 255));
    }

    @Test public void zeroHalationDisablesGlow() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings s = new DevelopSettings();
        assertFalse(new FilmLook(stock, s, 1, 1, 1).wantsGlow());
        s.halation = 50;
        assertTrue(new FilmLook(stock, s, 1, 1, 1).wantsGlow());
    }

    @Test public void rolloffCompressesHighlightsWithoutChangingMidtones() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        int[] ramp = new int[256];
        for (int i = 0; i < ramp.length; i++) ramp[i] = 0xff000000 | i << 16 | i << 8 | i;
        int[] neutral = new int[256], soft = new int[256];
        new FilmLook(stock, settings, 1, 256, 1).process(ramp, 256, 1, 0, 1, neutral, 0);
        settings.highlightRolloff = 100;
        new FilmLook(stock, settings, 1, 256, 1).process(ramp, 256, 1, 0, 1, soft, 0);
        for (int i = 0; i <= 165; i++) assertEquals("midtone " + i, neutral[i], soft[i]);
        for (int i = 1; i < 256; i++) assertTrue("monotonic " + i, (soft[i] & 255) >= (soft[i - 1] & 255));
        assertTrue((soft[230] & 255) < (neutral[230] & 255));
        assertTrue(((soft[255] & 255) - (soft[230] & 255)) <
                   ((neutral[255] & 255) - (neutral[230] & 255)));
        assertTrue((soft[255] & 255) > (soft[230] & 255));
    }

    @Test public void rolloffDefaultsToStockAndPreservesLegacyWhenAbsent() {
        FilmStock stock = new FilmStock("test", "Test", "");
        assertEquals(0, DevelopSettings.forStock(stock).highlightRolloff);
        stock.highlightRolloff = 30;
        assertEquals(30, DevelopSettings.forStock(stock).highlightRolloff);
    }

    @Test public void filmRevisionResetsOnlyThatFilmsSettings() {
        SharedPreferences prefs = preferences();
        FilmStock gold = new FilmStock("gold", "Gold", "");
        FilmStock tmax = new FilmStock("tmax", "T-Max", "");
        gold.contrast = 1.10;
        DevelopSettings goldSettings = Prefs.settings(prefs, gold);
        assertEquals(55, goldSettings.contrast);
        goldSettings.contrast = 80;
        goldSettings.grain = 77;
        Prefs.save(prefs, gold, goldSettings);
        DevelopSettings other = Prefs.settings(prefs, tmax);
        other.contrast = 33;
        Prefs.save(prefs, tmax, other);

        assertEquals(80, Prefs.settings(prefs, gold).contrast);
        gold.contrast = 1.20;
        gold.profileRevision++;
        DevelopSettings reset = Prefs.settings(prefs, gold);
        assertEquals(60, reset.contrast);
        assertEquals(20, reset.grain);
        assertEquals(60, Prefs.settings(prefs, gold).contrast);
        assertEquals(33, Prefs.settings(prefs, tmax).contrast);
        reset.contrast = 65;
        Prefs.save(prefs, gold, reset);
        assertEquals(65, Prefs.settings(prefs, gold).contrast);
    }

    @Test public void unversionedSettingsAndGlobalSettingsAreReset() {
        SharedPreferences prefs = preferences();
        prefs.edit().putInt("film.gold.contrast", 99).putInt("grain", 99)
                .putInt("halation", 99).commit();
        FilmStock gold = new FilmStock("gold", "Gold", "");
        DevelopSettings settings = Prefs.settings(prefs, gold);
        assertEquals(50, settings.contrast);
        assertEquals(20, settings.grain);
        assertEquals(3, settings.halation);
        assertEquals(1, prefs.getInt("film.gold.profileRevision", 0));
    }

    @Test public void monochromeFilterIsSavedSeparatelyPerFilm() {
        SharedPreferences prefs = preferences();
        FilmStock hp5 = new FilmStock("hp5", "HP5", "");
        FilmStock trix = new FilmStock("trix", "Tri-X", "");
        DevelopSettings hp5Settings = Prefs.settings(prefs, hp5);
        hp5Settings.bwFilter = 3;
        Prefs.save(prefs, hp5, hp5Settings);
        DevelopSettings trixSettings = Prefs.settings(prefs, trix);
        assertEquals(0, trixSettings.bwFilter);
        trixSettings.bwFilter = 4;
        Prefs.save(prefs, trix, trixSettings);
        assertEquals(3, Prefs.settings(prefs, hp5).bwFilter);
        assertEquals(4, Prefs.settings(prefs, trix).bwFilter);
    }

    @Test public void failedCommitRestoresOldSettingsInMemory() {
        boolean[] fail={false};
        SharedPreferences prefs=preferences(fail);
        FilmStock film=new FilmStock("test","Test","");
        DevelopSettings settings=Prefs.settings(prefs,film);
        settings.contrast=83;
        fail[0]=true;
        try {
            Prefs.save(prefs,film,settings);
            fail("Expected save error");
        } catch (IllegalStateException expected) {}
        assertEquals(50,Prefs.settings(prefs,film).contrast);
    }

    private static SharedPreferences preferences() { return preferences(new boolean[]{false}); }

    private static SharedPreferences preferences(final boolean[] shouldFail) {
        final Map<String, Integer> data = new HashMap<String, Integer>();
        final Map<String, Integer> pending = new HashMap<String, Integer>();
        final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                FilmSettingsTest.class.getClassLoader(), new Class<?>[] { SharedPreferences.Editor.class },
                new InvocationHandler() {
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if ("putInt".equals(method.getName())) {
                            pending.put((String) args[0], (Integer) args[1]);
                            return proxy;
                        }
                        if ("remove".equals(method.getName())) {
                            pending.put((String) args[0], null);
                            return proxy;
                        }
                        if ("commit".equals(method.getName())) {
                            for (Map.Entry<String,Integer> change : pending.entrySet()) {
                                if (change.getValue() == null) data.remove(change.getKey());
                                else data.put(change.getKey(),change.getValue());
                            }
                            pending.clear();
                            if (shouldFail[0]) { shouldFail[0]=false; return false; }
                            return true;
                        }
                        throw new UnsupportedOperationException(method.getName());
                    }
                });
        return (SharedPreferences) Proxy.newProxyInstance(FilmSettingsTest.class.getClassLoader(),
                new Class<?>[] { SharedPreferences.class }, new InvocationHandler() {
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if ("edit".equals(method.getName())) return editor;
                        if ("getAll".equals(method.getName())) return new HashMap<String,Integer>(data);
                        if ("getInt".equals(method.getName())) {
                            Integer value = data.get((String) args[0]);
                            return value != null ? value : args[1];
                        }
                        throw new UnsupportedOperationException(method.getName());
                    }
                });
    }
}
