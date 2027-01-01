/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Environment;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;

/** Presents diagnostic choices; photo selection remains owned by the activity. */
final class DiagnosticMenuController {
    interface Selection {
        void begin(boolean decoderOnly);
        void cpuTest();
    }

    private final Activity activity;
    private final Selection selection;

    DiagnosticMenuController(Activity activity, Selection selection) {
        this.activity = activity;
        this.selection = selection;
    }

    void show() {
        String message = "Development tests process photos twice. Originals are unchanged. "
            + "A camera restart is possible; stop if hot or unstable. Logs and test JPEGs: Darkroom/LOGS. "
            + "Processing logs are " + (Prefs.diagnosticLogging(activity) ? "enabled" : "disabled")
            + "; choosing photos for a test enables them.";
        CompactDiagnosticMenu.show(activity, "Diagnostic test", message,
            new String[] { "Choose test", Prefs.diagnosticLogging(activity) ? "Disable logs" : "Enable logs",
                Prefs.shortPauses ? "Restore normal pauses" : "Test shorter pauses",
                Prefs.reuseRows ? "Disable row reuse" : "Test row reuse" },
            new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int choice) {
                    if (choice == 0) showTestChoices();
                    else if (choice == 1) toggleLogging();
                    else if (choice == 2 && Prefs.shortPauses) Prefs.shortPauses = false;
                    else if (choice == 3 && Prefs.reuseRows) Prefs.reuseRows = false;
                    else confirmExperiment(choice == 2);
                }
            });
    }

    private void confirmExperiment(final boolean timing) {
        new AlertDialog.Builder(activity).setOnKeyListener(new DialogKeys(activity)).setTitle("Experimental setting")
            .setMessage(timing
                ? "Use 5 seconds between photos and half-second processing pauses. Monitor heat and stability. "
                    + "The capture quiet period stays at 15 seconds. Resets on process restart."
                : "Reuse overlapping decoded rows. Check image edges on this camera. Resets on process restart.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Enable", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    if (timing) Prefs.shortPauses = true;
                    else Prefs.reuseRows = true;
                }
            }).show();
    }

    private void showTestChoices() {
        CompactDiagnosticMenu.show(activity, "Choose test", "",
            new String[] { "Develop photos", "Decoder memory (one photo)",
                "Power settings (read only)", "Experimental wheel input", "CPU benchmark" },
            new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int item) {
                    if (item == 2) showPowerSettings();
                    else if (item == 3) showWheelInput();
                    else if (item == 4) selection.cpuTest();
                    else selection.begin(item == 1);
                }
            });
    }

    private void toggleLogging() {
        try {
            boolean enabled = !Prefs.diagnosticLogging(activity);
            Prefs.setDiagnosticLogging(activity, enabled);
            Toast.makeText(activity, "Processing logs " + (enabled ? "enabled" : "disabled"), Toast.LENGTH_LONG).show();
        } catch (IllegalStateException e) {
            new AlertDialog.Builder(activity).setOnKeyListener(new DialogKeys(activity)).setTitle("Diagnostics unavailable")
                .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
        }
    }

    private void showWheelInput() {
        new AlertDialog.Builder(activity).setOnKeyListener(new DialogKeys(activity)).setTitle("Experimental wheel input")
            .setMessage("This attempts up to four right/left wheel pairs at 30-second intervals, starting "
                + "15 seconds after Darkroom is minimized. They go to the focused window and may change "
                + "camera settings or trigger actions; the two directions may not cancel. Android may deny "
                + "the request. The test stops on an error, after two minutes, or when you return to Darkroom. "
                + "No photos will be developed and no wake lock is held. Keep the camera attended.")
            .setPositiveButton("Start test", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    try {
                        String path = WheelInputDiagnostic.startTest();
                        Toast.makeText(activity, "Wheel test log: " + path, Toast.LENGTH_LONG).show();
                        if (!activity.moveTaskToBack(true)) {
                            WheelInputDiagnostic.stopTest();
                            new AlertDialog.Builder(activity).setOnKeyListener(new DialogKeys(activity)).setTitle("Wheel test stopped")
                                .setMessage("Could not minimize Darkroom. No test should be relied on.")
                                .setPositiveButton("OK", null).show();
                        }
                    } catch (IOException e) {
                        showWheelError(e.toString());
                    } catch (SecurityException e) {
                        showWheelError(e.toString());
                    }
                }
            }).setNegativeButton("Cancel", null).show();
    }

    private void showWheelError(String message) {
        new AlertDialog.Builder(activity).setOnKeyListener(new DialogKeys(activity)).setTitle("Wheel test unavailable")
            .setMessage(message).setPositiveButton("OK", null).show();
    }

    private void showPowerSettings() {
        String report = PowerSettingsDiagnostic.run();
        String location;
        try {
            DiagnosticLog log = new DiagnosticLog(new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS"));
            for (String line : report.split("\n")) log.write("POWER " + line);
            location = "Log: " + log.file().getAbsolutePath();
        } catch (IOException e) {
            location = "Could not save diagnostic log: " + e.getMessage();
        } catch (SecurityException e) {
            location = "Could not save diagnostic log: " + e;
        }
        new AlertDialog.Builder(activity).setOnKeyListener(new DialogKeys(activity)).setTitle("Power settings (read only)")
            .setMessage(report + "\n\n" + location).setPositiveButton("OK", null).show();
    }
}
