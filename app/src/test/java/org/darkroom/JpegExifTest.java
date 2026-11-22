package org.darkroom;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import org.junit.Test;
import static org.junit.Assert.*;

public class JpegExifTest {
    @Test public void metadataMatchesOriginalEncoding() throws Exception {
        String[] expected = {
            "e2a61f613b62f9ddaa587987fb0d747c3640f201dedc297238c6732c9c4c8ee7",
            "230811f82fa4b6d2543df68992ca0d5cca49b52f530f6f636c6865458cd607b8",
            "0a62433638f6633f163268ab66d3f5586e6244e31d09875932c9fffd15db5787"
        };
        for (int i = 0; i < expected.length; i++) {
            byte[] sourceExif = i == 0 ? null
                : sourceExif(i == 1 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
            File source = jpeg(sourceExif);
            try {
                byte[] result = JpegExif.create(source,
                    "Darkroom film=gold200; name=Cin\u00e9; grain=42", 2000, 1333);
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(result);
                StringBuilder hash = new StringBuilder();
                for (byte value : digest) {
                    int unsigned = value & 255;
                    if (unsigned < 16) hash.append('0');
                    hash.append(Integer.toHexString(unsigned));
                }
                assertEquals("metadata fixture " + i, expected[i], hash.toString());
            } finally { source.delete(); }
        }
    }

    @Test public void createsVisibleCommentsWithoutSourceExif() throws Exception {
        File source = jpeg(null);
        try {
            String comment = "Darkroom film=gold200; name=Kodak Gold 200; grain=42";
            byte[] exif = JpegExif.create(source, comment, 2000, 1333);
            ByteBuffer tiff = tiff(exif);
            int root = tiff.getInt(4);
            assertEquals(comment, asciiValue(tiff, root, 0x010e));
            assertEquals(comment, utf16Value(tiff, root, 0x9c9c));
            assertEquals("Darkroom", asciiValue(tiff, root, 0x0131));
            int photo = intValue(tiff, root, 0x8769);
            byte[] userComment = value(tiff, photo, 0x9286);
            assertEquals("ASCII", new String(userComment, 0, 5, "US-ASCII"));
            assertEquals(comment, new String(userComment, 8, userComment.length - 8, "US-ASCII"));
            assertEquals(2000, intValue(tiff, photo, 0xa002));
            assertEquals(1333, intValue(tiff, photo, 0xa003));
            assertEquals(-1, find(tiff, root, 0x8825));

            ByteArrayOutputStream result = new ByteArrayOutputStream();
            JpegWriter writer = new JpegWriter(result, 2, 2, 92, comment, exif);
            writer.writeRows(new int[4], 0, 2, 2);
            writer.finish();
            byte[] output = result.toByteArray();
            assertTrue(new String(output, "ISO-8859-1").contains("Exif\0\0"));
            assertTrue(new String(output, "ISO-8859-1").contains(comment));
            Class<?> imageIo = Class.forName("javax.imageio.ImageIO");
            assertNotNull(imageIo.getMethod("read", java.io.InputStream.class)
                .invoke(null, new ByteArrayInputStream(output)));
        } finally { source.delete(); }
    }

    @Test public void windowsCommentPreservesUnicodeNames() throws Exception {
        File source = jpeg(null);
        try {
            String comment = "Darkroom film=test; name=Cin\u00e9";
            ByteBuffer tiff = tiff(JpegExif.create(source, comment, 2, 2));
            int root = tiff.getInt(4);
            assertEquals(comment, utf16Value(tiff, root, 0x9c9c));
            assertEquals("Darkroom film=test; name=Cin?", asciiValue(tiff, root, 0x010e));
        } finally { source.delete(); }
    }

    @Test public void preservesSelectedCaptureAndGpsFieldsInBothByteOrders() throws Exception {
        for (ByteOrder order : new ByteOrder[] { ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN }) {
            File source = jpeg(sourceExif(order));
            try {
                ByteBuffer tiff = tiff(JpegExif.create(source, "Darkroom film=test", 800, 600));
                assertEquals(order, tiff.order());
                int root = tiff.getInt(4);
                assertEquals("SONY", asciiValue(tiff, root, 0x0110));
                assertEquals(6, tiff.getShort(find(tiff, root, 0x0112) + 8) & 0xffff);
                int photo = intValue(tiff, root, 0x8769);
                assertEquals("2026:11:10 12:34:56", asciiValue(tiff, photo, 0x9003));
                ByteBuffer exposure = ByteBuffer.wrap(value(tiff, photo, 0x829a)).order(order);
                assertEquals(1, exposure.getInt()); assertEquals(125, exposure.getInt());
                assertEquals(-1, find(tiff, photo, 0x927c));
                assertEquals(800, intValue(tiff, root, 0x0100));
                assertEquals(600, intValue(tiff, photo, 0xa003));
                int gps = intValue(tiff, root, 0x8825);
                assertEquals("N", asciiValue(tiff, gps, 1));
                ByteBuffer latitude = ByteBuffer.wrap(value(tiff, gps, 2)).order(order);
                assertEquals(46, latitude.getInt()); assertEquals(1, latitude.getInt());
                assertEquals(0, tiff.getInt(root + 2 + 12 * (tiff.getShort(root) & 0xffff)));
            } finally { source.delete(); }
        }
    }

    @Test public void refusesInvalidExifOffsets() throws Exception {
        byte[] bad = sourceExif(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer.wrap(bad).order(ByteOrder.LITTLE_ENDIAN).putInt(6 + 4, 99999);
        File source = jpeg(bad);
        try {
            try {
                JpegExif.create(source, "test", 2, 2);
                fail("Invalid EXIF should not be silently discarded");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("EXIF"));
            }
        } finally { source.delete(); }
    }

    private static File jpeg(byte[] exif) throws Exception {
        File file = File.createTempFile("darkroom-exif-test", ".jpg");
        FileOutputStream out = new FileOutputStream(file);
        try {
            JpegWriter writer = new JpegWriter(out, 2, 2, 92, null, exif);
            writer.writeRows(new int[4], 0, 2, 2);
            writer.finish();
        } finally { out.close(); }
        return file;
    }

    private static byte[] sourceExif(ByteOrder order) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(200).order(order);
        b.put((byte) (order == ByteOrder.LITTLE_ENDIAN ? 'I' : 'M'));
        b.put((byte) (order == ByteOrder.LITTLE_ENDIAN ? 'I' : 'M'));
        b.putShort((short) 42).putInt(8);
        b.position(8); b.putShort((short) 4);
        entry(b, 0x0110, 2, 5, 134);
        b.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) 6).putShort((short) 0);
        entry(b, 0x8769, 4, 1, 62); entry(b, 0x8825, 4, 1, 104); b.putInt(0);
        b.position(62); b.putShort((short) 3);
        entry(b, 0x829a, 5, 1, 160); entry(b, 0x9003, 2, 20, 140);
        entry(b, 0x927c, 7, 8, 192); b.putInt(0);
        b.position(104); b.putShort((short) 2);
        b.putShort((short) 1).putShort((short) 2).putInt(2).put((byte) 'N').put((byte) 0).putShort((short) 0);
        entry(b, 2, 5, 3, 168); b.putInt(0);
        b.position(134); b.put("SONY\0".getBytes("US-ASCII"));
        b.position(140); b.put("2026:11:10 12:34:56\0".getBytes("US-ASCII"));
        b.position(160); b.putInt(1).putInt(125);
        b.position(168); b.putInt(46).putInt(1).putInt(30).putInt(1).putInt(0).putInt(1);
        b.position(192); b.putLong(1234);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] { 'E', 'x', 'i', 'f', 0, 0 }); out.write(b.array());
        return out.toByteArray();
    }
    private static void entry(ByteBuffer b, int tag, int type, int count, int value) {
        b.putShort((short) tag).putShort((short) type).putInt(count).putInt(value);
    }
    private static ByteBuffer tiff(byte[] exif) {
        ByteBuffer b = ByteBuffer.wrap(exif, 6, exif.length - 6).slice();
        return b.order(b.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
    }
    private static int find(ByteBuffer b, int ifd, int tag) {
        int count = b.getShort(ifd) & 0xffff;
        for (int i = 0; i < count; i++) {
            int entry = ifd + 2 + 12 * i;
            if ((b.getShort(entry) & 0xffff) == tag) return entry;
        }
        return -1;
    }
    private static int intValue(ByteBuffer b, int ifd, int tag) {
        int entry = find(b, ifd, tag); assertTrue(entry >= 0);
        return b.getInt(entry + 8);
    }
    private static byte[] value(ByteBuffer b, int ifd, int tag) {
        int entry = find(b, ifd, tag); assertTrue(entry >= 0);
        int type = b.getShort(entry + 2) & 0xffff;
        int[] sizes = { 0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8 };
        int size = b.getInt(entry + 4) * sizes[type];
        int offset = size <= 4 ? entry + 8 : b.getInt(entry + 8);
        byte[] result = new byte[size];
        for (int i = 0; i < size; i++) result[i] = b.get(offset + i);
        return result;
    }
    private static String asciiValue(ByteBuffer b, int ifd, int tag) throws Exception {
        byte[] bytes = value(b, ifd, tag);
        return new String(bytes, 0, bytes.length - 1, "US-ASCII");
    }
    private static String utf16Value(ByteBuffer b, int ifd, int tag) throws Exception {
        byte[] bytes = value(b, ifd, tag);
        return new String(bytes, 0, bytes.length - 2, "UTF-16LE");
    }
}
