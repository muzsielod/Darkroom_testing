/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

final class WheelTestSchedule {
    static final int PAIRS = 4;
    static final long DURATION_MS = 120000;

    static long due(long start, int pair) {
        if (pair < 1 || pair > PAIRS) throw new IllegalArgumentException("Invalid wheel test pair");
        return start + 15000 + (pair - 1) * 30000;
    }

    static boolean maySend(long start, long now, boolean cancelled) {
        return !cancelled && now >= start && now - start < DURATION_MS;
    }

    private WheelTestSchedule() {}
}
