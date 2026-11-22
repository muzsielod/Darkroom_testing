/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Debug;
import java.io.File;
import java.io.IOException;

/** Conservative preflight limits, not a guarantee against camera shutdown. */
final class MemoryGuard {
    static final long MIB = 1024L * 1024L;
    static final long NATIVE_LIMIT = 48L * MIB;
    static final long AVAILABLE_RESERVE = 64L * MIB;

    static final class LimitException extends IOException {
        LimitException(String message) { super(message); }
    }

    static String reason(long nativeBytes, long available, boolean lowMemory, long inputBytes) {
        if (nativeBytes < 0 || available <= 0 || inputBytes <= 0)
            return "Cannot assess memory or input size";
        if (lowMemory || nativeBytes >= NATIVE_LIMIT || inputBytes >= NATIVE_LIMIT - nativeBytes
                || available <= AVAILABLE_RESERVE || inputBytes >= available - AVAILABLE_RESERVE)
            return "Memory precaution: native=" + nativeBytes + " available=" + available
                + " input_bytes=" + inputBytes;
        return null;
    }

    static void check(Context context, File input) throws LimitException {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) throw new LimitException("Cannot assess memory");
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        String reason = reason(Debug.getNativeHeapAllocatedSize(), info.availMem, info.lowMemory, input.length());
        if (reason != null) throw new LimitException(reason
            + "; processing stopped. Remaining photos were not developed. Power off after writes finish.");
    }

    private MemoryGuard() {}
}
