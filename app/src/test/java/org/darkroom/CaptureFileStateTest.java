package org.darkroom;

import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public class CaptureFileStateTest {
    @Test public void stableIncompleteDefersWithoutDroppingLaterWrites() {
        CaptureFileState bad=new CaptureFileState(), good=new CaptureFileState();
        assertTrue(bad.observe(0,1,0));
        bad.checked(false);
        assertTrue(bad.writing(59999));
        assertTrue(good.observe(100,2,3000));
        good.checked(true);
        assertTrue(good.ready());
        assertFalse(bad.writing(60000));
        assertTrue(bad.newlyDeferred(60000));
        assertFalse(bad.newlyDeferred(63000));
        assertFalse(bad.ready());
        assertTrue(bad.observe(101,3,66000));
        assertTrue(bad.writing(66000));
        bad.checked(true);
        assertTrue(bad.ready());
    }

    @Test public void stillChangingNeverTimesOut() {
        CaptureFileState f=new CaptureFileState();
        for(int i=0;i<100;i++){
            f.observe(i,1,i*3000);
            f.checked(false);
            assertTrue(f.writing(i*3000));
            assertFalse(f.newlyDeferred(i*3000));
        }
    }

    @Test public void actualFileRequiresBothMarkers() throws Exception {
        File f=File.createTempFile("capture",".jpg");
        try {
            assertFalse(CaptureFileState.complete(f));
            FileOutputStream out=new FileOutputStream(f);
            out.write(new byte[]{(byte)255,(byte)216,1,2});
            out.close();
            assertFalse(CaptureFileState.complete(f));
            out=new FileOutputStream(f,true);
            out.write(new byte[]{(byte)255,(byte)217});
            out.close();
            assertTrue(CaptureFileState.complete(f));
            assertFalse(CaptureFileState.complete(new File(f.getPath()+".missing")));
        } finally { f.delete(); }
    }

    @Test public void quietPeriodRemainsAfterDeferredFile() {
        CaptureFileState f=new CaptureFileState();
        CaptureQuietPeriod quiet=new CaptureQuietPeriod(15000,0);
        f.observe(0,1,0);
        quiet.scanFinished(f.writing(59000),59000);
        assertEquals(-1,quiet.readyGeneration(59000));
        quiet.scanFinished(f.writing(60000),60000);
        assertEquals(-1,quiet.readyGeneration(74999));
        assertTrue(quiet.readyGeneration(75000)>=0);
        f.observe(100,2,76000);
        quiet.activity(76000);
        assertEquals(-1,quiet.readyGeneration(76000));
    }
}
