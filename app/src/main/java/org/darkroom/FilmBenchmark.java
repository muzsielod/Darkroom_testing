/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Time the real film kernel on a full-width strip. Each thread owns its FilmLook scratch. */
final class FilmBenchmark {
    interface Monitor {
        long cpuNs();
        String affinity();
        void record(String line) throws IOException;
        void check() throws InterruptedException, IOException;
    }

    private static final int WIDTH = 6000, HEIGHT = 32, TOP = 1968, TRIALS = 6;
    private static final int HALF = WIDTH * HEIGHT / 2;
    private final int[] pixels = pattern(WIDTH * HEIGHT);
    private final int[] reference = new int[2 * HALF];
    private final int[] upper = new int[HALF], lower = new int[HALF];
    private final FilmLook primary, helper;
    private final Monitor monitor;

    FilmBenchmark(FilmStock film, Monitor monitor) {
        this.monitor = monitor;
        DevelopSettings settings = DevelopSettings.forStock(film);
        if (settings.detail != 50) throw new IllegalArgumentException("Benchmark requires neutral Detail");
        primary = new FilmLook(film, settings, 19381, WIDTH, 4000);
        helper = new FilmLook(film, settings, 19381, WIDTH, 4000);
        int[] glow = pattern(150 * 100);
        primary.setGlow(glow, 150, 100);
        helper.setGlow(glow, 150, 100);
    }

    private static int[] pattern(int count) {
        int[] rgb = new int[count];
        int seed = 89143;
        for (int i = 0; i < count; i++) {
            seed = 1664525 * seed + 1013904223;
            rgb[i] = 0xff000000 | (seed >>> 8);
        }
        return rgb;
    }

    private long half(boolean first) {
        long start = monitor.cpuNs();
        int offset = first ? 0 : HEIGHT / 2;
        (first ? primary : helper).process(pixels, WIDTH, HEIGHT, offset,
            HEIGHT / 2, first ? upper : lower, TOP + offset);
        return monitor.cpuNs() - start;
    }

    private final Callable<Long> second = new Callable<Long>() {
        public Long call() { return half(false); }
    };

    private long measure(ExecutorService pool, boolean dual, int trial)
            throws IOException, InterruptedException, ExecutionException {
        monitor.check();
        long start = System.nanoTime();
        long cpu, other = 0;
        if (dual) {
            Future<Long> task = pool.submit(second);
            cpu = half(true);
            other = task.get();
        } else {
            long before = monitor.cpuNs();
            primary.process(pixels, WIDTH, HEIGHT, 0, HEIGHT, reference, TOP);
            cpu = monitor.cpuNs() - before;
        }
        long wall = System.nanoTime() - start;
        if (!"C++".equals(FilmLook.processingBackend()) || wall <= 0)
            throw new IOException("Native film backend or timer unavailable");
        monitor.record("RUN trial=" + trial + " threads=" + (dual ? 2 : 1)
            + " wall_us=" + wall / 1000 + " primary_cpu_us=" + cpu / 1000
            + " helper_cpu_us=" + other / 1000 + " cpu_per_wall="
            + (cpu > 0 && (!dual || other > 0) ? format((cpu + other) / (double)wall) : "unknown"));
        return wall;
    }

    static double median(long[] values) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        int m = sorted.length / 2;
        return (sorted[m] + (double)sorted[(sorted.length - 1) / 2]) / 2;
    }

    private static String format(double value) {
        return String.format(Locale.US, "%.3f", value);
    }

    String run() throws IOException, InterruptedException {
        if (!"C++".equals(FilmLook.processingBackend())) throw new IOException("Native film unavailable");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            String affinity = pool.submit(new Callable<String>() {
                public String call() { return monitor.affinity(); }
            }).get();
            monitor.record("FILM portra400 native_cpp width=6000 rows=32 synthetic seed=19381"
                + " primary_allowed=" + monitor.affinity() + " helper_allowed=" + affinity
                + " warmup_trial=0 measured_pairs=" + TRIALS);
            long[] one = new long[TRIALS], two = new long[TRIALS];
            for (int i = 0; i <= TRIALS; i++) {
                boolean dualFirst = (i & 1) != 0;
                long a = measure(pool, dualFirst, i);
                long b = measure(pool, !dualFirst, i);
                for (int k = 0; k < HALF; k++) {
                    if (reference[k] != upper[k] || reference[k + HALF] != lower[k])
                        throw new IOException("Pixel mismatch trial=" + i + " half_index=" + k);
                }
                if (i > 0) {
                    one[i-1] = dualFirst ? b : a;
                    two[i-1] = dualFirst ? a : b;
                }
            }
            monitor.check();
            double ratio = median(one) / median(two);
            monitor.record("RESULT one_ms=" + format(median(one)/1e6)
                + " two_ms=" + format(median(two)/1e6) + " speedup=" + format(ratio)
                + " efficiency_pct=" + format(50 * ratio) + " mismatched_pixels=0");
            return format(ratio) + "x speedup. Pixels match.";
        } catch (ExecutionException failed) {
            throw new IOException("Benchmark helper failed: " + failed.getCause(), failed);
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
