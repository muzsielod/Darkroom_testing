package org.darkroom;

import java.io.File;
import org.junit.Test;
import static org.junit.Assert.*;

public class ViewerPhotoScanTest {
    @Test public void previewSamplingKeepsBothDimensionsWithinLimit() {
        assertEquals(1, ViewerActivity.previewSampleSize(1280, 900));
        assertEquals(2, ViewerActivity.previewSampleSize(1281, 900));
        assertEquals(4, ViewerActivity.previewSampleSize(600, 4000));
        assertEquals(8, ViewerActivity.previewSampleSize(6016, 4016));
    }

    @Test public void findsDevelopedPhotosInDcimAndImmediateFoldersNewestFirst() throws Exception {
        File root = File.createTempFile("darkroom-viewer", "test");
        assertTrue(root.delete());
        assertTrue(root.mkdir());
        File folder = new File(root, "100MSDCF");
        File nested = new File(folder, "nested");
        File older = new File(root, "DRK00001.JPG");
        File newer = new File(folder, "drk00002.jpeg");
        File original = new File(folder, "DSC00003.JPG");
        File deep = new File(nested, "DRK00004.JPG");
        try {
            assertTrue(folder.mkdir());
            assertTrue(nested.mkdir());
            assertTrue(older.createNewFile());
            assertTrue(newer.createNewFile());
            assertTrue(original.createNewFile());
            assertTrue(deep.createNewFile());
            assertTrue(older.setLastModified(1000000000L));
            assertTrue(newer.setLastModified(1000010000L));

            ViewerActivity.PhotoScan scan = ViewerActivity.scanDevelopedPhotos(root);
            assertFalse(scan.failed);
            assertEquals(2, scan.photos.size());
            assertEquals(newer, scan.photos.get(0));
            assertEquals(older, scan.photos.get(1));
        } finally {
            deep.delete();
            original.delete();
            newer.delete();
            older.delete();
            nested.delete();
            folder.delete();
            root.delete();
        }
    }
}
