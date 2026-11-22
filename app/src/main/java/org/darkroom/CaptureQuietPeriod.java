/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

/** Generation invalidates running work even if capture finishes before the next check. */
final class CaptureQuietPeriod {
    private final long delay;
    private long generation, lastActivity;
    private boolean unsettled = true;

    CaptureQuietPeriod(long delay, long now) { this.delay = delay; lastActivity = now; }
    synchronized void activity(long now) { lastActivity = now; generation++; }
    synchronized void scanFinished(boolean writing, long now) {
        if (unsettled && !writing) lastActivity = now;
        if (!unsettled && writing) { lastActivity = now; generation++; }
        unsettled = writing;
    }
    synchronized long remaining(long now) {
        return unsettled ? delay : Math.max(0, delay - Math.max(0, now - lastActivity));
    }
    synchronized long readyGeneration(long now) {
        return remaining(now) == 0 ? generation : -1;
    }
    synchronized boolean interrupted(long token) { return unsettled || token != generation; }
}
