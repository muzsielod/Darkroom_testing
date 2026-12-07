/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * Optional screen-off request. Android device administration is used instead of
 * changing global brightness or covering another app with an overlay.
 */
final class ScreenOffController {
    private static final String TAG = "DarkroomScreenOff";

    private ScreenOffController() {}

    static ComponentName adminComponent(Context context) {
        return new ComponentName(context, DarkroomDeviceAdminReceiver.class);
    }

    static boolean isAdminActive(Context context) {
        DevicePolicyManager manager = (DevicePolicyManager)
                context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return manager != null && manager.isAdminActive(adminComponent(context));
    }

    /**
     * lockNow can require a credential when a secure lock is configured.
     * This feature deliberately refuses that case to avoid locking the camera
     * behind credentials or leaving it at an unexpected keyguard.
     */
    static String unavailableReason(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN) {
            return "Screen-off control requires Android 4.1 or later.";
        }
        KeyguardManager keyguard = (KeyguardManager)
                context.getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard == null || keyguard.isKeyguardSecure()) {
            return "Screen-off control is unavailable while a secure screen lock is configured.";
        }
        return null;
    }

    static Intent adminActivationIntent(Context context) {
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(context));
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Darkroom uses the Android screen-lock action only to turn the display off during photo development. " +
                "It does not set a PIN, change a password, or erase data.");
        return intent;
    }

    static void removeAdmin(Context context) {
        try {
            DevicePolicyManager manager = (DevicePolicyManager)
                    context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (manager != null && manager.isAdminActive(adminComponent(context))) {
                manager.removeActiveAdmin(adminComponent(context));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not remove optional device administrator", e);
        }
    }

    static void turnOffDuringProcessing(Context context, String operation) {
        if (!Prefs.screenOffWhileProcessing(context)) return;
        String unavailable = unavailableReason(context);
        if (unavailable != null) {
            Log.w(TAG, "Screen-off request skipped: " + unavailable);
            return;
        }
        DevicePolicyManager manager = (DevicePolicyManager)
                context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (manager == null || !manager.isAdminActive(adminComponent(context))) {
            Log.w(TAG, "Screen-off request skipped: device administrator is not active");
            return;
        }
        try {
            Log.i(TAG, "Requesting display sleep for " + operation
                    + "; partial CPU wake lock and Sony power guard remain held");
            manager.lockNow();
        } catch (SecurityException e) {
            Log.w(TAG, "Android rejected screen-off request", e);
        } catch (RuntimeException e) {
            Log.w(TAG, "Screen-off request failed", e);
        }
    }
}
