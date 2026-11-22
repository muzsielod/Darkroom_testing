package org.darkroom;

import org.junit.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

public class WatchPauseTest {
    @Test public void pauseInvalidatesAttemptsEvenAfterResume() throws Exception {
        WatchPause pause = new WatchPause();
        long first = pause.awaitReady();
        assertTrue(pause.startAttempt(first));
        assertFalse(pause.isQuiescent());
        pause.pause();
        assertTrue(pause.interrupted(first));
        pause.resume();
        assertTrue(pause.interrupted(first));
        pause.finishAttempt();
        assertTrue(pause.isQuiescent());
        assertFalse(pause.startAttempt(first));
        assertTrue(pause.startAttempt(pause.awaitReady()));
        pause.finishAttempt();
    }

    @Test public void repeatedPauseDoesNotChangeGeneration() throws Exception {
        WatchPause pause = new WatchPause();
        long first = pause.awaitReady();
        pause.pause();
        pause.pause();
        pause.resume();
        long next = pause.awaitReady();
        assertEquals(first + 1, next);
        assertTrue(pause.startAttempt(next));
        pause.finishAttempt();
    }

    @Test public void pausedWorkerWaitsUntilResumed() throws Exception {
        final WatchPause pause = new WatchPause();
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch ready = new CountDownLatch(1);
        final AtomicLong token = new AtomicLong(-1);
        pause.pause();
        Thread worker = new Thread(new Runnable() {
            public void run() {
                started.countDown();
                try {
                    token.set(pause.awaitReady());
                    ready.countDown();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        worker.start();
        try {
            assertTrue(started.await(1, TimeUnit.SECONDS));
            assertFalse(ready.await(100, TimeUnit.MILLISECONDS));
            pause.resume();
            assertTrue(ready.await(1, TimeUnit.SECONDS));
            assertFalse(pause.interrupted(token.get()));
        } finally {
            pause.resume();
            worker.interrupt();
            worker.join(1000);
        }
    }
}
