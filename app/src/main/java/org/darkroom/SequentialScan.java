// GPL-2.0-or-later. Each instance belongs to a single development worker.
package org.darkroom;

final class SequentialScan {
    private static native long open(String file, int mode);
    private static native int compare(long handle, int[] pixels, int top, int rows, long[] stats);
    private static native void close(long handle);

    private final String file;
    private long handle;
    private final long[] stats = new long[2];
    private final int[] sample = {-1,-1,-1,-1};
    private int mode = -1, checked, differences;
    private long elapsed, decode;
    private String status = "pending";

    SequentialScan(String file) { this.file = file; }

    void check(int[] pixels, int top, int rows) {
        if (!status.equals("pending")) return;
        long start = System.nanoTime();
        try {
            if (handle == 0) {
                System.loadLibrary("darkroom_scan");
                int best = Integer.MAX_VALUE;
                for (int i = 0; i < sample.length; ++i) {
                    handle = open(file, i);
                    if (handle == 0) { status = "unsupported"; return; }
                    sample[i] = compare(handle, pixels, 0, Math.min(rows,32), stats);
                    release();
                    if (sample[i] < 0) { status = "sample_error"; return; }
                    if (sample[i] < best) { best = sample[i]; mode = i; }
                }
                handle = open(file, mode);
                if (handle == 0) { status = "open_error"; return; }
            }
            int diff = compare(handle, pixels, top, rows, stats);
            if (diff < 0) { status = "read_error"; return; }
            checked += (int)stats[1];
            differences += diff;
            decode += stats[0];
            if (top + rows == 4000)
                status = checked != 4000 ? "incomplete" : differences == 0 ? "matched" : "different";
        } catch (UnsatisfiedLinkError | OutOfMemoryError | RuntimeException e) {
            status = "unavailable";
        } finally {
            if (!status.equals("pending")) release();
            elapsed += System.nanoTime() - start;
        }
    }

    void release() {
        if (handle != 0) { close(handle); handle = 0; }
    }

    String summary() {
        return " scan=" + status + " scan_mode=" + mode + " scan_rows=" + checked
            + " scan_diff=" + differences + " scan_decode_ms=" + decode/1000000
            + " scan_extra_ms=" + elapsed/1000000 + " scan_sample="
            + sample[0] + "," + sample[1] + "," + sample[2] + "," + sample[3];
    }
}
