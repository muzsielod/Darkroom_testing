/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Requests Android display sleep during image development.
 *
 * DevicePolicyManager.lockNow() is available from API 8; the camera app's
 * minimum Android version is API 10. Activation is an explicit Android
 * system approval and cannot be granted silently by the application.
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

    static Intent adminActivationIntent(Context context) {
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(context));
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Darkroom requests permission to turn the display off while developing photos. " +
                "It does not set a PIN, change a password, or erase data.");
        return intent;
    }

    static void turnOffDuringProcessing(Context context, String operation) {
        DevicePolicyManager manager = (DevicePolicyManager)
                context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (manager == null || !manager.isAdminActive(adminComponent(context))) {
            Log.w(TAG, "Screen-off request skipped for " + operation
                    + ": Android device-admin approval is not active");
            return;
        }
        try {
            Log.i(TAG, "Requesting display sleep for " + operation
                    + "; partial CPU wake lock and Sony power guard remain held");
            manager.lockNow();
        } catch (SecurityException e) {
            Log.w(TAG, "Android rejected screen-off request for " + operation, e);
        } catch (RuntimeException e) {
            Log.w(TAG, "Screen-off request failed for " + operation, e);
        }
    }
}
