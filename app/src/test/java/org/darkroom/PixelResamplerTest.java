package org.darkroom;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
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


    @Test public void cachedHorizontalMapProducesIdenticalAreaSamples() {
        int sourceWidth = 13, sourceHeight = 9, outputWidth = 9, outputHeight = 6;
        int[] source = new int[sourceWidth * sourceHeight];
        for (int i = 0; i < source.length; i++) {
            source[i] = 0xff000000 | (((i * 17) & 255) << 16)
                | (((i * 31) & 255) << 8) | ((i * 47) & 255);
        }
        int[] uncached = new int[outputWidth * outputHeight];
        int[] cached = new int[outputWidth * outputHeight];
        PixelResampler.resampleRows(source, sourceWidth, sourceHeight, 0, sourceHeight,
            uncached, outputWidth, 0, outputHeight, outputHeight);
        PixelResampler.resampleRows(source, sourceWidth, sourceHeight, 0, sourceHeight,
            cached, outputWidth, 0, outputHeight, outputHeight,
            new PixelResampler.XMap(sourceWidth, outputWidth));
        assertArrayEquals(uncached, cached);
    }

    @Test public void onePixelDimensionsNeverCollapseToZero() {
        assertEquals(1, PixelResampler.halfDimension(1));
        assertEquals(1, PixelResampler.halfDimension(2));
    }
}
