/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** Pausing invalidates an in-flight attempt even if watching resumes immediately. */
final class WatchPause {
    private boolean paused;
    private boolean attempting;
    private long generation;

    synchronized void pause() {
        if (!paused) {
            paused = true;
            generation++;
        }
    }

    synchronized void resume() {
        paused = false;
        notifyAll();
    }

    synchronized boolean isPaused() { return paused; }
    synchronized boolean isQuiescent() { return !attempting; }

    synchronized long awaitReady() throws InterruptedException {
        while (paused) wait();
        return generation;
    }

    synchronized boolean interrupted(long token) {
        return paused || generation != token;
    }

    synchronized boolean startAttempt(long token) {
        if (interrupted(token)) return false;
        attempting = true;
        return true;
    }

    synchronized void finishAttempt() { attempting = false; }
}
