package org.darkroom;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

public class DiagnosticLogTest {
    @Test public void reportsFailureWhenLogCannotBeCreated() throws Exception {
        File parent = Files.createTempFile("darkroom-log-parent", ".tmp").toFile();
        try {
            try {
                new DiagnosticLog(new File(parent, "LOGS"));
                fail("Expected log creation to fail");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("Cannot create diagnostic folder"));
            }
        } finally {
            assertTrue(parent.delete());
        }
    }

    @Test public void reportsFailureWhenLogCannotBeWritten() throws Exception {
        File directory = Files.createTempDirectory("darkroom-log-failure").toFile();
        try {
            DiagnosticLog log = new DiagnosticLog(directory);
            assertTrue(log.file().delete());
            assertTrue(log.file().mkdir());
            try {
                log.write("FAIL worker exited");
                fail("Expected log write to fail");
            } catch (IOException expected) {
                // A failed sync/write must not be reported as a successful diagnostic.
            }
            assertTrue(log.file().delete());
        } finally {
            assertTrue(directory.delete());
        }
    }

    @Test public void createsDistinctShortNamesAndPersistsMilestones() throws Exception {
        File directory = Files.createTempDirectory("darkroom-log").toFile();
        try {
            DiagnosticLog first = new DiagnosticLog(directory);
            first.write("BEGIN photo");
            first.write("STAGE 50%\ncontinued");
            DiagnosticLog second = new DiagnosticLog(directory);
            assertEquals("L0000001.TXT", first.file().getName());
            assertEquals("L0000002.TXT", second.file().getName());
            String text = new String(Files.readAllBytes(first.file().toPath()), StandardCharsets.UTF_8);
            assertTrue(text.contains("BEGIN photo\n"));
            assertTrue(text.contains("STAGE 50% continued\n"));
        } finally {
            File[] files = directory.listFiles();
            if (files != null) for (File file : files) assertTrue(file.delete());
            assertTrue(directory.delete());
        }
    }

    @Test public void testOutputsDoNotOverwriteAndRequireEndMarker() throws Exception {
        File directory = Files.createTempDirectory("darkroom-output").toFile();
        try {
            File first = DiagnosticQueue.unusedOutput(directory);
            File second = DiagnosticQueue.unusedOutput(directory);
            assertEquals("DRK00001.JPG", first.getName());
            assertEquals("DRK00002.JPG", second.getName());
            assertFalse(DiagnosticQueue.completeJpeg(first));
            FileOutputStream out = new FileOutputStream(first);
            try { out.write(new byte[] { (byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xd9 }); }
            finally { out.close(); }
            assertTrue(DiagnosticQueue.completeJpeg(first));
        } finally {
            File[] files = directory.listFiles();
            if (files != null) for (File file : files) assertTrue(file.delete());
            assertTrue(directory.delete());
        }
    }
}
