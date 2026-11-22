package org.darkroom;

import java.io.File;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PhotoFoldersTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void includesRootAndImmediateFoldersOnly() throws Exception {
        File root = folder.getRoot();
        File camera = folder.newFolder("100MSDCF");
        File nested = new File(camera, "nested");
        assertTrue(nested.mkdir());
        File file = folder.newFile("file.jpg");
        List<File> result = PhotoFolders.immediate(root);
        assertEquals(root, result.get(0));
        assertEquals(2, result.size());
        assertTrue(result.contains(camera));
        assertFalse(result.contains(nested));
        assertFalse(result.contains(file));
    }

    @Test public void keepsMissingRootForCallerToReport() {
        File missing = new File(folder.getRoot(), "missing");
        assertEquals(java.util.Collections.singletonList(missing), PhotoFolders.immediate(missing));
    }
}
