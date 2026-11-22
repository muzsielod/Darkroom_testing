package org.darkroom;

import java.io.IOException;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DateImprintTest {
    @Test public void captureDateIsPreferredAndFormattedWithoutChangingTimeZone() throws Exception {
        assertEquals("24-05-06 13:47", DateImprint.format("2024:05:06 13:47:29", "2020:01:01 00:00:00"));
        assertEquals("20-01-01 00:00", DateImprint.format(null, "2020:01:01 00:00:00"));
        assertEquals("20-01-01 00:00", DateImprint.format("2024:02:30 13:47:29", "2020:01:01 00:00:00"));
    }

    @Test public void missingDateFailsRatherThanInventingACaptureTime() throws Exception {
        try { DateImprint.format(null, "2024:02:30 00:00:00"); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("EXIF")); }
    }

    @Test public void rejectsNoncanonicalDatesAndKeepsLocalWallTime() throws Exception {
        assertEquals("20-01-01 00:00", DateImprint.format("2024:1:006 13:47:29", "2020:01:01 00:00:00"));
        java.util.TimeZone previous = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"));
            assertEquals("24-03-10 02:30", DateImprint.format("2024:03:10 02:30:00", null));
        } finally {
            java.util.TimeZone.setDefault(previous);
        }
    }

    @Test public void drawingInStripsMatchesDrawingTheWholeImage() throws Exception {
        int width = 1000, height = 600;
        DateImprint imprint = new DateImprint("24-05-06 13:47", width, height);
        int[] whole = new int[width * height], strips = new int[whole.length];
        Arrays.fill(whole, 0xff123456);
        Arrays.fill(strips, 0xff123456);
        imprint.draw(whole, width, 0, height);
        for (int y = 0; y < height; y += 7) {
            int rows = Math.min(7, height - y);
            int[] slice = new int[width * rows];
            Arrays.fill(slice, 0xff123456);
            imprint.draw(slice, width, y, rows);
            System.arraycopy(slice, 0, strips, y * width, slice.length);
        }
        assertArrayEquals(whole, strips);
        int colored = 0;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            if (whole[y * width + x] == 0xffffa032) {
                colored++;
                assertTrue(x > width / 2);
                assertTrue(y > height / 2);
            }
        }
        assertTrue(colored > 0);
    }

    @Test public void tooSmallImagesFailExplicitly() throws Exception {
        try { new DateImprint("24-05-06 13:47", 20, 20); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("too small")); }
    }
}
