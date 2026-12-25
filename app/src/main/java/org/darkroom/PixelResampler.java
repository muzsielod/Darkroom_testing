/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.Arrays;

/**
 * Area resampling helpers used by the strip-based half-pixel-count export path.
 *
 * The native implementation mirrors the Java calculation, including double precision,
 * source traversal order and positive-value Math.round semantics. The Java implementation
 * remains the compatibility fallback.
 */
final class PixelResampler {
    private static final double HALF_PIXEL_SCALE = 1.0 / Math.sqrt(2.0);
    private static volatile boolean nativeAvailable;
    private static volatile boolean separableAvailable;
    private static volatile boolean initialized;
    private static volatile String backend = "java_library_unavailable";
    private static volatile long validationMs;
    // Bump when either native resampler kernel's output/ABI contract changes.
    private static final int NATIVE_VALIDATION_REVISION = 1;
    private static final String VALIDATION_PREFS = "darkroom_native_validation";
    static final int NATIVE_TIMING_COUNT = 12;

    /**
     * Load and validate native kernels once. A successful self-test is reusable across app
     * launches only for the same app version, ABI, device build and native validation revision.
     * Missing libraries and failed validations are deliberately never cached.
     */
    static void initialize(Context context) {
        if (initialized) return;
        synchronized (PixelResampler.class) {
            if (initialized) return;
            long validationStarted = System.nanoTime();
            try {
                try {
                    // FilmLook uses this same library; no second native dependency is introduced.
                    System.loadLibrary("darkroom_film");
                    String key = context == null ? null : validationKey(context);
                    SharedPreferences prefs = context == null || key == null ? null
                        : context.getSharedPreferences(VALIDATION_PREFS, Context.MODE_PRIVATE);
                    boolean directPassed = prefs != null
                        && key.equals(prefs.getString("direct_pass_key", ""));
                    if (directPassed) {
                        nativeAvailable = true;
                    } else {
                        nativeAvailable = validateNativeKernel();
                        if (nativeAvailable && prefs != null) {
                            prefs.edit().putString("direct_pass_key", key).commit();
                        }
                    }

                    if (nativeAvailable) {
                        boolean separablePassed = prefs != null
                            && key.equals(prefs.getString("separable_pass_key", ""));
                        if (separablePassed) {
                            separableAvailable = true;
                        } else {
                            try {
                                separableAvailable = validateNativeSeparableKernel();
                                if (separableAvailable && prefs != null) {
                                    prefs.edit().putString("separable_pass_key", key).commit();
                                }
                            } catch (UnsatisfiedLinkError unavailable) {
                                separableAvailable = false;
                            } catch (RuntimeException invalidKernel) {
                                separableAvailable = false;
                            } catch (OutOfMemoryError insufficientScratch) {
                                separableAvailable = false;
                            }
                        }
                    }
                    backend = nativeAvailable
                        ? (separableAvailable ? "native_cpp_separable" : "native_cpp_direct_fallback")
                        : "java_fallback_validation";
                } catch (UnsatisfiedLinkError unavailable) {
                    nativeAvailable = false;
                    separableAvailable = false;
                    backend = "java_fallback_missing_symbol";
                } catch (RuntimeException invalidKernel) {
                    nativeAvailable = false;
                    separableAvailable = false;
                    backend = "java_fallback_validation";
                }
            } finally {
                validationMs = (System.nanoTime() - validationStarted) / 1_000_000L;
                initialized = true;
            }
        }
    }

    /** Compatibility entry point for tests or callers without an Android Context. */
    static void initialize() {
        initialize(null);
    }

    private static String validationKey(Context context) {
        final String version;
        try {
            version = Integer.toString(context.getPackageManager()
                .getPackageInfo(context.getPackageName(), 0).versionCode);
        } catch (Exception unavailable) {
            // Without a trustworthy app version, validate normally but do not persist a pass.
            return null;
        }
        return version + "|" + Build.CPU_ABI + "|" + Build.CPU_ABI2 + "|"
            + Build.FINGERPRINT + "|native-resampler-r" + NATIVE_VALIDATION_REVISION;
    }

    static long validationTimeMs() {
        return validationMs;
    }

    /** Immutable source-to-output geometry for one image size. */
    static final class Plan {
        final int sourceWidth, sourceHeight, outputWidth, outputHeight;
        final AxisMap horizontal, vertical;

        Plan(int sourceWidth, int sourceHeight, int outputWidth, int outputHeight) {
            if (sourceWidth <= 0 || sourceHeight <= 0 || outputWidth <= 0 || outputHeight <= 0) {
                throw new IllegalArgumentException("Invalid resampling dimensions");
            }
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
            this.outputWidth = outputWidth;
            this.outputHeight = outputHeight;
            this.horizontal = new AxisMap(sourceWidth, outputWidth);
            this.vertical = new AxisMap(sourceHeight, outputHeight);
        }
    }

    /** Package-visible arrays are passed directly to JNI; their contents are immutable. */
    static final class AxisMap {
        final int stride;
        final int[] first, limit;
        final double[] weights;
        final double[] weightSums;

        AxisMap(int sourceCount, int outputCount) {
            double scale = sourceCount / (double) outputCount;
            long maxSamples = (long) Math.ceil(scale) + 1L;
            long weightCount = (long) outputCount * maxSamples;
            if (maxSamples <= 0 || maxSamples > Integer.MAX_VALUE
                    || weightCount > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Resampling dimensions are too large");
            }
            stride = (int) maxSamples;
            first = new int[outputCount];
            limit = new int[outputCount];
            weights = new double[(int) weightCount];
            weightSums = new double[outputCount];

            for (int output = 0; output < outputCount; output++) {
                // Keep the operation order identical to the former per-pixel calculation.
                double start = output * scale;
                double end = (output + 1) * scale;
                int sourceStart = (int) Math.floor(start);
                int sourceLimit = Math.min(sourceCount, (int) Math.ceil(end));
                first[output] = sourceStart;
                limit[output] = sourceLimit;
                int base = output * stride;
                double weightSum = 0.0;
                for (int source = sourceStart; source < sourceLimit; source++) {
                    double weight = Math.min(end, source + 1.0) - Math.max(start, source);
                    weights[base + source - sourceStart] = weight;
                    weightSum += weight;
                }
                weightSums[output] = weightSum;
            }
        }
    }

    private PixelResampler() { }


    private static native void nativeResampleRows(
            int[] source, int sourceWidth, int sourceHeight, int sourceTop, int sourceRowCount,
            int[] output, int outputWidth, int outputTop, int outputRows, int outputHeight,
            int[] xFirst, int[] xLimit, double[] xWeights, int xStride,
            int[] yFirst, int[] yLimit, double[] yWeights, int yStride);

    private static native void nativeResampleSeparableRows(
            int[] source, int sourceWidth, int sourceHeight, int sourceTop, int sourceRowCount,
            int[] output, int outputWidth, int outputTop, int outputRows, int outputHeight,
            int[] xFirst, int[] xLimit, double[] xWeights, double[] xWeightSums, int xStride,
            int[] yFirst, int[] yLimit, double[] yWeights, double[] yWeightSums, int yStride,
            long[] timingValues);

    static int halfDimension(int sourceDimension) {
        if (sourceDimension <= 0) throw new IllegalArgumentException("Invalid source dimension");
        return Math.max(1, (int) Math.round(sourceDimension * HALF_PIXEL_SCALE));
    }

    /** Compatibility entry point. Callers processing multiple strips should build a Plan once. */
    static void resampleRows(int[] source, int sourceWidth, int sourceHeight, int sourceTop,
            int sourceRowCount, int[] output, int outputWidth, int outputTop, int outputRows,
            int outputHeight) {
        resampleRows(source, sourceWidth, sourceHeight, sourceTop, sourceRowCount, output,
            outputWidth, outputTop, outputRows, outputHeight,
            new Plan(sourceWidth, sourceHeight, outputWidth, outputHeight));
    }

    /**
     * Area-averages output rows using immutable precomputed geometry. Source pixels outside
     * the supplied source-row window are never accessed.
     */
    static void resampleRows(int[] source, int sourceWidth, int sourceHeight, int sourceTop,
            int sourceRowCount, int[] output, int outputWidth, int outputTop, int outputRows,
            int outputHeight, Plan plan) {
        resampleRows(source, sourceWidth, sourceHeight, sourceTop, sourceRowCount, output,
            outputWidth, outputTop, outputRows, outputHeight, plan, null);
    }

    /** Optional native stage timings are supplied by the diagnostic processing path. */
    static void resampleRows(int[] source, int sourceWidth, int sourceHeight, int sourceTop,
            int sourceRowCount, int[] output, int outputWidth, int outputTop, int outputRows,
            int outputHeight, Plan plan, long[] timingValues) {
        validateArguments(source, sourceWidth, sourceHeight, sourceTop, sourceRowCount,
            output, outputWidth, outputTop, outputRows, outputHeight, plan);
        if (timingValues != null && timingValues.length < NATIVE_TIMING_COUNT) {
            throw new IllegalArgumentException("Native timing buffer is too small");
        }
        if (timingValues != null) Arrays.fill(timingValues, 0L);
        if (outputRows == 0) return;

        if (nativeAvailable) {
            if (separableAvailable) {
                try {
                    nativeResampleSeparableRows(source, sourceWidth, sourceHeight, sourceTop,
                        sourceRowCount, output, outputWidth, outputTop, outputRows, outputHeight,
                        plan.horizontal.first, plan.horizontal.limit, plan.horizontal.weights,
                        plan.horizontal.weightSums, plan.horizontal.stride,
                        plan.vertical.first, plan.vertical.limit, plan.vertical.weights,
                        plan.vertical.weightSums, plan.vertical.stride, timingValues);
                    return;
                } catch (UnsatisfiedLinkError unavailable) {
                    separableAvailable = false;
                    backend = "native_cpp_direct_fallback";
                } catch (OutOfMemoryError insufficientScratch) {
                    separableAvailable = false;
                    backend = "native_cpp_direct_fallback";
                } catch (RuntimeException invalidPlan) {
                    separableAvailable = false;
                    backend = "native_cpp_direct_fallback";
                }
            }
            try {
                nativeResampleRows(source, sourceWidth, sourceHeight, sourceTop, sourceRowCount,
                    output, outputWidth, outputTop, outputRows, outputHeight,
                    plan.horizontal.first, plan.horizontal.limit, plan.horizontal.weights,
                    plan.horizontal.stride, plan.vertical.first, plan.vertical.limit,
                    plan.vertical.weights, plan.vertical.stride);
                return;
            } catch (UnsatisfiedLinkError unavailable) {
                // A stale or incomplete native library must not make photo development fail.
                nativeAvailable = false;
                separableAvailable = false;
                backend = "java_fallback_missing_symbol";
            }
        }

        resampleRowsJava(source, sourceWidth, sourceHeight, sourceTop, sourceRowCount,
            output, outputWidth, outputTop, outputRows, outputHeight, plan);
    }

    static String backendName() {
        return backend;
    }

    /**
     * Small deterministic device-side equivalence test. It exercises irregular dimensions
     * and strip windows before the native kernel is allowed to process a real photograph.
     * A mismatch disables native acceleration for the whole process.
     */
    private static boolean validateNativeKernel() {
        final int[][] sizes = {
            { 7, 5 }, { 13, 11 }, { 31, 23 }, { 48, 37 }
        };
        int random = 0x51a7c3d9;
        for (int test = 0; test < sizes.length; test++) {
            int sourceWidth = sizes[test][0];
            int sourceHeight = sizes[test][1];
            int outputWidth = halfDimension(sourceWidth);
            int outputHeight = halfDimension(sourceHeight);
            int[] source = new int[sourceWidth * sourceHeight];
            for (int i = 0; i < source.length; i++) {
                random = random * 1664525 + 1013904223;
                source[i] = random | 0xff000000;
            }

            Plan plan = new Plan(sourceWidth, sourceHeight, outputWidth, outputHeight);
            int[] expected = new int[outputWidth * outputHeight];
            resampleRowsJava(source, sourceWidth, sourceHeight, 0, sourceHeight,
                expected, outputWidth, 0, outputHeight, outputHeight, plan);

            int[] actual = new int[expected.length];
            int top = 0;
            while (top < outputHeight) {
                int rows = test == sizes.length - 1
                    ? Math.min(outputHeight - top, 64)
                    : Math.min(outputHeight - top, 1 + ((top + test) % 3));
                double yScale = sourceHeight / (double) outputHeight;
                int sourceTop = (int) Math.floor(top * yScale);
                int sourceBottom = Math.min(sourceHeight,
                    (int) Math.ceil((top + rows) * yScale));
                int sourceRowsCount = sourceBottom - sourceTop;
                int[] sourceStrip = new int[sourceWidth * sourceRowsCount];
                System.arraycopy(source, sourceTop * sourceWidth, sourceStrip,
                    0, sourceStrip.length);
                int[] outputStrip = new int[outputWidth * rows];

                nativeResampleRows(sourceStrip, sourceWidth, sourceHeight,
                    sourceTop, sourceRowsCount, outputStrip, outputWidth, top, rows,
                    outputHeight, plan.horizontal.first, plan.horizontal.limit,
                    plan.horizontal.weights, plan.horizontal.stride,
                    plan.vertical.first, plan.vertical.limit,
                    plan.vertical.weights, plan.vertical.stride);
                System.arraycopy(outputStrip, 0, actual, top * outputWidth, outputStrip.length);
                top += rows;
            }
            if (!Arrays.equals(expected, actual)) return false;
        }
        return true;
    }

    /**
     * Checks the two-pass filter against the established direct area resampler.
     * Floating-point reassociation can produce occasional one-code-value differences,
     * so the separable path is accepted only when every tested channel is within 1 LSB.
     */
    private static boolean validateNativeSeparableKernel() {
        final int[][] sizes = {
            { 7, 5 }, { 13, 11 }, { 31, 23 }, { 48, 37 },
            // Tall narrow input crosses a full 64-row output window without a costly startup test.
            { 17, 130 }
        };
        int random = 0x2d19a6b3;
        for (int test = 0; test < sizes.length; test++) {
            int sourceWidth = sizes[test][0];
            int sourceHeight = sizes[test][1];
            int outputWidth = halfDimension(sourceWidth);
            int outputHeight = halfDimension(sourceHeight);
            int[] source = new int[sourceWidth * sourceHeight];
            for (int i = 0; i < source.length; i++) {
                random = random * 1664525 + 1013904223;
                source[i] = random | 0xff000000;
            }

            Plan plan = new Plan(sourceWidth, sourceHeight, outputWidth, outputHeight);
            int[] expected = new int[outputWidth * outputHeight];
            resampleRowsJava(source, sourceWidth, sourceHeight, 0, sourceHeight,
                expected, outputWidth, 0, outputHeight, outputHeight, plan);
            int[] actual = new int[expected.length];

            int top = 0;
            while (top < outputHeight) {
                int rows = test >= sizes.length - 2
                    ? Math.min(outputHeight - top, 64)
                    : Math.min(outputHeight - top, 1 + ((top + test) % 3));
                double yScale = sourceHeight / (double) outputHeight;
                int sourceTop = (int) Math.floor(top * yScale);
                int sourceBottom = Math.min(sourceHeight,
                    (int) Math.ceil((top + rows) * yScale));
                int sourceRowsCount = sourceBottom - sourceTop;
                int[] sourceStrip = new int[sourceWidth * sourceRowsCount];
                System.arraycopy(source, sourceTop * sourceWidth, sourceStrip,
                    0, sourceStrip.length);
                int[] outputStrip = new int[outputWidth * rows];

                nativeResampleSeparableRows(sourceStrip, sourceWidth, sourceHeight,
                    sourceTop, sourceRowsCount, outputStrip, outputWidth, top, rows,
                    outputHeight, plan.horizontal.first, plan.horizontal.limit,
                    plan.horizontal.weights, plan.horizontal.weightSums, plan.horizontal.stride,
                    plan.vertical.first, plan.vertical.limit, plan.vertical.weights,
                    plan.vertical.weightSums, plan.vertical.stride, null);
                System.arraycopy(outputStrip, 0, actual, top * outputWidth, outputStrip.length);
                top += rows;
            }
            // The ring cache must be pixel-identical to the earlier full-scratch
            // separable implementation. Separately, retain the established <=1 LSB
            // comparison against the original direct-area algorithm.
            int[] separableExpected = separableAreaReference(source, sourceWidth,
                sourceHeight, plan);
            if (!Arrays.equals(separableExpected, actual)) return false;
            if (!withinOneCodeValue(expected, actual)) return false;
        }
        return true;
    }

    /** Exact reference for the previous full-buffer two-pass separable calculation. */
    private static int[] separableAreaReference(int[] source, int sourceWidth, int sourceHeight,
            Plan plan) {
        final int outputWidth = plan.outputWidth;
        final int outputHeight = plan.outputHeight;
        final AxisMap x = plan.horizontal;
        final AxisMap y = plan.vertical;
        final double[] horizontal = new double[sourceHeight * outputWidth * 3];

        for (int sy = 0; sy < sourceHeight; sy++) {
            final int sourceRow = sy * sourceWidth;
            final int horizontalRow = sy * outputWidth * 3;
            for (int ox = 0; ox < outputWidth; ox++) {
                double red = 0.0, green = 0.0, blue = 0.0;
                final int weightBase = ox * x.stride;
                for (int sx = x.first[ox]; sx < x.limit[ox]; sx++) {
                    final double weight = x.weights[weightBase + sx - x.first[ox]];
                    final int pixel = source[sourceRow + sx];
                    red += ((pixel >>> 16) & 255) * weight;
                    green += ((pixel >>> 8) & 255) * weight;
                    blue += (pixel & 255) * weight;
                }
                final int index = horizontalRow + ox * 3;
                horizontal[index] = red;
                horizontal[index + 1] = green;
                horizontal[index + 2] = blue;
            }
        }

        final int[] output = new int[outputWidth * outputHeight];
        for (int oy = 0; oy < outputHeight; oy++) {
            final int weightBase = oy * y.stride;
            final int outputRow = oy * outputWidth;
            for (int ox = 0; ox < outputWidth; ox++) {
                double red = 0.0, green = 0.0, blue = 0.0;
                for (int sy = y.first[oy]; sy < y.limit[oy]; sy++) {
                    final double weight = y.weights[weightBase + sy - y.first[oy]];
                    final int index = (sy * outputWidth + ox) * 3;
                    red += horizontal[index] * weight;
                    green += horizontal[index + 1] * weight;
                    blue += horizontal[index + 2] * weight;
                }
                final double total = x.weightSums[ox] * y.weightSums[oy];
                final int red8 = clamp((int) Math.round(red / total));
                final int green8 = clamp((int) Math.round(green / total));
                final int blue8 = clamp((int) Math.round(blue / total));
                output[outputRow + ox] = 0xff000000
                    | (red8 << 16) | (green8 << 8) | blue8;
            }
        }
        return output;
    }

    private static boolean withinOneCodeValue(int[] expected, int[] actual) {
        if (expected.length != actual.length) return false;
        for (int i = 0; i < expected.length; i++) {
            int a = expected[i], b = actual[i];
            if (Math.abs(((a >>> 16) & 255) - ((b >>> 16) & 255)) > 1
                    || Math.abs(((a >>> 8) & 255) - ((b >>> 8) & 255)) > 1
                    || Math.abs((a & 255) - (b & 255)) > 1) return false;
        }
        return true;
    }

    private static void validateArguments(int[] source, int sourceWidth, int sourceHeight,
            int sourceTop, int sourceRowCount, int[] output, int outputWidth, int outputTop,
            int outputRows, int outputHeight, Plan plan) {
        if (source == null || output == null || plan == null
                || sourceWidth <= 0 || sourceHeight <= 0
                || outputWidth <= 0 || outputHeight <= 0 || sourceTop < 0
                || outputTop < 0 || outputRows < 0 || (long) outputTop + outputRows > outputHeight
                || sourceRowCount < 0 || (long) sourceTop + sourceRowCount > sourceHeight
                || (long) source.length < (long) sourceWidth * sourceRowCount
                || (long) output.length < (long) outputWidth * outputRows
                || plan.sourceWidth != sourceWidth || plan.sourceHeight != sourceHeight
                || plan.outputWidth != outputWidth || plan.outputHeight != outputHeight) {
            throw new IllegalArgumentException("Invalid resampling arguments");
        }
    }

    /** Exact Java fallback and reference path retained for devices without the native symbol. */
    private static void resampleRowsJava(int[] source, int sourceWidth, int sourceHeight,
            int sourceTop, int sourceRowCount, int[] output, int outputWidth, int outputTop,
            int outputRows, int outputHeight, Plan plan) {
        AxisMap xMap = plan.horizontal;
        AxisMap yMap = plan.vertical;
        for (int oy = outputTop; oy < outputTop + outputRows; oy++) {
            int sy0 = yMap.first[oy], sy1 = yMap.limit[oy];
            int yWeightBase = oy * yMap.stride;
            int outRow = (oy - outputTop) * outputWidth;
            for (int ox = 0; ox < outputWidth; ox++) {
                int sx0 = xMap.first[ox], sx1 = xMap.limit[ox];
                int xWeightBase = ox * xMap.stride;
                double red = 0.0, green = 0.0, blue = 0.0, total = 0.0;
                for (int sy = sy0; sy < sy1; sy++) {
                    double wy = yMap.weights[yWeightBase + sy - sy0];
                    int localY = sy - sourceTop;
                    if (localY < 0 || localY >= sourceRowCount) {
                        throw new IllegalArgumentException("Source row window does not cover requested output");
                    }
                    int sourceRow = localY * sourceWidth;
                    for (int sx = sx0; sx < sx1; sx++) {
                        double wx = xMap.weights[xWeightBase + sx - sx0];
                        double weight = wx * wy;
                        int pixel = source[sourceRow + sx];
                        red += ((pixel >>> 16) & 255) * weight;
                        green += ((pixel >>> 8) & 255) * weight;
                        blue += (pixel & 255) * weight;
                        total += weight;
                    }
                }
                int r = clamp((int) Math.round(red / total));
                int g = clamp((int) Math.round(green / total));
                int b = clamp((int) Math.round(blue / total));
                output[outRow + ox] = 0xff000000 | (r << 16) | (g << 8) | b;
            }
        }
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
