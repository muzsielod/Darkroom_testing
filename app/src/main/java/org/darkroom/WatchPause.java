/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** Pausing invalidates an in-flight attempt even if watching resumes immediately. */
final class WatchPause {
    private boolean paused;
    private boolean attempting;
    private boolean draining;
    private long generation;

    synchronized void pause() {
        if (!paused) {
            paused = true;
            generation++;
        }
    }

    synchronized boolean pauseIfIdle() {
        draining = true;
        if (attempting) return false;
        pause();
        return true;
    }

    synchronized void resume() {
        paused = false;
        notifyAll();
    }

    synchronized boolean isPaused() { return paused; }
    synchronized boolean isQuiescent() { return !attempting; }

    synchronized long awaitReady() throws InterruptedException {
        while (paused || draining) wait();
        return generation;
    }

    synchronized boolean interrupted(long token) {
        return paused || generation != token;
    }

    synchronized boolean startAttempt(long token) {
        if (draining || interrupted(token)) return false;
        attempting = true;
        return true;
    }

    synchronized void finishAttempt() { attempting = false; }
}
