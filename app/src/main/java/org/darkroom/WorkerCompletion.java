/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** Result receipt and process death must both be observed before any retry or success. */
final class WorkerCompletion {
    static final int OK = 0, CANCELLED = 1, ERROR = 2, MEMORY = 3, INTERNAL = 4;

    static String problem(boolean received, boolean dead, int status) {
        if (!dead) return "Development worker has not exited";
        if (!received) return "Development worker exited without a result; output may be incomplete";
        if (status < OK || status > INTERNAL) return "Invalid development worker result";
        return null;
    }

    private WorkerCompletion() {}
}
