/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Independent entry point for cameras with a differently signed Darkroom installed. */
public final class CpuActivity extends Activity {
    private final CpuTestDialog test = new CpuTestDialog(this);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16, 12, 16, 12);
        TextView title = new TextView(this);
        title.setText("Darkroom CPU\nStop Darkroom watching before testing. Delete exits.");
        root.addView(title);
        Button run = new Button(this);
        run.setText("CPU benchmark");
        run.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { test.confirm(); }
        });
        root.addView(run);
        setContentView(root);
        run.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = CameraKeys.effective(event.getKeyCode(), event.getScanCode());
        if (!CameraKeys.isBack(key) && !CameraKeys.isSelect(key)) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (CameraKeys.isBack(key)) finish();
            else test.confirm();
        }
        return true;
    }

    @Override protected void onPause() {
        test.pause();
        super.onPause();
    }
}
