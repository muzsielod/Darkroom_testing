/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

/**
 * Area resampling helpers used by the strip-based half-pixel-count export path.
 * The output dimensions are scaled by sqrt(1/2), preserving aspect ratio while
 * reducing total pixels by 50% rather than reducing each dimension by 50%.
 *
 * Sampling geometry is immutable and reusable. The precomputed weights use the same
 * double-precision expressions and accumulation order as the original implementation.
 */
final class PixelResampler {
    private static final double HALF_PIXEL_SCALE = 1.0 / Math.sqrt(2.0);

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

    /** Per-output-coordinate source bounds and the exact area overlap for each source sample. */
    private static final class AxisMap {
        final int stride;
        final int[] first, limit;
        final double[] weights;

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

            for (int output = 0; output < outputCount; output++) {
                // Keep the operation order identical to the former per-pixel calculation.
                double start = output * scale;
                double end = (output + 1) * scale;
                int sourceStart = (int) Math.floor(start);
                int sourceLimit = Math.min(sourceCount, (int) Math.ceil(end));
                first[output] = sourceStart;
                limit[output] = sourceLimit;
                int base = output * stride;
                for (int source = sourceStart; source < sourceLimit; source++) {
                    weights[base + source - sourceStart] =
                        Math.min(end, source + 1.0) - Math.max(start, source);
                }
            }
        }
    }

    private PixelResampler() { }

    static int halfDimension(int sourceDimension) {
        if (sourceDimension <= 0) throw new IllegalArgumentException("Invalid source dimension");
        return Math.max(1, (int) Math.round(sourceDimension * HALF_PIXEL_SCALE));
    }

    /**
     * Compatibility entry point. Callers processing multiple strips should build a Plan once
     * and use the overload below so coordinate and overlap calculations are not repeated.
     */
    static void resampleRows(int[] source, int sourceWidth, int sourceHeight, int sourceTop,
            int sourceRowCount, int[] output, int outputWidth, int outputTop, int outputRows,
            int outputHeight) {
        resampleRows(source, sourceWidth, sourceHeight, sourceTop, sourceRowCount, output,
            outputWidth, outputTop, outputRows, outputHeight,
            new Plan(sourceWidth, sourceHeight, outputWidth, outputHeight));
    }

    /**
     * Area-averages output rows using immutable precomputed geometry. Source pixels outside
     * the supplied source-row window are never accessed. Weighted sums retain the original
     * source-row/source-column iteration order to preserve exact 8-bit output values.
     */
    static void resampleRows(int[] source, int sourceWidth, int sourceHeight, int sourceTop,
            int sourceRowCount, int[] output, int outputWidth, int outputTop, int outputRows,
            int outputHeight, Plan plan) {
        if (source == null || output == null || plan == null || sourceWidth <= 0 || sourceHeight <= 0
                || outputWidth <= 0 || outputHeight <= 0 || sourceTop < 0
                || outputTop < 0 || outputRows < 0 || outputTop + outputRows > outputHeight
                || sourceRowCount < 0 || sourceTop + sourceRowCount > sourceHeight
                || (long) source.length < (long) sourceWidth * sourceRowCount
                || (long) output.length < (long) outputWidth * outputRows
                || plan.sourceWidth != sourceWidth || plan.sourceHeight != sourceHeight
                || plan.outputWidth != outputWidth || plan.outputHeight != outputHeight) {
            throw new IllegalArgumentException("Invalid resampling arguments");
        }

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
