package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class WheelTestScheduleTest {
    @Test public void fourPairsAreSpacedBeforeTheDeadline() {
        long start = 1234;
        assertEquals(start + 15000, WheelTestSchedule.due(start, 1));
        assertEquals(start + 45000, WheelTestSchedule.due(start, 2));
        assertEquals(start + 75000, WheelTestSchedule.due(start, 3));
        assertEquals(start + 105000, WheelTestSchedule.due(start, 4));
        assertTrue(WheelTestSchedule.maySend(start, start + 119999, false));
        assertFalse(WheelTestSchedule.maySend(start, start + 120000, false));
        assertFalse(WheelTestSchedule.maySend(start, start + 15000, true));
        assertFalse(WheelTestSchedule.maySend(start, start - 1, false));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsExtraPairs() {
        WheelTestSchedule.due(0, 5);
    }
}
