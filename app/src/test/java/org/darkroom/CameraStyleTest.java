package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraStyleTest {
    private static final class Fake implements CameraStyle.Reader {
        int size = 1, value = 1, reads;
        public int size(int id) { assertEquals(CameraStyle.STYLE_ID, id); return size; }
        public int read(int id) { assertEquals(CameraStyle.STYLE_ID, id); reads++; return value; }
    }

    @Test public void reportsMonoOnlyForColourFilm() throws Exception {
        Fake f = new Fake();
        f.value = 6;
        assertTrue(CameraStyle.warning(false, CameraStyle.read(f)).contains("B&W"));
        assertEquals("", CameraStyle.warning(true, CameraStyle.read(f)));
        f.value = 1;
        assertEquals("", CameraStyle.warning(false, CameraStyle.read(f)));
    }

    @Test public void unknownAndFailedReadsAreNotReportedAsSafe() throws Exception {
        assertFalse(CameraStyle.warning(false, CameraStyle.UNKNOWN).isEmpty());
        assertFalse(CameraStyle.warning(false, 99).isEmpty());
        Fake f = new Fake();
        f.size = -1000;
        try { CameraStyle.read(f); fail(); }
        catch (CameraStore.Failure expected) { assertEquals(0, f.reads); }
        f.size = 1;
        f.value = -1001;
        try { CameraStyle.read(f); fail(); }
        catch (CameraStore.Failure expected) { assertEquals(1, f.reads); }
    }
}
