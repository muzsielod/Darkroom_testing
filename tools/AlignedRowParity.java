package org.darkroom;

import java.io.IOException;

/** Run with AlignedRowReader.java on the host. No Android dependencies. */
public final class AlignedRowParity {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    static class Fake extends AlignedRowReader {
        int start, length, decoded;
        boolean fail;
        Fake() { super(6000, 4000); }
        void open(int top, int rows) throws IOException {
            check(length == 0 && top % 32 == 0 && rows == 32);
            length = rows;
            start = top;
            if (fail) throw new IOException();
            decoded += rows;
        }
        void copy(int[] dst, int offset, int first, int count) {
            check(first >= 0 && first + count <= length);
            for (int i = 0; i < count * 6000; i++) dst[offset + i] = (start + first) * 6000 + i;
        }
        void release() { length = 0; }
    }

    public static void main(String[] args) {
        Fake reader = new Fake();
        int[] dst = new int[67 * 6000], scratch = new int[4243 * 46];
        for (int i = 0; i < dst.length; i++) dst[i] = i;
        int strips = 0;
        double scale = 4000.0 / 2828;
        for (int row = 0; row < 2828; row += 46) {
            int top = (int) Math.floor(row * scale);
            int count = Math.min(4000, (int) Math.ceil((row + 46) * scale)) - top;
            check(reader.read(top, count, dst, row == 0 ? scratch : null));
            for (int i = 0; i < count * 6000; i++) check(dst[i] == top * 6000 + i);
            strips++;
        }
        check(strips == 62 && reader.blocks == 125 && reader.decoded == 4000 && reader.length == 0);
        reader = new Fake();
        for (int i = 0; i < dst.length; i++) dst[i] = i;
        dst[65 * 6000] = -1;
        check(!reader.read(0, 66, dst, scratch) && reader.status.equals("different"));
        check(dst[65 * 6000] == -1 && reader.length == 0);
        reader = new Fake();
        check(reader.read(0, 30, dst, null));
        reader.fail = true;
        check(!reader.read(29, 66, dst, null) && reader.length == 0 && reader.status.equals("failed"));
        System.out.println("PASS: 62 strips, 125 blocks, exact rows, mismatch and decode failure");
    }
}
