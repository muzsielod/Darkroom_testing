package org.darkroom;

import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilmGrainRegressionTest {
    @Test public void grainIsDeterministicForTheSameSeedAndInputs() {
        int[] widths = { 1, 17, 127, 1025, 2049, 6016, 201 };
        int[] heights = { 19, 33, 65, 41, 21, 17, 37 };
        for (int scenario = 0; scenario < widths.length; scenario++) {
            int width = widths[scenario], height = heights[scenario];
            Random random = new Random(100 + scenario);
            int[] input = new int[width * height];
            int[] first = new int[input.length], second = new int[input.length];
            for (int i = 0; i < input.length; i++) input[i] = random.nextInt() | 0xff000000;
            FilmStock stock = new FilmStock("test", "Test", "");
            stock.grainSize = scenario % 4 + 1;
            stock.grainColor = scenario % 2 == 0 ? 0.65 : 0;
            stock.bw = scenario == 5;
            DevelopSettings settings = new DevelopSettings();
            settings.grain = scenario == 6 ? 0 : 80;
            settings.detail = scenario == 2 ? 30 : scenario == 3 ? 75 : 50;
            settings.halation = scenario == 4 ? 50 : 0;
            FilmLook firstLook = new FilmLook(stock, settings, 73, width, height);
            FilmLook secondLook = new FilmLook(stock, settings, 73, width, height);
            if (settings.halation > 0) {
                int[] glow = new int[48];
                for (int i = 0; i < glow.length; i++) glow[i] = random.nextInt() | 0xff000000;
                firstLook.setGlow(glow, 8, 6);
                secondLook.setGlow(glow, 8, 6);
            }
            firstLook.process(input, width, height, 0, height, first, 0);
            secondLook.process(input, width, height, 0, height, second, 0);
            assertArrayEquals("scenario " + scenario, first, second);
        }
    }

    @Test public void grainCellScalesWithOutputResolution() {
        assertEquals(4, FilmLook.grainCellForSize(1732, 1155, 1));
        assertEquals(8, FilmLook.grainCellForSize(3464, 2310, 1));
        assertEquals(16, FilmLook.grainCellForSize(3464, 2310, 2));
        assertEquals(8, FilmLook.grainCellForSize(1732, 1155, 2));
        // Full and half-size outputs of the same source retain the same relative grain scale.
        assertEquals(FilmLook.grainCellForSize(3464, 2310, 1) / 2,
            FilmLook.grainCellForSize(1732, 1155, 1));
    }


    @Test public void grainContainsSpatialCorrelationBeyondSinglePixelNoise() {
        int width = 256, height = 192;
        int[] input = new int[width * height], output = new int[input.length];
        java.util.Arrays.fill(input, 0xff808080);
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 100;
        new FilmLook(stock, settings, 23, width, height).process(input, width, height, 0, height, output, 0);

        double near = horizontalCovariance(output, width, height, 1);
        double medium = horizontalCovariance(output, width, height, 4);
        double distant = horizontalCovariance(output, width, height, 24);
        assertTrue("adjacent grain should share fine spatial structure", near > distant);
        assertTrue("the medium/coarse layers should remain correlated beyond one pixel", medium > distant);
    }

    @Test public void grainOffLeavesTheNeutralPipelineUntouched() {
        int width = 31, height = 19;
        int[] input = new int[width * height], output = new int[input.length];
        Random random = new Random(91);
        for (int i = 0; i < input.length; i++) input[i] = random.nextInt() | 0xff000000;
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        new FilmLook(new FilmStock("test", "Test", ""), settings, 3, width, height)
            .process(input, width, height, 0, height, output, 0);
        assertArrayEquals(input, output);
    }

    private static double horizontalCovariance(int[] pixels, int width, int height, int lag) {
        double mean = 0;
        for (int pixel : pixels) mean += pixel & 255;
        mean /= pixels.length;
        double sum = 0;
        long count = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width - lag; x++) {
                double a = (pixels[y * width + x] & 255) - mean;
                double b = (pixels[y * width + x + lag] & 255) - mean;
                sum += a * b;
                count++;
            }
        }
        return sum / count;
    }

    @Test public void grainIsIdenticalAcrossOddStripBoundaries() {
        int width = 137, height = 117;
        int[] input = new int[width * height], whole = new int[input.length], strips = new int[input.length];
        Random random = new Random(42);
        for (int i = 0; i < input.length; i++) input[i] = random.nextInt() | 0xff000000;
        FilmStock stock = new FilmStock("test", "Test", "");
        stock.grainSize = 2;
        stock.grainColor = 0.8;
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 100;
        new FilmLook(stock, settings, 123, width, height).process(input, width, height, 0, height, whole, 0);
        FilmLook look = new FilmLook(stock, settings, 123, width, height);
        for (int y = 0; y < height; y += 7) {
            int rows = Math.min(7, height - y);
            int[] src = new int[width * rows], dst = new int[src.length];
            System.arraycopy(input, y * width, src, 0, src.length);
            look.process(src, width, rows, 0, rows, dst, y);
            System.arraycopy(dst, 0, strips, y * width, dst.length);
        }
        assertArrayEquals(whole, strips);
    }
}
