package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class HalationTest {
    @Test public void brightPointCreatesSoftTintedHaloAroundSource() {
        int width = 65, height = 65, center = (height / 2) * width + width / 2;
        int[] source = new int[width * height];
        java.util.Arrays.fill(source, 0xff000000);
        source[center] = 0xffffffff;

        FilmStock stock = new FilmStock("cine", "Cine", "");
        stock.halationRadius = 0.04;
        stock.halationThreshold = 0.62;
        stock.halationSoftness = 0.20;
        stock.halationBloom = 0.55;
        stock.halationR = 1.0;
        stock.halationG = 0.25;
        stock.halationB = 0.06;
        DevelopSettings settings = settingsWithHalation(100);
        FilmLook look = new FilmLook(stock, settings, 1, width, height);
        look.setGlow(source, width, height);
        int[] output = new int[source.length];
        look.process(source, width, height, 0, height, output, 0);

        int halo = output[center + 1];
        int r = halo >> 16 & 255, g = halo >> 8 & 255, b = halo & 255;
        assertTrue("halo should reach pixels around a bright source", r > 0);
        assertTrue("stock tint should be red-dominant", r > g && g > b);
        assertEquals("source highlight should remain white", 255, output[center] >> 16 & 255);
        assertEquals(255, output[center] >> 8 & 255);
        assertEquals(255, output[center] & 255);
    }

    @Test public void softKneeDoesNotGlowOnOrdinaryMidtones() {
        int width = 32, height = 32;
        int[] source = new int[width * height];
        java.util.Arrays.fill(source, 0xffb4b4b4);
        FilmStock stock = new FilmStock("plain", "Plain", "");
        stock.halationThreshold = 0.70;
        stock.halationSoftness = 0.12;
        stock.halationBloom = 0.5;
        DevelopSettings settings = settingsWithHalation(100);
        FilmLook look = new FilmLook(stock, settings, 1, width, height);
        look.setGlow(source, width, height);
        int[] output = new int[source.length];
        look.process(source, width, height, 0, height, output, 0);
        assertArrayEquals("sub-threshold neutral mids should not acquire a halo", source, output);
    }

    @Test public void saturatedRedPracticalCanTriggerHalation() {
        int width = 65, height = 65, center = (height / 2) * width + width / 2;
        int[] source = new int[width * height];
        java.util.Arrays.fill(source, 0xff000000);
        source[center] = 0xffff0000;
        FilmStock stock = new FilmStock("cine800t", "CineStill 800T", "");
        stock.halationRadius = 0.04;
        stock.halationThreshold = 0.54;
        stock.halationSoftness = 0.24;
        stock.halationBloom = 0.6;
        stock.halationR = 1.0;
        stock.halationG = 0.25;
        stock.halationB = 0.08;
        FilmLook look = new FilmLook(stock, settingsWithHalation(100), 1, width, height);
        look.setGlow(source, width, height);
        int[] output = new int[source.length];
        look.process(source, width, height, 0, height, output, 0);
        int halo = output[center + 1];
        assertTrue("bright saturated red light should contribute to halation", (halo >> 16 & 255) > 0);
        assertTrue((halo >> 16 & 255) > (halo >> 8 & 255));
    }

    @Test public void broadDiffusionExtendsBeyondTheTightCore() {
        int width = 65, height = 65, center = (height / 2) * width + width / 2;
        int[] source = new int[width * height];
        java.util.Arrays.fill(source, 0xff000000);
        source[center] = 0xffffffff;

        FilmStock coreOnly = new FilmStock("core", "Core", "");
        coreOnly.halationRadius = 0.08;
        coreOnly.halationBloom = 0;
        FilmStock withBloom = new FilmStock("bloom", "Bloom", "");
        withBloom.halationRadius = 0.08;
        withBloom.halationBloom = 1;
        int[] a = developWithGlow(coreOnly, source, width, height);
        int[] b = developWithGlow(withBloom, source, width, height);
        int far = center + 8;
        assertTrue("broad diffusion should extend the visible glow", (b[far] & 255) > (a[far] & 255));
    }

    @Test public void glowRadiusUsesTheImageLongEdge() {
        assertEquals(40, FilmLook.scaledHalationRadius(40, 800));
        assertEquals(20, FilmLook.scaledHalationRadius(40, 400));
    }

    @Test public void previewSamplingUsesTheLongEdgeForPortraitAndLandscape() {
        assertEquals(8, FilmLook.halationPreviewSampleSize(6000, 4000));
        assertEquals(8, FilmLook.halationPreviewSampleSize(4000, 6000));
        assertEquals(1, FilmLook.halationPreviewSampleSize(800, 600));
        assertEquals(2, FilmLook.halationPreviewSampleSize(801, 600));
    }

    private static int[] developWithGlow(FilmStock stock, int[] source, int width, int height) {
        FilmLook look = new FilmLook(stock, settingsWithHalation(100), 1, width, height);
        look.setGlow(source, width, height);
        int[] output = new int[source.length];
        look.process(source, width, height, 0, height, output, 0);
        return output;
    }

    private static DevelopSettings settingsWithHalation(int value) {
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        settings.halation = value;
        settings.contrast = 50;
        settings.saturation = 50;
        settings.highlightTone = 50;
        settings.shadowTone = 50;
        return settings;
    }
}
