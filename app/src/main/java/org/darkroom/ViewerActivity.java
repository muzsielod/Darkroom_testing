/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Displays small previews without loading the full-resolution JPEG into memory. */
public class ViewerActivity extends Activity {
    private final Handler ui = new Handler();
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0,
        TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>());
    private final List<File> photos = new ArrayList<File>();
    private ImageView image;
    private TextView title, status;
    private Bitmap displayed;
    private int index;
    private volatile int generation;
    private volatile boolean closed;
    private String scanWarning = "";
    private final Runnable busyCheck = new Runnable() {
        public void run() {
            if (WatchService.running && WatchService.busy) finish();
            else ui.postDelayed(this, 250);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        ui.post(busyCheck);
    }

    @Override protected void onPause() {
        ui.removeCallbacks(busyCheck);
        super.onPause();
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.screen_viewer);
        image = (ImageView) findViewById(R.id.viewer_image);
        title = (TextView) findViewById(R.id.viewer_title);
        status = (TextView) findViewById(R.id.viewer_status);
        findViewById(R.id.viewer_prev).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { step(-1); }
        });
        findViewById(R.id.viewer_next).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { step(1); }
        });
        findViewById(R.id.viewer_delete).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmDeleteCurrentPhoto(); }
        });
        findViewById(R.id.viewer_back).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        image.setFocusable(true);
        image.setFocusableInTouchMode(true);
        image.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (title.getVisibility() == View.VISIBLE && displayed != null) chrome(false);
                else chrome(true);
            }
        });
        int[] controls = { R.id.viewer_prev, R.id.viewer_next, R.id.viewer_delete, R.id.viewer_back };
        for (int id : controls) {
            View control = findViewById(id);
            control.setFocusable(true);
            control.setFocusableInTouchMode(true);
        }
        image.requestFocus();
        scanPhotos();
    }

    private void scanPhotos() {
        status.setText("Looking for developed photos...");
        worker.execute(new Runnable() {
            public void run() {
                File root = new File(Environment.getExternalStorageDirectory(), "DCIM");
                final PhotoScan scan = scanDevelopedPhotos(root);
                if (closed) return;
                ui.post(new Runnable() {
                    public void run() {
                        if (closed) return;
                        photos.clear();
                        photos.addAll(scan.photos);
                        scanWarning = scan.failed ? " Some folders could not be read." : "";
                        if (photos.isEmpty()) {
                            updateViewerControls();
                            title.setText("Developed photos");
                            status.setText(scan.failed ? "Could not read all photo folders." :
                                "No developed photos found in DCIM.");
                        } else showPhoto();
                    }
                });
            }
        });
    }

    static final class PhotoScan {
        final List<File> photos = new ArrayList<File>();
        boolean failed;
    }

    static PhotoScan scanDevelopedPhotos(File root) {
        PhotoScan scan = new PhotoScan();
        File[] entries = root.listFiles();
        if (entries == null) {
            scan.failed = true;
            Log.w("Darkroom", "Viewer cannot read DCIM: " + root);
        } else {
            collect(entries, scan.photos);
            for (File entry : entries) {
                if (!entry.isDirectory()) continue;
                File[] children = entry.listFiles();
                if (children == null) {
                    scan.failed = true;
                    Log.w("Darkroom", "Viewer cannot read folder: " + entry);
                } else {
                    collect(children, scan.photos);
                }
            }
        }
        Collections.sort(scan.photos, new Comparator<File>() {
            public int compare(File a, File b) {
                long first = a.lastModified(), second = b.lastModified();
                if (first != second) return first > second ? -1 : 1;
                return a.getAbsolutePath().compareToIgnoreCase(b.getAbsolutePath());
            }
        });
        return scan;
    }

    private static void collect(File[] entries, List<File> result) {
        for (File f : entries) {
            String name = f.getName().toLowerCase(Locale.US);
            if (f.isFile() && name.startsWith("drk") && Pipeline.hasJpegExtension(name)) result.add(f);
        }
    }

    private void step(int direction) {
        if (photos.isEmpty()) return;
        index = (index + direction + photos.size()) % photos.size();
        showPhoto();
    }

    private void showPhoto() {
        updateViewerControls();
        final File file = photos.get(index);
        final int request = ++generation;
        worker.getQueue().clear();
        clearImage();
        title.setText((index + 1) + " / " + photos.size() + "  " + file.getName()
            + "  (" + file.getParentFile().getName() + ")");
        status.setText("Loading..." + scanWarning);
        worker.execute(new Runnable() {
            public void run() {
                Bitmap result = null;
                String error = null;
                try {
                    if (!hasEndMarker(file)) {
                        error = "Photo is incomplete or still being written.";
                    } else {
                        BitmapFactory.Options bounds = new BitmapFactory.Options();
                        bounds.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                            error = "Cannot read this photo.";
                        } else {
                            BitmapFactory.Options options = new BitmapFactory.Options();
                            options.inSampleSize = previewSampleSize(bounds.outWidth, bounds.outHeight);
                            options.inPreferredConfig = Bitmap.Config.RGB_565;
                            result = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
                            if (result == null) error = "Cannot decode this photo.";
                        }
                    }
                } catch (IOException e) {
                    Log.w("Darkroom", "Cannot read photo " + file, e);
                    error = "Cannot read photo: " + e.getMessage();
                } catch (RuntimeException e) {
                    Log.w("Darkroom", "Cannot decode photo " + file, e);
                    error = "Cannot decode this photo.";
                } catch (OutOfMemoryError e) {
                    Log.e("Darkroom", "Not enough memory for photo preview", e);
                    error = "Not enough memory for this preview.";
                }
                final Bitmap bitmap = result;
                final String message = error;
                if (closed || generation != request) {
                    if (bitmap != null) bitmap.recycle();
                    return;
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (closed || generation != request) {
                            if (bitmap != null) bitmap.recycle();
                            return;
                        }
                        displayed = bitmap;
                        image.setImageBitmap(bitmap);
                        if (bitmap == null || scanWarning.length() > 0) chrome(true);
                        status.setText((message == null ? "Wheel  Previous / next     DOWN  Tools     DELETE  Back" : message)
                            + scanWarning);
                    }
                });
            }
        });
    }

    static int previewSampleSize(int width, int height) {
        int sample = 1;
        while (width / sample > 1280 || height / sample > 1280) sample *= 2;
        return sample;
    }

    private static boolean hasEndMarker(File file) throws IOException {
        RandomAccessFile input = new RandomAccessFile(file, "r");
        try {
            if (input.length() < 2) return false;
            input.seek(input.length() - 2);
            return input.readUnsignedByte() == 0xff && input.readUnsignedByte() == 0xd9;
        } finally {
            input.close();
        }
    }

    private static final int[] VIEWER_CONTROL_IDS = {
        R.id.viewer_prev, R.id.viewer_next, R.id.viewer_delete, R.id.viewer_back
    };

    private void chrome(boolean show) {
        int visibility = show ? View.VISIBLE : View.GONE;
        title.setVisibility(visibility);
        status.setVisibility(visibility);
        findViewById(R.id.viewer_tools).setVisibility(visibility);
        image.requestFocus();
    }

    private boolean hasViewerControlFocus() {
        for (int id : VIEWER_CONTROL_IDS) {
            View control = findViewById(id);
            if (control != null && control.hasFocus()) return true;
        }
        return false;
    }

    private void focusFirstViewerControl() {
        for (int id : VIEWER_CONTROL_IDS) {
            View control = findViewById(id);
            if (control != null && control.isEnabled() && control.getVisibility() == View.VISIBLE) {
                control.requestFocus();
                return;
            }
        }
        image.requestFocus();
    }

    private void moveViewerControlFocus(int direction) {
        int current = -1;
        for (int i = 0; i < VIEWER_CONTROL_IDS.length; i++) {
            View control = findViewById(VIEWER_CONTROL_IDS[i]);
            if (control != null && control.hasFocus()) { current = i; break; }
        }
        if (current < 0) {
            focusFirstViewerControl();
            return;
        }
        for (int i = current + direction; i >= 0 && i < VIEWER_CONTROL_IDS.length; i += direction) {
            View candidate = findViewById(VIEWER_CONTROL_IDS[i]);
            if (candidate != null && candidate.isEnabled() && candidate.getVisibility() == View.VISIBLE) {
                candidate.requestFocus();
                return;
            }
        }
    }

    private void updateViewerControls() {
        boolean hasPhotos = !photos.isEmpty();
        View previous = findViewById(R.id.viewer_prev);
        View next = findViewById(R.id.viewer_next);
        View delete = findViewById(R.id.viewer_delete);
        if (previous != null) previous.setEnabled(hasPhotos);
        if (next != null) next.setEnabled(hasPhotos);
        if (delete != null) delete.setEnabled(hasPhotos);
        if (!hasPhotos && (previous.hasFocus() || next.hasFocus() || delete.hasFocus())) {
            findViewById(R.id.viewer_back).requestFocus();
        }
    }

    private boolean isDevelopedPhoto(File file) {
        if (file == null || !file.isFile()) return false;
        String name = file.getName().toLowerCase(Locale.US);
        return name.startsWith("drk") && Pipeline.hasJpegExtension(name);
    }

    private void confirmDeleteCurrentPhoto() {
        if (photos.isEmpty() || index < 0 || index >= photos.size()) return;
        final File target = photos.get(index);
        if (!isDevelopedPhoto(target)) {
            status.setText("Only developed DRK JPEGs can be deleted from this viewer.");
            return;
        }
        final AlertDialog dialog = new AlertDialog.Builder(this).setOnKeyListener(new DialogKeys(ViewerActivity.this))
            .setTitle("Delete developed photo?")
            .setMessage("Delete " + target.getName() + "?\n\nThe original camera JPEG is not affected.")
            .setPositiveButton("Yes", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    deleteDevelopedPhoto(target);
                }
            })
            .setNegativeButton("No", null)
            .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                View no = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (no != null) {
                    no.setFocusable(true);
                    no.setFocusableInTouchMode(true);
                    no.requestFocus();
                }
            }
        });
        dialog.show();
    }

    private void deleteDevelopedPhoto(final File target) {
        if (!photos.contains(target) || !isDevelopedPhoto(target)) {
            status.setText("The developed photo is no longer available.");
            updateViewerControls();
            return;
        }
        status.setText("Deleting " + target.getName() + "...");
        View delete = findViewById(R.id.viewer_delete);
        if (delete != null) delete.setEnabled(false);
        generation++;
        worker.getQueue().clear();
        worker.execute(new Runnable() {
            public void run() {
                final boolean deleted;
                try {
                    deleted = target.delete() || !target.exists();
                } catch (SecurityException e) {
                    Log.w("Darkroom", "Cannot delete developed photo " + target, e);
                    ui.post(new Runnable() {
                        public void run() {
                            if (!closed) {
                                if (displayed == null && !photos.isEmpty()) showPhoto();
                                status.setText("Cannot delete this photo. Check storage permissions.");
                                updateViewerControls();
                            }
                        }
                    });
                    return;
                }
                if (closed) return;
                ui.post(new Runnable() {
                    public void run() {
                        if (closed) return;
                        if (!deleted) {
                            if (displayed == null && !photos.isEmpty()) showPhoto();
                            status.setText("Could not delete " + target.getName() + ".");
                            updateViewerControls();
                            return;
                        }
                        photos.remove(target);
                        if (photos.isEmpty()) {
                            index = 0;
                            clearImage();
                            title.setText("Developed photos");
                            status.setText("No developed photos found in DCIM." + scanWarning);
                            updateViewerControls();
                            findViewById(R.id.viewer_back).requestFocus();
                        } else {
                            if (index >= photos.size()) index = photos.size() - 1;
                            showPhoto();
                        }
                    }
                });
            }
        });
    }

    private void clearImage() {
        image.setImageDrawable(null);
        if (displayed != null) {
            displayed.recycle();
            displayed = null;
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode(), scan = event.getScanCode();
        if (CameraKeys.isShutter(key, scan)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) moveTaskToBack(true);
            return true;
        }
        int effectiveKey = CameraKeys.effective(key, scan);
        if (CameraKeys.isBack(effectiveKey)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) finish();
            return true;
        }

        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean initialPress = down && event.getRepeatCount() == 0;
        if (effectiveKey == KeyEvent.KEYCODE_DPAD_DOWN || effectiveKey == KeyEvent.KEYCODE_PAGE_DOWN) {
            if (initialPress && !hasViewerControlFocus()) {
                chrome(true);
                focusFirstViewerControl();
            }
            return true;
        }
        if (effectiveKey == KeyEvent.KEYCODE_DPAD_UP || effectiveKey == KeyEvent.KEYCODE_PAGE_UP) {
            if (initialPress && displayed != null) chrome(false);
            return true;
        }
        if (CameraKeys.isSelect(effectiveKey)) {
            if (initialPress) {
                View focused = getCurrentFocus();
                if (focused != null && focused.isEnabled()) focused.performClick();
            }
            return true;
        }

        int direction = CameraKeys.direction(effectiveKey);
        if (direction != 0) {
            if (initialPress) {
                if (hasViewerControlFocus()) moveViewerControlFocus(direction);
                else step(direction);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean onTrackballEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_MOVE) {
            float delta = Math.abs(event.getY()) > Math.abs(event.getX()) ? event.getY() : event.getX();
            if (Math.abs(delta) > 0.2f) {
                int direction = delta > 0 ? 1 : -1;
                if (hasViewerControlFocus()) moveViewerControlFocus(direction);
                else step(direction);
                return true;
            }
        }
        return super.onTrackballEvent(event);
    }

    @Override protected void onDestroy() {
        closed = true;
        generation++;
        worker.shutdownNow();
        clearImage();
        super.onDestroy();
    }
}
