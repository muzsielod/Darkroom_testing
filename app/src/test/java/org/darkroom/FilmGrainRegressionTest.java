package org.darkroom;

import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilmGrainRegressionTest {
    @Test public void matchesOriginalPixelOutputAcrossGrainAndProcessingSettings() {
        int[] widths = { 1, 17, 127, 1025, 2049, 6016, 201 };
        int[] heights = { 19, 33, 65, 41, 21, 17, 37 };
        long[] expected = {
            6484660853418064887L, -1748242679484418344L, -8907659493763297730L,
            -5103854565332090245L, -5330072470742534220L, 5787945027380182196L,
            -1769724592643531954L
        };
        for (int scenario = 0; scenario < widths.length; scenario++) {
            int width = widths[scenario], height = heights[scenario];
            Random random = new Random(100 + scenario);
            int[] input = new int[width * height], output = new int[input.length];
            for (int i = 0; i < input.length; i++) input[i] = random.nextInt() | 0xff000000;
            FilmStock stock = new FilmStock("test", "Test", "");
            stock.grainSize = scenario % 4 + 1;
            stock.grainColor = scenario % 2 == 0 ? 0.65 : 0;
            stock.bw = scenario == 5;
            DevelopSettings settings = new DevelopSettings();
            settings.grain = scenario == 6 ? 0 : 80;
            settings.detail = scenario == 2 ? 30 : scenario == 3 ? 75 : 50;
            settings.halation = scenario == 4 ? 50 : 0;
            FilmLook look = new FilmLook(stock, settings, 73, width, height);
            if (settings.halation > 0) {
                int[] glow = new int[48];
                for (int i = 0; i < glow.length; i++) glow[i] = random.nextInt() | 0xff000000;
                look.setGlow(glow, 8, 6);
            }
            look.process(input, width, height, 0, height, output, 0);
            long hash = 1;
            for (int pixel : output) hash = hash * 31 + pixel;
            assertEquals("scenario " + scenario, expected[scenario], hash);
        }
    }

    @Test public void grainIsIdenticalAcrossOddStripBoundaries() {
        int width = 137, height = 37;
        int[] input = new int[width * height], whole = new int[input.length], strips = new int[input.length];
        Random random = new Random(42);
        for (int i = 0; i < input.length; i++) input[i] = random.nextInt() | 0xff000000;
        FilmStock stock = new FilmStock("test", "Test", "");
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
