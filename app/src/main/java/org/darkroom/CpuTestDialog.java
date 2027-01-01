/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import java.io.IOException;

/** Keep the camera UI responsive while the short-lived worker runs its test. */
final class CpuTestDialog implements Pipeline.ProfileProgress {
    private final Activity activity;
    private AlertDialog dialog;
    private volatile boolean cancelled;
    private boolean running;
    private String result;

    CpuTestDialog(Activity activity) { this.activity = activity; }

    void confirm() {
        if (running || WatchService.running) return;
        CompactDiagnosticMenu.show(activity, "CPU benchmark",
            "Compare one and two threads on synthetic pixels. No photos are opened. "
            + "Keep the camera idle. Delete stops the test. Log in Darkroom/LOGS.",
            new String[]{"Start test"}, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int index) {
                    if (index == 0 && !running && !WatchService.running) start();
                }
            });
    }

    private void start() {
        running = true;
        cancelled = false;
        result = "Complete. See Darkroom/LOGS.";
        dialog = new AlertDialog.Builder(activity).setTitle("CPU benchmark")
            .setMessage("Starting worker...").setCancelable(false)
            .setNegativeButton("Stop", null).create();
        dialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            public boolean onKey(DialogInterface d, int code, KeyEvent event) {
                if (CameraKeys.isShutter(event.getKeyCode(), event.getScanCode()))
                    return new DialogKeys(activity).onKey(d, event.getKeyCode(), event);
                int key = CameraKeys.effective(code, event.getScanCode());
                if (!CameraKeys.isBack(key) && !CameraKeys.isSelect(key)) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN) stop();
                return true;
            }
        });
        dialog.show();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stop(); }
        });
        new Thread(new Runnable() {
            public void run() {
                try {
                    synchronized (Pipeline.class) {
                        if (!cancelled) WorkerClient.benchmark(activity, CpuTestDialog.this);
                    }
                } catch (InterruptedException stopped) {
                    result = "Stopped.";
                } catch (IOException failure) {
                    result = failure.toString();
                } catch (RuntimeException failure) {
                    result = failure.toString();
                } finally {
                    activity.runOnUiThread(new Runnable() {
                        public void run() { finishTest(); }
                    });
                }
            }
        }, "darkroom-cpu-client").start();
    }

    public boolean isCancelled() { return cancelled; }
    public void onProfile(String summary) { result = summary; }
    public void onStage(final String stage, int percent) {
        activity.runOnUiThread(new Runnable() {
            public void run() {
                if (dialog != null && !cancelled) dialog.setMessage(stage);
            }
        });
    }

    private void stop() {
        cancelled = true;
        if (dialog != null) dialog.setMessage("Stopping...");
    }

    void pause() {
        if (dialog != null) {
            stop();
            dialog.dismiss();
            dialog = null;
        }
    }

    private void finishTest() {
        running = false;
        if (dialog == null) return;
        dialog.dismiss();
        dialog = null;
        if (!activity.isFinishing())
            CompactDiagnosticMenu.show(activity, "CPU benchmark", result, new String[]{"OK"},
                new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int index) {}
                });
    }
}
