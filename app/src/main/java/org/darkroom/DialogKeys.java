/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.content.DialogInterface;
import android.view.KeyEvent;

/** Dialog windows receive Sony scan codes before their owning activity. */
final class DialogKeys implements DialogInterface.OnKeyListener {
    private final Activity owner;
    DialogKeys(Activity owner) { this.owner = owner; }
    public boolean onKey(DialogInterface dialog, int key, KeyEvent event) {
        boolean shutter = CameraKeys.isShutter(key, event.getScanCode());
        if (!shutter && !CameraKeys.isBack(CameraKeys.effective(key,event.getScanCode()))) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (shutter) {
                dialog.dismiss();
                owner.moveTaskToBack(true);
            } else dialog.cancel();
        }
        return true;
    }
}
