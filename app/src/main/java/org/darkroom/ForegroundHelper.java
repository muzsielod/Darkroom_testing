/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;

/** Android 8+ only (phones). Kept in its own class so the old camera never loads it. */
class ForegroundHelper {
    static void start(Service s) {
        NotificationManager nm = (NotificationManager) s.getSystemService(Service.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("darkroom", "Darkroom", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(s, "darkroom")
            .setContentTitle("Darkroom is watching for new RAW photos")
            .setSmallIcon(android.R.drawable.ic_menu_camera).build();
        s.startForeground(1, n);
    }
}
