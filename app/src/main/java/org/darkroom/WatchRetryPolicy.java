/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.IOException;

/** Classifies failures without changing pending-photo or diagnostic state. */
final class WatchRetryPolicy {
    enum Decision { STOPPED, WORKER_FAILURE, MEMORY_PREFLIGHT, MEMORY_PROCESSING, EXHAUSTED, RETRY }

    static Decision decide(boolean stopped, IOException error, int attempt, int maximumAttempts) {
        if (stopped) return Decision.STOPPED;
        if (error instanceof WorkerClient.WorkerFailure) return Decision.WORKER_FAILURE;
        if (error instanceof MemoryGuard.LimitException) return Decision.MEMORY_PREFLIGHT;
        if (error instanceof Pipeline.MemoryException) return Decision.MEMORY_PROCESSING;
        return attempt == maximumAttempts ? Decision.EXHAUSTED : Decision.RETRY;
    }

    private WatchRetryPolicy() {}
}
