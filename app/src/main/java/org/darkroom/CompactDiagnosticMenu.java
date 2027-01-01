/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Compact diagnostic choices navigable with the camera's dial and buttons. */
final class CompactDiagnosticMenu {
    static void show(Activity activity, String title, String message, String[] choices,
            final DialogInterface.OnClickListener action) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (6 * activity.getResources().getDisplayMetrics().density + 0.5f);
        content.setPadding(padding, padding, padding, padding);
        scroll.addView(content);
        if (message.length() > 0) {
            TextView description = new TextView(activity);
            description.setTextSize(12);
            description.setText(message);
            content.addView(description);
        }
        final AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(title).setView(scroll).create();
        final Button[] buttons = new Button[choices.length + 1];
        for (int i = 0; i < buttons.length; i++) {
            final int choice = i;
            Button button = new Button(activity);
            button.setText(i == choices.length ? "Cancel" : choices[i]);
            button.setTextSize(12);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            button.setPadding(padding, padding, padding, padding);
            button.setFocusableInTouchMode(true);
            button.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    dialog.dismiss();
                    if (choice < buttons.length - 1) action.onClick(dialog, choice);
                }
            });
            buttons[i] = button;
            content.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        dialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            public boolean onKey(DialogInterface d, int keyCode, KeyEvent event) {
                if (CameraKeys.isShutter(event.getKeyCode(), event.getScanCode()))
                    return new DialogKeys(activity).onKey(d, event.getKeyCode(), event);
                int key = CameraKeys.effective(event.getKeyCode(), event.getScanCode());
                if (CameraKeys.isBack(key)) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) d.dismiss();
                    return true;
                }
                boolean direction = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                    || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (!direction && !CameraKeys.isSelect(key)) return false;
                if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                int current = 0;
                for (int i = 0; i < buttons.length; i++) if (buttons[i].hasFocus()) { current = i; break; }
                if (direction) {
                    int step = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    buttons[(current + step + buttons.length) % buttons.length].requestFocus();
                } else if (event.getRepeatCount() == 0) {
                    buttons[current].performClick();
                }
                return true;
            }
        });
        dialog.show();
        buttons[0].requestFocus();
    }

    private CompactDiagnosticMenu() {}
}
