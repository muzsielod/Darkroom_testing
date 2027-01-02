package org.darkroom;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class PickerBatchTest {
    @Test public void shortcutGroupsKeepOriginalIndices() {
        FilmGrid grid=new FilmGrid(Arrays.asList(new FilmStock("one","Kodak One",""),
            new FilmStock("two","Kodak Two","")),0);
        grid.shortcuts(Arrays.asList(0,1),Arrays.asList(1,0));
        grid.move(1,0);
        assertEquals("Favourites",grid.brand(0));
        grid.move(0,1);
        assertEquals(1,grid.at(0,0));
        grid.shortcuts(Arrays.asList(0),Arrays.asList(1,0));
        assertEquals("Kodak",grid.brand(0));
        assertEquals(1,grid.at(0,0));
        grid.move(-1,0);
        assertEquals("Recent",grid.brand(0));
        grid.move(0,1);
        grid.shortcuts(Collections.<Integer>emptyList(),Arrays.asList(0,1));
        assertEquals(0,grid.at(0,0));
        assertEquals("Kodak",grid.brand(-1));
    }

    @Test public void estimateCountsSuccessesGapsAndResets() {
        BatchEstimate e=new BatchEstimate();
        assertEquals("",e.remaining(0,1,3,10,15000));
        e.started();
        e.completed(60000);
        e.delayUntil(15000);
        assertTrue(e.remaining(5000,2,3,0,15000).contains("2m 25s"));
        e.started();
        assertTrue(e.remaining(15000,3,3,50,15000).contains("30s"));
        e.waitingForCamera();
        assertEquals("",e.remaining(15000,3,3,0,15000));
        e.reset();
        e.started();
        assertEquals("",e.remaining(15000,1,2,10,15000));
    }
}
