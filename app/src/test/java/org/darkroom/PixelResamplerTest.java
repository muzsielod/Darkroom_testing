package org.darkroom;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class PixelResamplerTest {
    @Test public void halfModeHalvesPixelCountNotEachDimension() {
        int fullWidth = 4000, fullHeight = 6000;
        int halfWidth = PixelResampler.halfDimension(fullWidth);
        int halfHeight = PixelResampler.halfDimension(fullHeight);
        assertEquals(2828, halfWidth);
        assertEquals(4243, halfHeight);
        double ratio = (double) halfWidth * halfHeight / ((double) fullWidth * fullHeight);
        assertEquals(0.5, ratio, 0.0001);
        assertTrue(halfWidth < fullWidth && halfHeight < fullHeight);
    }

    @Test public void apscSizedSourceAlsoProducesHalfOfItsOwnPixelCount() {
        // Representative ~12 MP APS-C JPEG; half mode should produce ~6 MP.
        int sourceWidth = 4000, sourceHeight = 3000;
        int outWidth = PixelResampler.halfDimension(sourceWidth);
        int outHeight = PixelResampler.halfDimension(sourceHeight);
        assertEquals(2828, outWidth);
        assertEquals(2121, outHeight);
        assertEquals(6_000_000L, (long) outWidth * outHeight, 2500L);
    }

    @Test public void areaResamplingAveragesSourcePixelAreas() {
        int[] source = new int[16];
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
            int value = x + y * 10;
            source[y * 4 + x] = 0xff000000 | (value << 16);
        }
        int[] output = new int[4];
        PixelResampler.resampleRows(source, 4, 4, 0, 4, output, 2, 0, 2, 2);
        assertEquals(6, (output[0] >>> 16) & 255);
        assertEquals(8, (output[1] >>> 16) & 255);
        assertEquals(26, (output[2] >>> 16) & 255);
        assertEquals(28, (output[3] >>> 16) & 255);
    }

    @Test public void outputIsIdenticalWhenRequestedInSeparateStrips() {
        int width = 7, height = 5, outWidth = 5, outHeight = 4;
        int[] source = new int[width * height];
        for (int i = 0; i < source.length; i++) {
            int r = (i * 37) & 255, g = (i * 19) & 255, b = (i * 11) & 255;
            source[i] = 0xff000000 | (r << 16) | (g << 8) | b;
        }
        int[] whole = new int[outWidth * outHeight];
        PixelResampler.resampleRows(source, width, height, 0, height,
            whole, outWidth, 0, outHeight, outHeight);

        int[] strips = new int[outWidth * outHeight];
        int[] oneRow = new int[outWidth];
        for (int top = 0; top < outHeight; top++) {
            double scaleY = height / (double) outHeight;
            int sourceTop = (int) Math.floor(top * scaleY);
            int sourceBottom = Math.min(height, (int) Math.ceil((top + 1) * scaleY));
            int[] sourceStrip = new int[width * (sourceBottom - sourceTop)];
            System.arraycopy(source, sourceTop * width, sourceStrip, 0, sourceStrip.length);
            PixelResampler.resampleRows(sourceStrip, width, height, sourceTop,
                sourceBottom - sourceTop, oneRow, outWidth, top, 1, outHeight);
            System.arraycopy(oneRow, 0, strips, top * outWidth, outWidth);
        }
        assertArrayEquals(whole, strips);
    }


    @Test public void pipelineResampledSourceReadsCorrectRowsAcrossStripBoundaries() throws Exception {
        final int sourceWidth = 9, sourceHeight = 7;
        final int outputWidth = PixelResampler.halfDimension(sourceWidth);
        final int outputHeight = PixelResampler.halfDimension(sourceHeight);
        final int[] sourcePixels = new int[sourceWidth * sourceHeight];
        for (int i = 0; i < sourcePixels.length; i++) {
            int value = (i * 23) & 255;
            sourcePixels[i] = 0xff000000 | (value << 16) | (value << 8) | value;
        }

        Class<?> pixelSourceType = Class.forName("org.darkroom.Pipeline$PixelSource");
        Object source = Proxy.newProxyInstance(pixelSourceType.getClassLoader(),
            new Class<?>[] { pixelSourceType }, new InvocationHandler() {
                public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("width".equals(method.getName())) return sourceWidth;
                    if ("height".equals(method.getName())) return sourceHeight;
                    if ("readRows".equals(method.getName())) {
                        int top = (Integer) args[0], rows = (Integer) args[1];
                        System.arraycopy(sourcePixels, top * sourceWidth, (int[]) args[2],
                            0, rows * sourceWidth);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
            });
        Class<?> scaledType = Class.forName("org.darkroom.Pipeline$ResampledPixelSource");
        Constructor<?> constructor = scaledType.getDeclaredConstructor(pixelSourceType,
            int.class, int.class);
        constructor.setAccessible(true);
        Object scaled = constructor.newInstance(source, outputWidth, outputHeight);
        Method widthMethod = scaledType.getDeclaredMethod("width");
        Method heightMethod = scaledType.getDeclaredMethod("height");
        Method readRows = scaledType.getDeclaredMethod("readRows", int.class, int.class, int[].class);
        widthMethod.setAccessible(true); heightMethod.setAccessible(true); readRows.setAccessible(true);
        assertEquals(Integer.valueOf(outputWidth), widthMethod.invoke(scaled));
        assertEquals(Integer.valueOf(outputHeight), heightMethod.invoke(scaled));

        int[] expected = new int[outputWidth * outputHeight];
        PixelResampler.resampleRows(sourcePixels, sourceWidth, sourceHeight, 0, sourceHeight,
            expected, outputWidth, 0, outputHeight, outputHeight);
        int[] actual = new int[expected.length];
        for (int top = 0; top < outputHeight; top++) {
            int[] row = new int[outputWidth];
            readRows.invoke(scaled, top, 1, row);
            System.arraycopy(row, 0, actual, top * outputWidth, outputWidth);
        }
        assertArrayEquals(expected, actual);
    }

    @Test public void precomputedPlanIsBitExactWithOriginalAreaWeightCalculation() {
        Random random = new Random(0x51a7);
        for (int trial = 0; trial < 400; trial++) {
            int sourceWidth = 1 + random.nextInt(19);
            int sourceHeight = 1 + random.nextInt(17);
            int outputWidth = 1 + random.nextInt(sourceWidth + 3);
            int outputHeight = 1 + random.nextInt(sourceHeight + 3);
            int[] source = new int[sourceWidth * sourceHeight];
            for (int i = 0; i < source.length; i++) source[i] = random.nextInt() | 0xff000000;

            int[] expected = legacyAreaResample(source, sourceWidth, sourceHeight,
                outputWidth, outputHeight);
            int[] actual = new int[expected.length];
            PixelResampler.Plan plan = new PixelResampler.Plan(
                sourceWidth, sourceHeight, outputWidth, outputHeight);
            // Deliberately reuse one plan over irregular row strips.
            for (int top = 0; top < outputHeight;) {
                int rows = Math.min(outputHeight - top, 1 + random.nextInt(3));
                int sourceTop = (int) Math.floor(top * (sourceHeight / (double) outputHeight));
                int sourceBottom = Math.min(sourceHeight,
                    (int) Math.ceil((top + rows) * (sourceHeight / (double) outputHeight)));
                int[] strip = new int[sourceWidth * (sourceBottom - sourceTop)];
                System.arraycopy(source, sourceTop * sourceWidth, strip, 0, strip.length);
                int[] outputStrip = new int[outputWidth * rows];
                PixelResampler.resampleRows(strip, sourceWidth, sourceHeight, sourceTop,
                    sourceBottom - sourceTop, outputStrip, outputWidth, top, rows, outputHeight, plan);
                System.arraycopy(outputStrip, 0, actual, top * outputWidth, outputStrip.length);
                top += rows;
            }
            assertArrayEquals("trial " + trial + " dimensions " + sourceWidth + "x" + sourceHeight
                + " -> " + outputWidth + "x" + outputHeight, expected, actual);
        }
    }

    /** Reference implementation retained in the test to detect even one-code rounding changes. */
    private static int[] legacyAreaResample(int[] source, int sourceWidth, int sourceHeight,
            int outputWidth, int outputHeight) {
        double xScale = sourceWidth / (double) outputWidth;
        double yScale = sourceHeight / (double) outputHeight;
        int[] output = new int[outputWidth * outputHeight];
        for (int oy = 0; oy < outputHeight; oy++) {
            double y0 = oy * yScale;
            double y1 = (oy + 1) * yScale;
            int sy0 = (int) Math.floor(y0);
            int sy1 = Math.min(sourceHeight, (int) Math.ceil(y1));
            int outRow = oy * outputWidth;
            for (int ox = 0; ox < outputWidth; ox++) {
                double x0 = ox * xScale;
                double x1 = (ox + 1) * xScale;
                int sx0 = (int) Math.floor(x0);
                int sx1 = Math.min(sourceWidth, (int) Math.ceil(x1));
                double red = 0.0, green = 0.0, blue = 0.0, total = 0.0;
                for (int sy = sy0; sy < sy1; sy++) {
                    double wy = Math.min(y1, sy + 1.0) - Math.max(y0, sy);
                    int sourceRow = sy * sourceWidth;
                    for (int sx = sx0; sx < sx1; sx++) {
                        double wx = Math.min(x1, sx + 1.0) - Math.max(x0, sx);
                        double weight = wx * wy;
                        int pixel = source[sourceRow + sx];
                        red += ((pixel >>> 16) & 255) * weight;
                        green += ((pixel >>> 8) & 255) * weight;
                        blue += (pixel & 255) * weight;
                        total += weight;
                    }
                }
                int r = Math.max(0, Math.min(255, (int) Math.round(red / total)));
                int g = Math.max(0, Math.min(255, (int) Math.round(green / total)));
                int b = Math.max(0, Math.min(255, (int) Math.round(blue / total)));
                output[outRow + ox] = 0xff000000 | (r << 16) | (g << 8) | b;
            }
        }
        return output;
    }

    @Test public void separableAreaPassesMatchDirectAreaWithinOneCodeValue() {
        Random random = new Random(0x2d19a6b3);
        for (int trial = 0; trial < 400; trial++) {
            int sourceWidth = 1 + random.nextInt(35);
            int sourceHeight = 1 + random.nextInt(29);
            int outputWidth = PixelResampler.halfDimension(sourceWidth);
            int outputHeight = PixelResampler.halfDimension(sourceHeight);
            int[] source = new int[sourceWidth * sourceHeight];
            for (int i = 0; i < source.length; i++) {
                source[i] = random.nextInt() | 0xff000000;
            }

            PixelResampler.Plan plan = new PixelResampler.Plan(
                sourceWidth, sourceHeight, outputWidth, outputHeight);
            int[] direct = new int[outputWidth * outputHeight];
            PixelResampler.resampleRows(source, sourceWidth, sourceHeight, 0, sourceHeight,
                direct, outputWidth, 0, outputHeight, outputHeight, plan);
            int[] separable = separableAreaReference(source, sourceWidth, sourceHeight,
                outputWidth, outputHeight, plan);

            for (int i = 0; i < direct.length; i++) {
                int a = direct[i], b = separable[i];
                assertTrue("red differs by more than one code at trial " + trial,
                    Math.abs(((a >>> 16) & 255) - ((b >>> 16) & 255)) <= 1);
                assertTrue("green differs by more than one code at trial " + trial,
                    Math.abs(((a >>> 8) & 255) - ((b >>> 8) & 255)) <= 1);
                assertTrue("blue differs by more than one code at trial " + trial,
                    Math.abs((a & 255) - (b & 255)) <= 1);
            }
        }
    }

    /** Test-only separable reference; retains double intermediates rather than quantising. */
    private static int[] separableAreaReference(int[] source, int sourceWidth, int sourceHeight,
            int outputWidth, int outputHeight, PixelResampler.Plan plan) {
        int intermediateCount = sourceHeight * outputWidth * 3;
        double[] horizontal = new double[intermediateCount];
        PixelResampler.AxisMap x = plan.horizontal;
        PixelResampler.AxisMap y = plan.vertical;

        for (int sy = 0; sy < sourceHeight; sy++) {
            int sourceRow = sy * sourceWidth;
            int horizontalRow = sy * outputWidth * 3;
            for (int ox = 0; ox < outputWidth; ox++) {
                double red = 0.0, green = 0.0, blue = 0.0;
                int base = ox * x.stride;
                for (int sx = x.first[ox]; sx < x.limit[ox]; sx++) {
                    double weight = x.weights[base + sx - x.first[ox]];
                    int pixel = source[sourceRow + sx];
                    red += ((pixel >>> 16) & 255) * weight;
                    green += ((pixel >>> 8) & 255) * weight;
                    blue += (pixel & 255) * weight;
                }
                int index = horizontalRow + ox * 3;
                horizontal[index] = red;
                horizontal[index + 1] = green;
                horizontal[index + 2] = blue;
            }
        }

        int[] output = new int[outputWidth * outputHeight];
        for (int oy = 0; oy < outputHeight; oy++) {
            int weightBase = oy * y.stride;
            int outputRow = oy * outputWidth;
            for (int ox = 0; ox < outputWidth; ox++) {
                double red = 0.0, green = 0.0, blue = 0.0;
                for (int sy = y.first[oy]; sy < y.limit[oy]; sy++) {
                    double weight = y.weights[weightBase + sy - y.first[oy]];
                    int index = (sy * outputWidth + ox) * 3;
                    red += horizontal[index] * weight;
                    green += horizontal[index + 1] * weight;
                    blue += horizontal[index + 2] * weight;
                }
                double total = x.weightSums[ox] * y.weightSums[oy];
                int r = Math.max(0, Math.min(255, (int) Math.round(red / total)));
                int g = Math.max(0, Math.min(255, (int) Math.round(green / total)));
                int b = Math.max(0, Math.min(255, (int) Math.round(blue / total)));
                output[outputRow + ox] = 0xff000000 | (r << 16) | (g << 8) | b;
            }
        }
        return output;
    }

    @Test public void onePixelDimensionsNeverCollapseToZero() {
        assertEquals(1, PixelResampler.halfDimension(1));
        assertEquals(1, PixelResampler.halfDimension(2));
    }
}
