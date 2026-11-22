package org.darkroom;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WatchRetryPolicyTest {
    @Test public void stopsWithoutRetryForWorkerAndMemoryFailures() {
        assertEquals(WatchRetryPolicy.Decision.WORKER_FAILURE,
            WatchRetryPolicy.decide(false, new WorkerClient.WorkerFailure("worker"), 1, 3));
        assertEquals(WatchRetryPolicy.Decision.MEMORY_PREFLIGHT,
            WatchRetryPolicy.decide(false, new MemoryGuard.LimitException("memory"), 1, 3));
        assertEquals(WatchRetryPolicy.Decision.MEMORY_PROCESSING,
            WatchRetryPolicy.decide(false, new Pipeline.MemoryException(new OutOfMemoryError()), 1, 3));
    }

    @Test public void retriesOrdinaryFailuresUntilAttemptLimit() {
        IOException error = new IOException("storage");
        assertEquals(WatchRetryPolicy.Decision.RETRY, WatchRetryPolicy.decide(false, error, 1, 3));
        assertEquals(WatchRetryPolicy.Decision.RETRY, WatchRetryPolicy.decide(false, error, 2, 3));
        assertEquals(WatchRetryPolicy.Decision.EXHAUSTED, WatchRetryPolicy.decide(false, error, 3, 3));
        assertEquals(WatchRetryPolicy.Decision.STOPPED, WatchRetryPolicy.decide(true, error, 1, 3));
        assertEquals(WatchRetryPolicy.Decision.STOPPED,
            WatchRetryPolicy.decide(true, new WorkerClient.WorkerFailure("worker"), 3, 3));
    }
}
