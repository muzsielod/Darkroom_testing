package org.darkroom;

import java.io.File;
import java.util.Arrays;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;

public class PhotoBrowserTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void showsFoldersAndOriginalJpegsInOrder() throws Exception {
        File subfolder = folder.newFolder("ZFolder");
        File first = folder.newFile("a.JPEG");
        File second = folder.newFile("b.jpg");
        folder.newFile("DRK00001.JPG");
        folder.newFile("dark_old.jpeg");
        folder.newFile("source.ARW");
        assertEquals(Arrays.asList(subfolder, first, second), PhotoBrowser.entries(folder.getRoot()));
    }

    @Test public void missingFolderHasNoEntries() {
        assertEquals(0, PhotoBrowser.entries(new File(folder.getRoot(), "missing")).size());
    }
}
