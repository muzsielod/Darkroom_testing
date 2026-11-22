package org.darkroom;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public class JpegMetadataTest {
    @Test public void writesJpegWithFilmComment() throws Exception {
        FilmStock stock = new FilmStock("gold200", "Gold", "");
        stock.profileRevision = 2;
        DevelopSettings settings = DevelopSettings.forStock(stock);
        settings.halation = 0;
        String comment = Pipeline.filmComment(stock, settings, 16, 16);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        JpegWriter writer = new JpegWriter(output, 16, 16, 92, comment);
        int[] pixels = new int[256];
        java.util.Arrays.fill(pixels, 0xffc08040);
        writer.writeRows(pixels, 0, 16, 16);
        writer.finish();
        byte[] jpeg = output.toByteArray();
        String bytes = new String(jpeg, "ISO-8859-1");
        assertTrue(bytes.contains("Darkroom film=gold200; name=Gold; revision=2;"));
        assertTrue(bytes.contains("halation=0;"));
        assertTrue(bytes.contains("size=16x16"));
        assertEquals(0xff, jpeg[0] & 255);
        assertEquals(0xd8, jpeg[1] & 255);
        assertEquals(0xff, jpeg[jpeg.length - 2] & 255);
        assertEquals(0xd9, jpeg[jpeg.length - 1] & 255);
    }

    @Test public void encodesOddDimensionsAcrossMultipleRowWrites() throws Exception {
        int width = 19, height = 21;
        int[] pixels = new int[width * height];
        java.util.Arrays.fill(pixels, 0xffc08040);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        JpegWriter writer = new JpegWriter(output, width, height, 92);
        writer.writeRows(pixels, 0, width, 7);
        writer.writeRows(pixels, 7 * width, width, height - 7);
        writer.finish();
        // Android's test compile classpath omits desktop ImageIO, which is available on the test JVM.
        Class<?> imageIo = Class.forName("javax.imageio.ImageIO");
        Class<?> imageType = Class.forName("java.awt.image.BufferedImage");
        Object image = imageIo.getMethod("read", InputStream.class)
            .invoke(null, new ByteArrayInputStream(output.toByteArray()));
        assertNotNull(image);
        assertEquals(width, ((Integer) imageType.getMethod("getWidth").invoke(image)).intValue());
        assertEquals(height, ((Integer) imageType.getMethod("getHeight").invoke(image)).intValue());
        int color = ((Integer) imageType.getMethod("getRGB", int.class, int.class)
            .invoke(image, width - 1, height - 1)).intValue();
        assertTrue(Math.abs(((color >> 16) & 255) - 0xc0) < 8);
        assertTrue(Math.abs(((color >> 8) & 255) - 0x80) < 8);
        assertTrue(Math.abs((color & 255) - 0x40) < 8);
    }

    @Test public void preservesMetadataAndHeaderOrderAcrossRowChunks() throws Exception {
        int width = 19, height = 21;
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = 0xff000000 | ((i * 13 & 255) << 16)
                | ((i * 7 & 255) << 8) | (i * 3 & 255);
        }
        byte[] exif = { 'E', 'x', 'i', 'f', 0, 0, 1, 2, 3 };
        ByteArrayOutputStream whole = new ByteArrayOutputStream();
        JpegWriter first = new JpegWriter(whole, width, height, 92, "film=Test", exif);
        first.writeRows(pixels, 0, width, height);
        first.finish();
        ByteArrayOutputStream chunked = new ByteArrayOutputStream();
        JpegWriter second = new JpegWriter(chunked, width, height, 92, "film=Test", exif);
        second.writeRows(pixels, 0, width, 7);
        second.writeRows(pixels, 7 * width, width, height - 7);
        second.finish();
        byte[] jpeg = whole.toByteArray();
        assertArrayEquals(jpeg, chunked.toByteArray());
        int[] markers = { 0xe0, 0xe1, 0xfe, 0xdb, 0xdb, 0xc0, 0xc4, 0xc4, 0xc4, 0xc4, 0xda };
        int offset = 2;
        for (int marker : markers) {
            assertEquals(0xff, jpeg[offset] & 255);
            assertEquals(marker, jpeg[offset + 1] & 255);
            int length = ((jpeg[offset + 2] & 255) << 8) | (jpeg[offset + 3] & 255);
            if (marker == 0xe1) {
                assertEquals(exif.length + 2, length);
                for (int i = 0; i < exif.length; i++) assertEquals(exif[i], jpeg[offset + 4 + i]);
            }
            if (marker == 0xfe) {
                assertEquals("film=Test", new String(jpeg, offset + 4, length - 2, "UTF-8"));
            }
            offset += 2 + length;
        }
    }
}
