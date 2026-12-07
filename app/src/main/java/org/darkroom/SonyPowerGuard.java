/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Temporarily asks Sony's camera power manager to suppress auto power-off while
 * Darkroom is actively developing photos. The request is refreshed because the
 * camera-side notification is treated as a lease by the Sony framework.
 *
 * The broadcast is proprietary and has no acknowledgement; callers must not
 * assume that every camera model or firmware honours it.
 */
final class SonyPowerGuard {
    private static final String TAG = "DarkroomPower";
    private static final String ACTION_APO =
        "com.android.server.DAConnectionManagerService.apo";
    private static final String ACTION_APP_INFO =
        "com.android.server.DAConnectionManagerService.AppInfoReceive";
    private static final long REFRESH_MS = 60L * 1000L;

    private static final Object LOCK = new Object();
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static int activeLeases;
    private static Context application;

    private static final Runnable refresh = new Runnable() {
        public void run() {
            synchronized (LOCK) {
                if (activeLeases == 0 || application == null) return;
                sendAutoPowerOff(application, false, "refresh");
                if (activeLeases > 0) HANDLER.postDelayed(this, REFRESH_MS);
            }
        }
    };

    static final class Lease {
        private boolean released;

        void release() {
            synchronized (LOCK) {
                if (released) return;
                released = true;
                if (activeLeases <= 0) return;
                activeLeases--;
                if (activeLeases == 0) {
                    HANDLER.removeCallbacks(refresh);
                    Context context = application;
                    application = null;
                    if (context != null) sendAutoPowerOff(context, true, "processing finished");
                }
            }
        }
    }

    private SonyPowerGuard() {}

    static Lease acquire(Context context, String operation) {
        if (context == null) throw new IllegalArgumentException("context is required");
        synchronized (LOCK) {
            if (activeLeases == 0) {
                application = context.getApplicationContext();
                notifyCameraFramework(application);
                sendAutoPowerOff(application, false, "begin " + operation);
                HANDLER.removeCallbacks(refresh);
                HANDLER.postDelayed(refresh, REFRESH_MS);
            }
            activeLeases++;
            Log.i(TAG, "Power guard acquired for " + operation + "; leases=" + activeLeases);
        }
        return new Lease();
    }

    /**
     * Recover a stale APO/NO request after an abnormal app-process termination.
     * This is only sent when no in-process processing lease is active.
     */
    static void restoreNormalIfIdle(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            if (activeLeases != 0) return;
            HANDLER.removeCallbacks(refresh);
            sendAutoPowerOff(context.getApplicationContext(), true, "idle app start");
            application = null;
        }
    }

    private static void notifyCameraFramework(Context context) {
        try {
            Intent intent = new Intent(ACTION_APP_INFO);
            intent.putExtra("package_name", context.getPackageName());
            intent.putExtra("class_name", MainActivity.class.getName());
            context.sendBroadcast(intent);
            Log.i(TAG, "Sony camera app-info notification sent");
        } catch (RuntimeException e) {
            Log.w(TAG, "Sony camera app-info notification failed", e);
        }
    }

    private static void sendAutoPowerOff(Context context, boolean enable, String reason) {
        try {
            Intent intent = new Intent(ACTION_APO);
            intent.putExtra("apo_info", enable ? "APO/NORMAL" : "APO/NO");
            context.sendBroadcast(intent);
            Log.i(TAG, "Sony auto power-off request=" + (enable ? "APO/NORMAL" : "APO/NO")
                + " reason=" + reason);
        } catch (RuntimeException e) {
            Log.w(TAG, "Sony auto power-off broadcast failed; requested enable=" + enable, e);
        }
    }
}
