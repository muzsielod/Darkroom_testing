package org.darkroom;

import java.io.IOException;

/** One aligned decoder block. Adjacent area strips can share the last source row. */
abstract class AlignedRowReader {
    private static final int BLOCK_ROWS = 32;
    private final int width, height;
    private int start, end;
    String status = "pending";
    int blocks;

    AlignedRowReader(int width, int height) {
        this.width = width;
        this.height = height;
    }

    abstract void open(int top, int rows) throws IOException;
    abstract void copy(int[] dst, int offset, int first, int count);
    abstract void release();

    final void close() {
        release();
        start = end = 0;
    }

    // On the first strip, dst already holds the Area reference. Use the idle
    // resize destination for comparison so the reference survives any mismatch.
    final boolean read(int top, int rows, int[] dst, int[] scratch) {
        try {
            int stop = top + rows;
            for (int y = top; y < stop;) {
                if (y < start || y >= end) {
                    close();
                    start = y / BLOCK_ROWS * BLOCK_ROWS;
                    end = Math.min(height, start + BLOCK_ROWS);
                    open(start, end - start);
                    blocks++;
                }
                int count = Math.min(stop, end) - y;
                int offset = (y - top) * width;
                if (scratch == null) {
                    copy(dst, offset, y - start, count);
                } else {
                    count = Math.min(count, scratch.length / width);
                    if (count == 0) throw new IOException("Short comparison buffer");
                    copy(scratch, 0, y - start, count);
                    for (int i = 0; i < count * width; i++) {
                        if (dst[offset + i] != scratch[i]) {
                            status = "different";
                            close();
                            return false;
                        }
                    }
                }
                y += count;
            }
            if (stop == height) close();
            status = "matched";
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError error) {
            status = error instanceof OutOfMemoryError ? "memory" : "failed";
            close();
            return false;
        }
    }
}
