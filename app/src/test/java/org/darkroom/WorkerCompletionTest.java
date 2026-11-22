package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class WorkerCompletionTest {
    @Test public void resultAloneNeverMarksThePhotoComplete() {
        assertNotNull(WorkerCompletion.problem(true, false, WorkerCompletion.OK));
        assertNotNull(WorkerCompletion.problem(false, true, WorkerCompletion.OK));
        assertNull(WorkerCompletion.problem(true, true, WorkerCompletion.OK));
    }

    @Test public void rejectsUnknownStatusesAndRequiresExitForAllOutcomes() {
        for (int i = WorkerCompletion.OK; i <= WorkerCompletion.INTERNAL; i++) {
            assertNotNull(WorkerCompletion.problem(true, false, i));
            assertNull(WorkerCompletion.problem(true, true, i));
        }
        assertNotNull(WorkerCompletion.problem(true, true, -1));
        assertNotNull(WorkerCompletion.problem(true, true, 5));
    }
}
