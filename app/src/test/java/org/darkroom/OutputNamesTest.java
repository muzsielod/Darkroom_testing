package org.darkroom;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OutputNamesTest {
    @Test public void recognizesLowercaseJpegExtensionsOnly() {
        assertTrue(Pipeline.hasJpegExtension("photo.jpg"));
        assertTrue(Pipeline.hasJpegExtension("photo.jpeg"));
        assertFalse(Pipeline.hasJpegExtension("photo.jpg.tmp"));
        assertFalse(Pipeline.hasJpegExtension("photo.arw"));
    }

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void choosesPreferredNameWhenFree() throws IOException {
        File input = new File(folder.getRoot(), "_DSC8642.JPG");
        assertEquals("DRKC8642.JPG", Pipeline.unusedOutputFor(input).getName());
    }

    @Test public void preservesExistingNamesIgnoringCase() throws IOException {
        File input = new File(folder.getRoot(), "_DSC8642.JPG");
        File previous = new File(folder.getRoot(), "drkc8642.jpg");
        byte[] content = "existing result".getBytes(StandardCharsets.UTF_8);
        Files.write(previous.toPath(), content);
        Files.write(new File(folder.getRoot(), "drk00001.jpg").toPath(), content);
        assertEquals("DRK00002.JPG", Pipeline.unusedOutputFor(input).getName());
        assertArrayEquals(content, Files.readAllBytes(previous.toPath()));
    }

    @Test(expected = IOException.class)
    public void refusesUnavailableFolder() throws IOException {
        Pipeline.unusedOutputFor(new File(new File(folder.getRoot(), "missing"), "source.jpg"));
    }
}
