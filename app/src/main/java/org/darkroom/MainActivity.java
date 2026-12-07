/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.Manifest;
import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Flow: wheel to a film -> OK loads it and starts watching -> minimize (MENU) -> shoot JPEG.
 * Up = options, down = pick existing files. The WatchService develops each new JPEG into DRKxxxxx.JPG.
 * Navigation is focus-based (D-pad / wheel / buttons); touch works too. The camera's Delete key
 * (and Back) goes back one screen; on the home screen it asks Exit or Minimize.
 */
public class MainActivity extends Activity {
    private static final int HOME = 0, SETTINGS = 1, WATCH = 2, BROWSE = 3, BUSY = 5;
    private static final int REQUEST_SCREEN_OFF_ADMIN = 6412;
    private static final int[] WATCH_CONTROLS = { R.id.minimize, R.id.change_film, R.id.view_photos, R.id.recovery, R.id.stop, R.id.exit };
    private static final int[] SETTING_CONTROLS = {
        R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.s5, R.id.s6, R.id.s7, R.id.s8
    };
    private static final int[] SETTING_ACTIONS = { R.id.start, R.id.back, R.id.fullres, R.id.date_imprint, R.id.screen_off };
    private static final int[] BROWSE_ACTIONS = { R.id.next, R.id.view_photos, R.id.back };
    private static final int[] SLIDER_IDS = { R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.s5, R.id.s6, R.id.s7, R.id.s8 };
    private static final int[] SLIDER_LABEL_IDS = { R.id.l0, R.id.l1, R.id.l2, R.id.l3, R.id.l4, R.id.l5, R.id.l6, R.id.l7, R.id.l8 };
    private static final String[] SLIDER_NAMES = {
        "Highlight Tone (H-Tone, 50 neutral)",
        "Shadow Tone (S-Tone, 50 neutral)",
        "Grain Effect (0 off)",
        "Sharpness & Noise Reduction (50 neutral; below = denoise, above = sharpen)",
        "Halation (0 off)",
        "Contrast (50 neutral)",
        "Saturation (50 neutral; B&W stays B&W)",
        "Highlight Rolloff (0 off)",
        "B&W Colour Filter"
    };
    private static final String[] BW_FILTER_NAMES = { "Neutral", "Yellow", "Orange", "Red", "Green", "Blue" };
    private static final int WHITE = 0xFFFFFFFF, ORANGE = 0xFFFFB52E, GREEN = 0xFF66FF66;

    private boolean processingKeepScreenOn;

    private int screen = HOME;
    private File root, dir;
    private final List<File> selected = new ArrayList<File>();
    private List<FilmStock> stocks;
    private FilmStock stock;
    private DevelopSettings settings;
    private static DevelopQueue queue;
    private static DiagnosticQueue diagnosticQueue;
    private boolean diagnosticSelection;
    private boolean decoderSelection;
    private boolean homeDeleteDown, homeDeleteLong;
    private AlertDialog activeDialog;
    private boolean editing; // a settings slider has been "entered" so left/right/wheel change its value
    private List<File> browseEntries = new ArrayList<File>();
    private boolean browseHasUp;
    private int browsePosition;
    private int lastSettingControl = R.id.s0;
    private int manualIndex, manualTotal, manualPercent;
    private boolean deletePending;
    private boolean exitDialogShown;
    private AlertDialog busyExitDialog;
    private boolean manualStartPending;
    private final Runnable startManualWhenPaused = new Runnable() {
        public void run() {
            if (!manualStartPending || screen != BROWSE) return;
            if (!WatchService.browsingQuiescent()) {
                ui.postDelayed(this, 250);
                return;
            }
            manualStartPending = false;
            showProgress();
        }
    };
    private final Runnable homeDeleteLongPress = new Runnable() {
        public void run() {
            if (!homeDeleteDown || screen != HOME || isBusy()) return;
            homeDeleteLong = true;
            if (WatchService.running) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostic test")
                    .setMessage("Stop watching before starting the diagnostic test.")
                    .setPositiveButton("OK", null).show();
                return;
            }
            new DiagnosticMenuController(MainActivity.this, new DiagnosticMenuController.Selection() {
                public void begin(boolean decoderOnly) { beginDiagnosticSelection(decoderOnly); }
            }).show();
        }
    };

    private void beginDiagnosticSelection(boolean decoderOnly) {
        try {
            Prefs.setDiagnosticLogging(this, true);
        } catch (IllegalStateException e) {
            new AlertDialog.Builder(this).setTitle("Diagnostics unavailable")
                .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
            return;
        }
        diagnosticSelection = true;
        decoderSelection = decoderOnly;
        selected.clear();
        dir = root;
        showBrowse(0);
    }

    private final DiagnosticQueue.Listener diagnosticListener = new DiagnosticQueue.Listener() {
        public void onProgress(int i, int n, String stage, int pct) {
            manualIndex = i; manualTotal = n; manualPercent = pct;
            if (screen == BUSY) {
                updateBusy();
                ((TextView) findViewById(R.id.busy_status)).setText("Diagnostic: " + stage);
            }
        }
        public void onFinished(boolean cancelled, String error, String logPath, boolean repeat) {
            final DiagnosticQueue completed = diagnosticQueue;
            diagnosticQueue = null;
            diagnosticSelection = false;
            selected.clear();
            if (isFinishing()) return;
            clearBusyExit();
            showHome();
            String location = logPath.length() == 0 ? "No log could be created." : "Log: " + logPath;
            if (error.length() > 0) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostic stopped")
                    .setMessage(error + "\n\n" + location).setPositiveButton("OK", null).show();
            } else if (completed != null && completed.decoderOnly() && !cancelled) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Decoder test completed")
                    .setMessage(location).setPositiveButton("OK", null).show();
            } else if (cancelled || repeat) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostic stopped")
                    .setMessage(location).setPositiveButton("OK", null).show();
            } else {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Initial test completed")
                    .setMessage(location + "\n\nStart repeated testing? It will continue until stopped "
                        + "and can fill the card. Double-press Delete and choose Exit to stop.")
                    .setPositiveButton("Start repeat", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            if (completed != null && !isBusy() && !WatchService.running)
                                startDiagnostic(completed.files(), completed.stock(), completed.settings(), true);
                        }
                    }).setNegativeButton("Done", null).show();
            }
        }
    };
    private final DevelopQueue.Listener manualListener = new DevelopQueue.Listener() {
        public void onProgress(int i, int n, String name, String st, int pct) {
            manualIndex = i + 1;
            manualTotal = n;
            manualPercent = pct;
            updateBusy();
        }
        public void onFinished(boolean cancelled, int failures, String lastError) {
            queue = null;
            selected.clear();
            if (isFinishing()) return;
            clearBusyExit();
            showHome();
            if (failures > 0) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Development failed")
                    .setMessage("Failed: " + failures + " photo(s)\n" + lastError)
                    .setPositiveButton("OK", null).show();
            } else if (!cancelled) {
                Toast.makeText(MainActivity.this, "Done - DRK files saved next to the originals", Toast.LENGTH_LONG).show();
            }
        }
    };
    private final Runnable minimizeAfterDelete = new Runnable() {
        public void run() {
            deletePending = false;
            if (isBusy()) moveTaskToBack(true);
        }
    };
    private final Handler ui = new Handler();
    private final Runnable refresh = new Runnable() {
        public void run() {
            if (isBusy()) {
                if (screen != BUSY) showBusy();
                syncProcessingPowerSaver();
                updateBusy();
            } else if (screen == BUSY) {
                clearBusyExit();
                if (WatchService.running) showWatch(); else showHome();
            } else updateWatch();
            ui.postDelayed(this, 250);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        SonyPowerGuard.restoreNormalIfIdle(this);
        root = new File(Environment.getExternalStorageDirectory(), "DCIM");
        dir = root;
        if (Build.VERSION.SDK_INT >= 23 && !hasStoragePermission()) {
            requestPermissions(new String[] {
                Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE }, 1);
        } else begin();
    }

    @Override protected void onDestroy() {
        if (screen == BROWSE && queue == null) WatchService.resumeAfterBrowsing();
        ui.removeCallbacks(startManualWhenPaused);
        if (queue != null) queue.clearListener(manualListener);
        if (diagnosticQueue != null) diagnosticQueue.clearListener(diagnosticListener);
        ui.removeCallbacks(refresh);
        ui.removeCallbacks(minimizeAfterDelete);
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        syncProcessingPowerSaver();
        if (screen == BROWSE && queue == null) WatchService.pauseForBrowsing();
        if (WheelInputDiagnostic.isActive()) {
            WheelInputDiagnostic.stopTest();
            Toast.makeText(this, "Wheel test stopped; check Darkroom/LOGS", Toast.LENGTH_LONG).show();
        }
        if (queue != null) queue.setListener(manualListener);
        if (diagnosticQueue != null) diagnosticQueue.setListener(diagnosticListener);
        if (manualStartPending) ui.post(startManualWhenPaused);
        ui.removeCallbacks(refresh);
        ui.post(refresh);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SCREEN_OFF_ADMIN) return;
        boolean enabled = resultCode == RESULT_OK
                && ScreenOffController.isAdminActive(this)
                && ScreenOffController.unavailableReason(this) == null;
        Prefs.setScreenOffWhileProcessing(this, enabled);
        if (!enabled) ScreenOffController.removeAdmin(this);
        if (screen == SETTINGS) showSettings();
        Toast.makeText(this, enabled
                ? "Screen-off during processing enabled."
                : "Screen-off during processing was not enabled.", Toast.LENGTH_LONG).show();
    }

    @Override protected void onPause() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        processingKeepScreenOn = false;
        if (screen == BROWSE && queue == null) WatchService.resumeAfterBrowsing();
        if (queue != null) queue.clearListener(manualListener);
        if (diagnosticQueue != null) diagnosticQueue.clearListener(diagnosticListener);
        ui.removeCallbacks(refresh);
        ui.removeCallbacks(minimizeAfterDelete);
        ui.removeCallbacks(homeDeleteLongPress);
        ui.removeCallbacks(startManualWhenPaused);
        homeDeleteDown = false;
        deletePending = false;
        super.onPause();
    }

    /**
     * Keep the app display awake during active development. Do not dim or cover the
     * display: the previous two-minute dimmer coincided with a camera restart on ILCE-7.
     * Sony auto-power-off suppression is handled independently by SonyPowerGuard.
     */
    private void syncProcessingPowerSaver() {
        boolean active = isBusy() && screen == BUSY && hasWindowFocus();
        if (active) {
            if (!processingKeepScreenOn) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                processingKeepScreenOn = true;
            }
        } else if (processingKeepScreenOn) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            processingKeepScreenOn = false;
        }
    }

    private void resetProcessingIdleTimer() {
        // There is intentionally no screen-dimming timer in this camera-test build.
        if (isBusy() && screen == BUSY && hasWindowFocus()) syncProcessingPowerSaver();
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        resetProcessingIdleTimer();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) syncProcessingPowerSaver();
        else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            processingKeepScreenOn = false;
        }
    }

    private boolean hasStoragePermission() {
        return Build.VERSION.SDK_INT < 23
                || (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != 1) return;
        if (!hasStoragePermission()) {
            Toast.makeText(this, "Storage permission is required to develop photos in DCIM",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        begin();
    }

    private void begin() {
        stocks = FilmCatalog.all(this);
        stock = Prefs.stock(this);
        settings = Prefs.settings(this);
        if (WatchService.running) showWatch(); else showHome();
    }

    // ---------- Home: film carousel ----------
    private int indexOfStock() {
        for (int i = 0; i < stocks.size(); i++) if (stocks.get(i).id.equals(stock.id)) return i;
        return 0;
    }

    private CameraBackView homeView;

    /** Sony cameras report Delete and the dials as keyCode 0, distinguished only by scan code. */
    private static int effectiveKey(KeyEvent e) {
        return CameraKeys.effective(e.getKeyCode(), e.getScanCode());
    }

    private void showHome() {
        screen = HOME;
        final CameraBackView v = new CameraBackView(this);
        homeView = v;
        v.setStocks(stocks, indexOfStock());
        v.setListener(new CameraBackView.Listener() {
            public boolean onIndexChanged(int i) {
                return selectFilm(stocks.get(i));
            }
            public void onSelect(int i) { startWatching(); }
            public void onOptions(int i) { showSettings(); slideIn(1f); }
            public void onFiles(int i) {
                openFileBrowser();
            }
        });
        setContentView(v);
        v.requestFocus();
    }

    private boolean selectFilm(FilmStock next) {
        try {
            if (WatchService.running) {
                if (!WatchService.changeFilm(next)) {
                    Toast.makeText(this, "Finish pending photos and check camera storage before changing film", Toast.LENGTH_LONG).show();
                    return false;
                }
            } else {
                Prefs.setStock(this, next.id);
            }
            stock = next;
            settings = Prefs.settings(this, stock);
            return true;
        } catch (IllegalStateException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void openFileBrowser() {
        WatchService.pauseForBrowsing();
        dir = root;
        showBrowse(0);
        slideIn(-1f);
    }

    /** Slides the new screen in from the top (-1) or bottom (1). */
    private void slideIn(float fromY) {
        TranslateAnimation a = new TranslateAnimation(Animation.RELATIVE_TO_PARENT, 0, Animation.RELATIVE_TO_PARENT, 0,
            Animation.RELATIVE_TO_PARENT, fromY, Animation.RELATIVE_TO_PARENT, 0);
        a.setDuration(220);
        findViewById(android.R.id.content).startAnimation(a);
    }

    private void confirmExit() {
        activeDialog = new AlertDialog.Builder(this)
            .setTitle("Darkroom")
            .setMessage("Exit the app or keep it running minimized?")
            .setOnKeyListener(new DialogInterface.OnKeyListener() {
                public boolean onKey(DialogInterface dialog, int keyCode, KeyEvent event) {
                    if (isBusy()) { dialog.dismiss(); return true; }
                    if (!isShutterKey(event)) return false;
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        dialog.dismiss();
                        minimizeForShutter();
                    }
                    return true;
                }
            })
            .setPositiveButton("Exit", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (isBusy()) return;
                    stopService(new Intent(MainActivity.this, WatchService.class));
                    finish();
                }
            })
            .setNegativeButton("Minimize", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) { if (!isBusy()) moveTaskToBack(true); }
            })
            .show();
    }

    private void goBack() {
        switch (screen) {
            case HOME: confirmExit(); break;
            case SETTINGS: Prefs.save(this, settings); showHome(); break;
            case WATCH: showHome(); break;
            case BROWSE:
                if (!dir.equals(root) && dir.getParentFile() != null) { dir = dir.getParentFile(); showBrowse(0); }
                else {
                    diagnosticSelection = false;
                    selected.clear();
                    manualStartPending = false;
                    ui.removeCallbacks(startManualWhenPaused);
                    WatchService.resumeAfterBrowsing();
                    showHome();
                }
                break;
        }
    }

    // ---------- Optional settings ----------
    private void showSettings() {
        screen = SETTINGS;
        editing = false;
        lastSettingControl = R.id.s0;
        setContentView(R.layout.screen_settings);
        ((TextView) findViewById(R.id.title)).setText(stock.name + " - options");
        int[] values = { settings.highlightTone, settings.shadowTone, settings.grain, settings.detail,
            settings.halation, settings.contrast, settings.saturation, settings.highlightRolloff, settings.bwFilter };
        boolean showBwFilter = stock.bw && !stock.spectral;
        findViewById(R.id.bw_filter_row).setVisibility(showBwFilter ? View.VISIBLE : View.GONE);
        findViewById(R.id.l8).setVisibility(showBwFilter ? View.VISIBLE : View.GONE);
        findViewById(R.id.s8).setVisibility(showBwFilter ? View.VISIBLE : View.GONE);
        for (int i = 0; i < SLIDER_IDS.length; i++) bind(i, values[i]);
        bindOutputOptions();
        findViewById(R.id.settings_instructions).setFocusable(false);
        final Button start = (Button) findViewById(R.id.start);
        start.setText(WatchService.running ? "Stop watching" : "Start watching");
        start.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (WatchService.running) stopWatching();
                else startWatching();
            }
        });
        for (int id : SETTING_ACTIONS) findViewById(id).setFocusableInTouchMode(true);
        findViewById(R.id.fullres).setFocusableInTouchMode(true);
        findViewById(R.id.back).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        findViewById(R.id.s0).post(new Runnable() {
            public void run() {
                View slider = findViewById(R.id.s0);
                if (screen == SETTINGS && slider != null) slider.requestFocus();
            }
        });
    }

    private void bindOutputOptions() {
        CheckBox cb = (CheckBox) findViewById(R.id.fullres);
        cb.setChecked(Prefs.fullRes(this));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Prefs.setFullRes(MainActivity.this, v); }
        });
        CheckBox dateImprint = (CheckBox) findViewById(R.id.date_imprint);
        dateImprint.setChecked(Prefs.dateImprint(this));
        dateImprint.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) {
                try {
                    Prefs.setDateImprint(MainActivity.this, v);
                } catch (IllegalStateException e) {
                    c.setOnCheckedChangeListener(null);
                    c.setChecked(Prefs.dateImprint(MainActivity.this));
                    c.setOnCheckedChangeListener(this);
                    activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Setting not saved")
                        .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
                }
            }
        });

        final CheckBox screenOff = (CheckBox) findViewById(R.id.screen_off);
        final TextView screenOffHint = (TextView) findViewById(R.id.screen_off_hint);
        final String unavailable = ScreenOffController.unavailableReason(this);
        if (unavailable != null) {
            Prefs.setScreenOffWhileProcessing(this, false);
            ScreenOffController.removeAdmin(this);
            screenOff.setChecked(false);
            screenOff.setEnabled(false);
            screenOffHint.setText(unavailable);
        } else {
            screenOff.setChecked(Prefs.screenOffWhileProcessing(this)
                    && ScreenOffController.isAdminActive(this));
            screenOffHint.setText("Requires approval for Darkroom to turn the display off. No PIN or screen lock may be configured.");
            screenOff.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton c, boolean enabled) {
                    if (!enabled) {
                        Prefs.setScreenOffWhileProcessing(MainActivity.this, false);
                        ScreenOffController.removeAdmin(MainActivity.this);
                        screenOffHint.setText("Screen-off control is disabled.");
                        return;
                    }
                    String reason = ScreenOffController.unavailableReason(MainActivity.this);
                    if (reason != null) {
                        c.setOnCheckedChangeListener(null);
                        c.setChecked(false);
                        c.setOnCheckedChangeListener(this);
                        Toast.makeText(MainActivity.this, reason, Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (ScreenOffController.isAdminActive(MainActivity.this)) {
                        Prefs.setScreenOffWhileProcessing(MainActivity.this, true);
                        screenOffHint.setText("Enabled. The display will be switched off when a development attempt starts.");
                        return;
                    }
                    c.setOnCheckedChangeListener(null);
                    c.setChecked(false);
                    c.setOnCheckedChangeListener(this);
                    try {
                        startActivityForResult(ScreenOffController.adminActivationIntent(MainActivity.this),
                                REQUEST_SCREEN_OFF_ADMIN);
                    } catch (RuntimeException e) {
                        Toast.makeText(MainActivity.this, "Could not open device-admin approval: " + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                }
            });
        }
    }

    private void refreshSliderLabel(int i) {
        SeekBar bar = (SeekBar) findViewById(SLIDER_IDS[i]);
        TextView label = (TextView) findViewById(SLIDER_LABEL_IDS[i]);
        boolean focused = bar.hasFocus();
        String value = i == 8 ? BW_FILTER_NAMES[Math.max(0, Math.min(5, bar.getProgress()))]
            : Integer.toString(bar.getProgress());
        label.setText(SLIDER_NAMES[i] + ": " + value + (focused && editing ? "   < >" : ""));
        label.setTextColor(focused ? (editing ? GREEN : ORANGE) : WHITE);
    }

    private void bind(final int which, int value) {
        final SeekBar bar = (SeekBar) findViewById(SLIDER_IDS[which]);
        bar.setFocusable(true);
        bar.setFocusableInTouchMode(true);
        bar.setThumb(getResources().getDrawable(R.drawable.slider_thumb));
        bar.setMax(which == 8 ? 5 : 100);
        bar.setProgress(which == 8 ? Math.max(0, Math.min(5, value)) : value);
        bar.setKeyProgressIncrement(which == 8 ? 1 : 5);
        refreshSliderLabel(which);
        bar.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean focused) {
                if (!focused) editing = false;
                refreshSliderLabel(which);
                if (focused) showFocusedProperty(which, bar);
            }
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                settings.setSliderValue(which, v);
                refreshSliderLabel(which);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
    }

    private void showFocusedProperty(final int which, final SeekBar bar) {
        final ScrollView scroll = (ScrollView) findViewById(R.id.settings_scroll);
        final View label = findViewById(SLIDER_LABEL_IDS[which]);
        scroll.post(new Runnable() {
            public void run() {
                if (screen != SETTINGS || findViewById(R.id.settings_scroll) != scroll || !bar.hasFocus()) return;
                int contentTop = scroll.getChildAt(0).getTop();
                int top = contentTop + label.getTop() - scroll.getPaddingTop();
                int bottom = contentTop + bar.getBottom() + scroll.getPaddingBottom();
                int y = SettingsScrollPosition.forProperty(scroll.getScrollY(), scroll.getHeight(),
                    top, bottom, which == 0);
                scroll.scrollTo(0, y);
            }
        });
    }

    private void moveFocus(int[] controls, int direction) {
        int current = 0;
        for (int i = 0; i < controls.length; i++) {
            if (findViewById(controls[i]).hasFocus()) { current = i; break; }
        }
        editing = false;
        int next = current;
        do {
            next = (next + direction + controls.length) % controls.length;
            View candidate = findViewById(controls[next]);
            if (candidate.getVisibility() == View.VISIBLE && candidate.isEnabled()) {
                candidate.requestFocus();
                return;
            }
        } while (next != current);
    }

    // ---------- Navigation (wheel, D-pad, trackball) ----------
    private static boolean isBackKey(int k) {
        return CameraKeys.isBack(k);
    }

    private static boolean isSelectKey(int k) {
        return CameraKeys.isSelect(k);
    }

    /** Wheel rotation / left-right-style step: -1 previous, +1 next. */
    private void wheel(int d) {
        if (screen == BROWSE) browseStep(d);
        else if (screen == WATCH) moveFocus(WATCH_CONTROLS, d);
        else if (screen == SETTINGS) {
            View f = getCurrentFocus();
            if (editing && f instanceof SeekBar) {
                SeekBar bar = (SeekBar) f;
                bar.setProgress(bar.getProgress() + d * Math.max(1, bar.getKeyProgressIncrement()));
            } else moveFocus(isSettingAction(f) ? SETTING_ACTIONS : SETTING_CONTROLS, d);
        }
    }

    private boolean isSettingAction(View view) {
        if (view == null) return false;
        for (int id : SETTING_ACTIONS) if (view.getId() == id) return true;
        return false;
    }

    @Override public boolean onTrackballEvent(MotionEvent e) {
        if (isBusy()) return true;
        if (screen != HOME && e.getAction() == MotionEvent.ACTION_MOVE) {
            float d = Math.abs(e.getY()) > Math.abs(e.getX()) ? e.getY() : e.getX();
            if (Math.abs(d) > 0.2f) { wheel(d > 0 ? 1 : -1); return true; }
        }
        return super.onTrackballEvent(e);
    }

    private boolean handleKey(int key) {
        int step = CameraKeys.direction(key);
        boolean vertical = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean horizontal = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;

        if (step != 0) {
            if (screen == BROWSE && horizontal) {
                moveBrowseFocus(step);
                return true;
            }
            if (screen == SETTINGS && horizontal && !editing) {
                moveSettingsColumn(step);
                return true;
            }
            if (screen == SETTINGS && vertical) {
                moveFocus(isSettingAction(getCurrentFocus()) ? SETTING_ACTIONS : SETTING_CONTROLS, step);
                return true;
            }
            wheel(step);
            return true;
        }
        if (!isSelectKey(key)) return false;
        return activateFocusedControl();
    }

    private void moveBrowseFocus(int direction) {
        ListView list = (ListView) findViewById(R.id.list);
        if (direction > 0 && list.hasFocus()) {
            if (list.getSelectedItemPosition() >= 0) browsePosition = list.getSelectedItemPosition();
            findViewById(R.id.next).requestFocus();
        } else if (direction < 0 && !list.hasFocus()) {
            list.requestFocus();
            if (list.getCount() > 0) list.setSelection(Math.min(browsePosition, list.getCount() - 1));
        }
    }

    private void moveSettingsColumn(int direction) {
        View focus = getCurrentFocus();
        if (direction > 0 && !isSettingAction(focus)) {
            if (focus != null) lastSettingControl = focus.getId();
            findViewById(R.id.start).requestFocus();
        } else if (direction < 0 && isSettingAction(focus)) {
            findViewById(lastSettingControl).requestFocus();
        }
    }

    private boolean activateFocusedControl() {
        if (screen == BROWSE) { activateBrowseFocus(); return true; }
        View focused = getCurrentFocus();
        if (screen == SETTINGS && focused instanceof SeekBar) {
            editing = !editing;
            for (int i = 0; i < SLIDER_IDS.length; i++) refreshSliderLabel(i);
            return true;
        }
        if (focused instanceof CheckBox) { ((CheckBox) focused).toggle(); return true; }
        if (focused instanceof Button) { focused.performClick(); return true; }
        return false;
    }

    private static boolean isShutterKey(KeyEvent event) {
        return CameraKeys.isShutter(event.getKeyCode(), event.getScanCode());
    }

    private void minimizeForShutter() {
        if (screen == SETTINGS) Prefs.save(this, settings);
        moveTaskToBack(true);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (isBusy() && isShutterKey(event)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
                minimizeForShutter();
            return true;
        }
        if (isBusy()) {
            if (screen == BUSY && handleBusyNavigation(event)) return true;
            handleBusyKey(event);
            return true;
        }
        if (isShutterKey(event)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                minimizeForShutter();
            }
            return true;
        }
        int key = effectiveKey(event);
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (screen == HOME && isBackKey(key)) {
            handleHomeBack(event);
            return true;
        }
        if (isBackKey(key)) {
            if (down && event.getRepeatCount() == 0) goBack();
            return true;
        }
        if (screen == HOME) {
            if (key != 0 && event.getKeyCode() == 0 && homeView != null) {
                if (down) homeView.onKeyDown(key, event);
                return true;
            }
        } else if (event.getKeyCode() == KeyEvent.KEYCODE_UNKNOWN
                && (event.getScanCode() == 634 || event.getScanCode() == 635)) {
            if (down) wheel(event.getScanCode() == 634 ? -1 : 1);
            return true;
        } else if (down) {
            if (handleKey(key)) return true;
        }
        if (key == KeyEvent.KEYCODE_UNKNOWN) return true;
        return super.dispatchKeyEvent(event);
    }

    private boolean handleBusyNavigation(KeyEvent event) {
        int key = effectiveKey(event);
        if (isBackKey(key) || isShutterKey(event)) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        int direction = CameraKeys.direction(key);
        if (direction != 0) {
            moveFocus(new int[] { R.id.busy_files, R.id.busy_change_film }, direction);
        } else if (isSelectKey(key)) {
            View focus = getCurrentFocus();
            if (focus instanceof Button) focus.performClick();
        }
        return true;
    }

    private void handleBusyKey(KeyEvent event) {
        if (!isBackKey(effectiveKey(event)) || event.getAction() != KeyEvent.ACTION_DOWN
                || event.getRepeatCount() != 0) return;
        if (deletePending) {
            ui.removeCallbacks(minimizeAfterDelete);
            deletePending = false;
            showBusyExitDialog();
        } else {
            deletePending = true;
            ui.postDelayed(minimizeAfterDelete, 400);
        }
    }

    private void handleHomeBack(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            homeDeleteDown = true;
            homeDeleteLong = false;
            ui.postDelayed(homeDeleteLongPress, 1300);
        } else if (event.getAction() == KeyEvent.ACTION_UP && homeDeleteDown) {
            homeDeleteDown = false;
            ui.removeCallbacks(homeDeleteLongPress);
            if (!homeDeleteLong) goBack();
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) resetProcessingIdleTimer();
        if (isBusy() && screen != BUSY) return true;
        return super.dispatchTouchEvent(event);
    }

    private boolean isBusy() {
        return queue != null || diagnosticQueue != null
            || (WatchService.running && WatchService.busy && !WatchService.pausedForBrowsing());
    }

    private void showBusy() {
        if (activeDialog != null) {
            activeDialog.dismiss();
            activeDialog = null;
        }
        screen = BUSY;
        setContentView(R.layout.screen_busy);
        boolean watching = queue == null && diagnosticQueue == null && WatchService.running;
        View files = findViewById(R.id.busy_files);
        View changeFilm = findViewById(R.id.busy_change_film);
        files.setVisibility(watching ? View.VISIBLE : View.GONE);
        changeFilm.setVisibility(View.VISIBLE);
        ((Button) changeFilm).setText("Choose Film");
        files.setFocusableInTouchMode(true);
        changeFilm.setFocusableInTouchMode(true);
        files.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFileBrowser(); }
        });
        changeFilm.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stopProcessingAndChooseFilm(); }
        });
        if (watching) files.requestFocus(); else changeFilm.requestFocus();
        updateBusy();
        syncProcessingPowerSaver();
    }

    private void stopProcessingAndChooseFilm() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        processingKeepScreenOn = false;
        ui.removeCallbacks(startManualWhenPaused);
        manualStartPending = false;
        if (queue != null) {
            queue.clearListener(manualListener);
            queue.cancel();
            queue = null;
        }
        if (diagnosticQueue != null) {
            diagnosticQueue.clearListener(diagnosticListener);
            diagnosticQueue.cancelTest();
            diagnosticQueue = null;
        }
        if (WatchService.running)
            stopService(new Intent(MainActivity.this, WatchService.class));
        selected.clear();
        diagnosticSelection = false;
        decoderSelection = false;
        clearBusyExit();
        showHome();
    }

    private void updateBusy() {
        if (screen != BUSY) return;
        boolean manual = queue != null || diagnosticQueue != null;
        int index = manual ? manualIndex : WatchService.busyIndex;
        int total = manual ? manualTotal : WatchService.busyTotal;
        int percent = manual ? manualPercent : WatchService.percent;
        ((TextView) findViewById(R.id.busy_status)).setText(diagnosticQueue != null ? "Diagnostic test" : (manual ? "" : WatchService.status));
        ((TextView) findViewById(R.id.busy_count)).setText(index + "/" + total);
        ((TextView) findViewById(R.id.busy_percent)).setText(percent + "%");
        ((ProgressBar) findViewById(R.id.busy_bar)).setProgress(percent);
    }

    private void clearBusyExit() {
        if (busyExitDialog != null) busyExitDialog.dismiss();
        ui.removeCallbacks(minimizeAfterDelete);
        deletePending = false;
    }

    private void showBusyExitDialog() {
        if (exitDialogShown) return;
        exitDialogShown = true;
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Exit or resume?")
            .setMessage("Exit stops processing. Watched photos remain pending.")
            .setPositiveButton("Exit", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (!isBusy()) return;
                    if (queue != null) queue.cancel();
                    if (diagnosticQueue != null) diagnosticQueue.cancelTest();
                    stopService(new Intent(MainActivity.this, WatchService.class));
                    finish();
                }
            })
            .setNegativeButton("Resume", null)
            .create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { exitDialogShown = false; busyExitDialog = null; }
        });
        busyExitDialog = dialog;
        dialog.show();
    }

    private void startWatching() {
        if (WatchService.running && !WatchService.recoveryBlocked) { showWatch(); return; }
        if (showInterruptionIfPresent()) return;
        Prefs.save(this, settings);
        Intent i = new Intent(this, WatchService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        showWatch();
    }

    // ---------- Watching ----------
    private void stopWatching() {
        stopService(new Intent(this, WatchService.class));
        showHome();
    }

    private void showWatch() {
        screen = WATCH;
        setContentView(R.layout.screen_watch);
        findViewById(R.id.change_film).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showHome(); }
        });
        findViewById(R.id.view_photos).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openViewer(); }
        });
        findViewById(R.id.recovery).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showInterruptionIfPresent(); }
        });
        ((Button) findViewById(R.id.minimize)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { moveTaskToBack(true); }
        });
        ((Button) findViewById(R.id.stop)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stopWatching(); }
        });
        ((Button) findViewById(R.id.exit)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, WatchService.class));
                finish();
            }
        });
        for (int id : WATCH_CONTROLS) {
            View control = findViewById(id);
            control.setFocusable(true);
            control.setFocusableInTouchMode(true);
        }
        findViewById(R.id.minimize).post(new Runnable() {
            public void run() {
                View minimize = findViewById(R.id.minimize);
                if (screen == WATCH && minimize != null) minimize.requestFocus();
            }
        });
    }

    private void updateWatch() {
        if (screen != WATCH) return;
        ((TextView) findViewById(R.id.stock)).setText("Stock: " + Prefs.stock(this).name);
        ((TextView) findViewById(R.id.status)).setText(WatchService.status);
        findViewById(R.id.recovery).setVisibility(WatchService.recoveryBlocked ? View.VISIBLE : View.GONE);
        ((ProgressBar) findViewById(R.id.bar)).setProgress(WatchService.percent);
        ((TextView) findViewById(R.id.summary)).setText("Developed: " + WatchService.done
            + (WatchService.pendingCount > 0 ? "\nPending: " + WatchService.pendingCount : "")
            + (WatchService.last.length() > 0 ? "\nLast: " + WatchService.last : "")
            + (WatchService.lastError.length() > 0 ? "\n" + WatchService.lastError : "")
            + (WatchService.diagnostic.length() > 0 ? "\n" + WatchService.diagnostic : "")
            + (WatchService.styleWarning.length() > 0 ? "\n" + WatchService.styleWarning : "")
            + (WatchService.info.length() > 0 ? "\n" + WatchService.info : ""));
    }

    // ---------- Manual: browse + progress ----------
    private void showBrowse(final int position) {
        screen = BROWSE;
        setContentView(R.layout.screen_browse);
        String shown = dir.equals(root) ? "DCIM"
            : "DCIM" + dir.getAbsolutePath().substring(root.getAbsolutePath().length());
        ((TextView) findViewById(R.id.path)).setText(shown + "   (" + selected.size() + " selected)"
            + (!stock.bw && !diagnosticSelection ? "\nColor film needs color source JPEGs." : ""));
        browseEntries = PhotoBrowser.entries(dir);
        browseHasUp = !dir.equals(root);
        final ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(new ArrayAdapter<String>(this, R.layout.row, browseLabels()));
        list.setFocusable(true);
        list.setFocusableInTouchMode(true);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { activateBrowseItem(pos); }
        });
        browsePosition = Math.max(0, Math.min(position, Math.max(0, list.getCount() - 1)));
        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) { browsePosition = pos; }
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        Button next = (Button) findViewById(R.id.next);
        if (diagnosticSelection) next.setText("Test");
        Button back = (Button) findViewById(R.id.back);
        Button viewer = (Button) findViewById(R.id.view_photos);
        for (Button b : new Button[] { next, viewer, back }) {
            b.setFocusable(true);
            b.setFocusableInTouchMode(true);
        }
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { developSelectedPhotos(); }
        });
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        viewer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openViewer(); }
        });
        list.post(new Runnable() {
            public void run() {
                if (screen != BROWSE || findViewById(R.id.list) != list) return;
                list.requestFocus();
                if (list.getCount() > 0) list.setSelection(browsePosition);
            }
        });
    }

    private List<String> browseLabels() {
        List<String> labels = new ArrayList<String>();
        if (browseHasUp) labels.add("[ .. ]");
        for (File f : browseEntries) {
            if (f.isDirectory()) labels.add("[DIR] " + f.getName());
            else labels.add((selected.contains(f) ? "[x] " : "[ ] ") + f.getName());
        }
        return labels;
    }

    private void developSelectedPhotos() {
        if (selected.isEmpty()) {
            Toast.makeText(this, "Select at least one photo", Toast.LENGTH_SHORT).show();
        } else if (diagnosticSelection && decoderSelection && selected.size() != 1) {
            Toast.makeText(this, "Select exactly one photo for the decoder test", Toast.LENGTH_LONG).show();
        } else if (diagnosticSelection) {
            if (!showInterruptionIfPresent())
                startDiagnostic(new ArrayList<File>(selected), stock, settings, false, decoderSelection);
        } else {
            if (!manualStartPending) {
                manualStartPending = true;
                if (!WatchService.browsingQuiescent())
                    Toast.makeText(this, "Waiting for automatic processing to pause", Toast.LENGTH_SHORT).show();
                startManualWhenPaused.run();
            }
        }
    }

    /** Step within the focused column, wrapping at its ends. */
    private void browseStep(int d) {
        ListView list = (ListView) findViewById(R.id.list);
        if (list == null) return;
        if (!list.hasFocus()) { moveFocus(BROWSE_ACTIONS, d); return; }
        int count = list.getCount();
        if (count == 0) return;
        browsePosition = (Math.max(0, list.getSelectedItemPosition()) + d + count) % count;
        list.setSelection(browsePosition);
    }

    private void activateBrowseFocus() {
        ListView list = (ListView) findViewById(R.id.list);
        View focused = getCurrentFocus();
        if (focused instanceof Button) { focused.performClick(); return; }
        int p = list.getSelectedItemPosition();
        if (p >= 0 && p < list.getCount()) activateBrowseItem(p);
    }

    private void openViewer() {
        startActivity(new Intent(this, ViewerActivity.class));
    }

    private void activateBrowseItem(int position) {
        if (browseHasUp && position == 0) { dir = dir.getParentFile(); showBrowse(0); return; }
        int index = position - (browseHasUp ? 1 : 0);
        if (index < 0 || index >= browseEntries.size()) return;
        File f = browseEntries.get(index);
        if (f.isDirectory()) { dir = f; showBrowse(0); }
        else {
            if (selected.contains(f)) selected.remove(f); else selected.add(f);
            showBrowse(position);
        }
    }

    private void showProgress() {
        if (showInterruptionIfPresent()) return;
        manualIndex = 1;
        manualTotal = selected.size();
        manualPercent = 0;
        queue = new DevelopQueue(this, new ArrayList<File>(selected), getExternalCacheDir(),
            stock, settings, manualListener);
        showBusy();
        queue.start();
    }

    private void startDiagnostic(List<File> files, FilmStock selectedStock,
            DevelopSettings selectedSettings, boolean repeat) {
        startDiagnostic(files, selectedStock, selectedSettings, repeat, false);
    }

    private void startDiagnostic(List<File> files, FilmStock selectedStock,
            DevelopSettings selectedSettings, boolean repeat, boolean decoderOnly) {
        manualIndex = 0;
        manualTotal = decoderOnly ? 3 : files.size() * 2;
        manualPercent = 0;
        diagnosticQueue = new DiagnosticQueue(this, files, selectedStock, selectedSettings, repeat, decoderOnly, diagnosticListener);
        showBusy();
        diagnosticQueue.start();
    }

    private boolean showInterruptionIfPresent() {
        final android.content.SharedPreferences diagnostics = getSharedPreferences("processing-diagnostics", MODE_PRIVATE);
        final String previous = diagnostics.getString("active", "");
        if (previous.length() == 0) return false;
        activeDialog = new AlertDialog.Builder(this)
            .setTitle("Processing stopped for safety")
            .setMessage("An earlier attempt was interrupted. The cause is unknown. Please photograph this report before acknowledging it:\n\n"
                + previous + "\n\nAcknowledging stops watching without retrying. Pending photos remain; starting watching again may retry them.")
            .setPositiveButton("Acknowledge and stop", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    if (isBusy()) return;
                    if (!diagnostics.edit().putString("last", previous).remove("active").commit()) {
                        Toast.makeText(MainActivity.this, "Could not save interruption report", Toast.LENGTH_LONG).show();
                        return;
                    }
                    stopService(new Intent(MainActivity.this, WatchService.class));
                    showHome();
                }
            })
            .setNegativeButton("Keep stopped", null)
            .show();
        return true;
    }
}
