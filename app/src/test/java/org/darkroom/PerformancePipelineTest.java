/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PerformancePipelineTest {
    @Rule public TemporaryFolder dir = new TemporaryFolder();

    @Test public void overlappingWindowsResetAfterFailureOrBufferChange() {
        RowWindow window = new RowWindow();
        int[] pixels = {1,2,3,4,5,6,7,8};
        window.remember(pixels, 10, 4);
        assertEquals(2, window.take(pixels, 2, 12, 4));
        assertArrayEquals(new int[]{5,6,7,8,5,6,7,8}, pixels);
        assertEquals(0, window.take(pixels, 2, 12, 2));
        window.remember(pixels, 12, 4);
        assertEquals(0, window.take(new int[8], 2, 14, 4));
        window.remember(pixels, 12, 4);
        assertEquals(0, window.take(pixels, 2, 16, 4));
    }

    @Test public void renamePreservesEveryByteForNewAndReservedFiles() throws Exception {
        for (boolean reserved : new boolean[]{true,false}) {
            File staged = dir.newFile();
            byte[] data = {1,2,3,4};
            Files.write(staged.toPath(), data);
            File out = reserved ? dir.newFile() : new File(dir.getRoot(), "DRK00001.JPG");
            assertTrue(OutputPublisher.tryMove(staged, out, reserved));
            assertFalse(staged.exists());
            assertArrayEquals(data, Files.readAllBytes(out.toPath()));
        }
    }

    @Test public void collisionsNeverReplaceAnExistingPhoto() throws Exception {
        File staged = dir.newFile(), out = dir.newFile();
        Files.write(out.toPath(), new byte[]{42});
        for (boolean reserved : new boolean[]{true,false}) {
            try {
                OutputPublisher.tryMove(staged, out, reserved);
                fail("Should refuse collision");
            } catch (IOException expected) {
                assertTrue(staged.exists());
                assertArrayEquals(new byte[]{42}, Files.readAllBytes(out.toPath()));
            }
        }
    }

    @Test public void shorterDelayIsOptIn() {
        assertEquals(15000, Prefs.batchDelayMs());
        try {
            Prefs.shortPauses = true;
            assertEquals(5000, Prefs.batchDelayMs());
        } finally {
            Prefs.shortPauses = false;
        }
    }
}
