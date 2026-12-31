/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** Only reuse unmodified rows in the same caller-owned decode buffer. */
final class RowWindow {
    private int[] previous;
    private int first, end;

    int take(int[] buffer, int width, int top, int rows) {
        boolean same = previous == buffer;
        previous = null; // A failed decode or smaller retry invalidates this window.
        if (!same || top < first || top >= end) return 0;
        int overlap = Math.min(rows, end - top);
        System.arraycopy(buffer, (top - first) * width, buffer, 0, overlap * width);
        return overlap;
    }

    void remember(int[] buffer, int top, int rows) {
        previous = buffer;
        first = top;
        end = top + rows;
    }
}
