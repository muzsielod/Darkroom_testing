/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.List;

/** Manual mode: develops a chosen list of files. Callbacks run on the UI thread. */
public class DevelopQueue extends Thread {
    public interface Listener {
        void onProgress(int fileIndex, int fileCount, String fileName, String stage, int percent);
        void onFinished(boolean cancelled, int failures, String lastError);
    }

    private final List<File> files;
    private final Context context;
    private final File scratchDir;
    private final FilmStock stock;
    private final DevelopSettings settings;
    private Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private int progressIndex, progressPercent;
    private String progressName = "", progressStage = "";
    private boolean finished, finishedCancelled;
    private int finishedFailures;
    private String finishedError = "";
    private DiagnosticLog diagnosticLog;
    private boolean logFailed;

    private static final class LogFailure extends RuntimeException {
        LogFailure(Exception cause) { super(cause); }
    }

    private void trace(String message) {
        if (diagnosticLog == null) return;
        try {
            diagnosticLog.write(message);
        } catch (IOException e) {
            logFailed = true;
            throw new LogFailure(e);
        } catch (SecurityException e) {
            logFailed = true;
            throw new LogFailure(e);
        }
    }

    private String memory() {
        Runtime rt=Runtime.getRuntime();
        android.app.ActivityManager am=(android.app.ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return "java_bytes="+(rt.totalMemory()-rt.freeMemory())+" native_bytes="
            +android.os.Debug.getNativeHeapAllocatedSize()+" available_bytes="+info.availMem+" low="+info.lowMemory;
    }

    private String recordFailure(String message) {
        try {
            trace("FAIL " + message);
            return message;
        } catch (LogFailure e) {
            return message + "; diagnostic log failed: " + e.getCause();
        }
    }

    private void startDiagnosticLog(int photoCount) {
        if (!Prefs.diagnosticLogging(context) && photoCount<10) return;
        try {
            diagnosticLog = new DiagnosticLog(new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS"));
        } catch (IOException e) {
            throw new LogFailure(e);
        } catch (SecurityException e) {
            throw new LogFailure(e);
        }
        trace("BATCH BASELINE "+memory());
        trace("MANUAL START photos=" + photoCount + " film=" + stock.id
            + " resolution=" + (Prefs.fullRes(context) ? "full" : "half")
            + " imprint=" + Prefs.dateImprint(context) + " wake=partial-enabled");
        trace("SETTINGS contrast=" + settings.contrast + " saturation=" + settings.saturation
            + " detail=" + settings.detail + " grain=" + settings.grain + " halation=" + settings.halation
            + " highlightTone=" + settings.highlightTone + " shadowTone=" + settings.shadowTone
            + " highlightRolloff=" + settings.highlightRolloff);
    }

    final BatchEstimate estimate = new BatchEstimate();

    private void waitBetweenPhotos() throws InterruptedException {
        int delay = Prefs.batchDelayMs();
        estimate.delayUntil(SystemClock.elapsedRealtime()+delay);
        for (int elapsed = 0; elapsed < delay && !cancelled && !pausing; elapsed += 100) {
            Thread.sleep(100);
        }
    }

    public DevelopQueue(Context context, List<File> files, File scratchDir, FilmStock stock,
            DevelopSettings settings, Listener l) {
        this.context = context.getApplicationContext();
        this.files = files; this.scratchDir = scratchDir;
        this.stock = stock; this.settings = settings; this.listener = l;
    }

    private volatile boolean pausing;
    void pauseAfterPhoto() { pausing = true; }
    boolean isPausing() { return pausing; }

    public void cancel() { cancelled = true; }

    /** Called on the UI thread; retains progress and completion while no activity is visible. */
    public void setListener(Listener l) {
        listener = l;
        if (l == null) return;
        if (finished) l.onFinished(finishedCancelled, finishedFailures, finishedError);
        else l.onProgress(progressIndex, files.size(), progressName, progressStage, progressPercent);
    }

    public void clearListener(Listener l) {
        if (listener == l) listener = null;
    }

    private void reportProgress(final int index, final int count, final String name,
            final String stage, final int percent) {
        ui.post(new Runnable() { public void run() {
            progressIndex = index; progressName = name;
            progressStage = stage; progressPercent = percent;
            if (listener != null) listener.onProgress(index, count, name, stage, percent);
        } });
    }

    @Override public void run() {
        PowerManager.WakeLock wakeLock = null;
        SonyPowerGuard.Lease powerGuard = null;
        final int n = files.size();
        int failures = 0;
        String lastError = "";
        ManualCaptureMonitor monitor = null;
        try {
            startDiagnosticLog(n);
            trace("FINE_TRACE acquiring wake lock");
            PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Darkroom:manual-processing");
            wakeLock.acquire();
            trace("FINE_TRACE acquiring power guard");
            powerGuard = SonyPowerGuard.acquire(context, "manual batch");
            trace("POWER_GUARD requested: Sony automatic power-off suppression for manual batch");
            monitor = new ManualCaptureMonitor();
            trace("FINE_TRACE starting capture monitor");
            monitor.start();
            trace("FINE_TRACE waiting for capture quiet period");
            final ManualCaptureMonitor capture = monitor;
            int i = 0;
            batch: for (; i < n && !cancelled; i++) {
                if (i > 0) {
                    reportProgress(i,n,files.get(i).getName(),"Next photo",0);
                    waitBetweenPhotos();
                    if (cancelled) break;
                }
                final int idx = i;
                final File f = files.get(i);
                try {
                    while (!cancelled) {
                        long remaining;
                        while (!cancelled && !pausing && (remaining = capture.remaining()) > 0) {
                            estimate.waitingForCamera();
                            Thread.sleep(Math.min(remaining, 1000));
                        }
                        if (pausing) break batch;
                        if (cancelled) throw new InterruptedException("Cancelled");
                        final long generation = capture.readyGeneration();
                        if (generation < 0) continue;
                        try {
                            final long started = SystemClock.elapsedRealtime();
                            estimate.started();
                            trace("BEGIN item=" + (idx + 1) + "/" + n + " input=" + f.getAbsolutePath()
                                + " bytes=" + f.length());
                            synchronized (Pipeline.class) {
                                if (cancelled || capture.interrupted(generation)) {
                                    throw new InterruptedException("Processing paused");
                                }
                                trace("BEFORE item="+(idx+1)+" "+memory());
                                if (!CaptureFileState.complete(f)) throw new IOException("Incomplete JPEG: "+f.getName());
                                trace("FINE_TRACE checking memory");
                                MemoryGuard.check(context, f);
                                File output = Pipeline.unusedOutputFor(f);
                                trace("OUTPUT " + output.getAbsolutePath());
                                trace("FINE_TRACE starting development worker");
                                WorkerClient.process(context, f, output, scratchDir, stock, settings,
                                    new WorkerClient.LifecycleProgress() {
                                    public void onWorkerExit(int pid,long bytes) {
                                        trace("WORKER EXIT item="+(idx+1)+" pid="+pid+" worker_native_bytes="+bytes);
                                    }
                                    public void onProfile(String summary) {
                                        trace("PROFILE item=" + (idx + 1) + " " + summary);
                                    }
                                    private int milestone = -1;
                                    private String lastStage = "";
                                    public void onStage(final String stage, final int pct) {
                                        reportProgress(idx, n, f.getName(), stage, pct);
                                        int next = pct / 10;
                                        if (next != milestone || !stage.equals(lastStage)) {
                                            milestone = next; lastStage = stage;
                                            trace("STAGE input=" + f.getAbsolutePath() + " " + stage + " " + pct
                                                + "% elapsed_ms=" + (SystemClock.elapsedRealtime() - started));
                                        }
                                    }
                                    public boolean isCancelled() { return cancelled || capture.interrupted(generation); }
                                });
                                trace("AFTER item="+(idx+1)+" "+memory());
                                WatchService.manualPhotoCompleted(context, f);
                                estimate.completed(SystemClock.elapsedRealtime()-started);
                                trace("SUCCESS input=" + f.getAbsolutePath() + " output=" + output.getAbsolutePath()
                                    + " bytes=" + output.length() + " elapsed_ms=" + (SystemClock.elapsedRealtime() - started));
                            }
                            break;
                        } catch (InterruptedException e) {
                            trace("INTERRUPTED input=" + f.getAbsolutePath() + " " + e.toString());
                            if (cancelled || Thread.currentThread().isInterrupted()) throw e;
                            reportProgress(idx, n, f.getName(), "Waiting for camera", 0);
                        }
                    }
                } catch (final IOException e) {
                    failures++;
                    lastError = recordFailure(f.getAbsolutePath() + ": " + e.toString());
                    reportProgress(idx, n, f.getName(), "Error: " + e.getMessage(), 0);
                    if (logFailed || e instanceof Pipeline.MemoryException || e instanceof MemoryGuard.LimitException
                            || e instanceof WorkerClient.WorkerFailure) {
                        Log.w("Darkroom", "Manual processing stopped: " + e.getMessage());
                        WatchService.stopAfterManualSafetyFailure(e.toString());
                        break;
                    }
                }
            }
            if (pausing && i < n) {
                PendingPhotos journal = new PendingPhotos(context);
                try { journal.retain(files, i); }
                finally { journal.close(); }
            }
        } catch (InterruptedException e) {
            cancelled = true;
            try { trace("MANUAL STOPPED " + e.toString()); }
            catch (LogFailure logging) { failures++; lastError = "Diagnostic log failed: " + logging.getCause(); }
        }
        catch (LogFailure e) {
            failures++; lastError = "Diagnostic log failed; development stopped: " + e.getCause();
            Log.e("Darkroom", lastError, e);
            WatchService.stopAfterManualSafetyFailure(lastError);
        }
        catch (IOException e) { failures++; lastError = recordFailure("Manual development: " + e.toString()); }
        catch (RuntimeException e) {
            Log.e("Darkroom", "Manual development stopped unexpectedly", e);
            failures++; lastError = recordFailure("Unexpected application error: " + e.toString());
            WatchService.stopAfterManualSafetyFailure(lastError);
        } catch (OutOfMemoryError e) {
            failures++; lastError = recordFailure("Manual development ran out of memory: " + e.toString());
            WatchService.stopAfterManualSafetyFailure(lastError);
        }
        finally {
            if (monitor != null) monitor.stopMonitor();
            if (powerGuard != null) powerGuard.release();
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        }
        try {
            trace("BATCH FINAL "+memory());
            trace("MANUAL END cancelled=" + cancelled + " failures=" + failures
                + (lastError.length() > 0 ? " last_error=" + lastError : ""));
        } catch (LogFailure e) {
            failures++;
            lastError = "Diagnostic log failed: " + e.getCause()
                + (lastError.length() > 0 ? "; previous error: " + lastError : "");
        }
        final boolean c = cancelled;
        final int failed = failures;
        final String error = lastError;
        ui.post(new Runnable() { public void run() {
            finished = true; finishedCancelled = c; finishedFailures = failed; finishedError = error;
            if (!pausing) WatchService.resumeAfterBrowsing();
            if (listener != null) listener.onFinished(c, failed, error);
        } });
    }
}
