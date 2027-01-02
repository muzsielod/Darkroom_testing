/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.app.Service;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Watches DCIM (and its sub-folders, e.g. 100MSDCF) for NEW JPEG files, then develops them
 * one at a time into DRKxxxxx.JPG in the same folder. Uses polling (robust on SD cards).
 */
public class WatchService extends Service {
    // Simple shared state for the UI (read once a second)
    static boolean starting; // main thread only
    private static boolean pauseOnStart;
    static volatile boolean storageBlocked;
    public static volatile boolean running;
    public static volatile boolean recoveryBlocked;
    public static volatile String status = "";
    public static volatile String last = "";
    public static volatile String lastError = "";
    public static volatile String info = "";
    public static volatile String diagnostic = "";
    public static volatile String styleWarning = "";
    public static volatile int done, percent, pendingCount;
    static final BatchEstimate estimate = new BatchEstimate();
    public static volatile int busyIndex, busyTotal;
    public static volatile boolean busy;
    private static volatile WatchService active;

    private static final long POLL_MS = 3000;
    private static final long DCIM_WARNING_DELAY_MS = 30000;
    private static final long CAPTURE_QUIET_MS = 15000;
    private static final long RETRY_DELAY_MS = 10000;
    private static final int MAX_ATTEMPTS = 3;
    private final Handler h = new Handler();
    private final BlockingQueue<File> queue = new LinkedBlockingQueue<File>();
    private final Set<String> seen = new HashSet<String>();
    private final Set<String> pending = new HashSet<String>();
    private final Set<String> queued = new HashSet<String>();
    private final Set<String> unreadableFolders = new HashSet<String>();
    private final Map<String, Long> sizes = new HashMap<String, Long>();
    private final Map<String, Long> modified = new HashMap<String, Long>();
    private final Object wakeGuard = new Object();
    private final Object styleGuard = new Object();
    private long styleRevision;
    private final CaptureQuietPeriod quiet = new CaptureQuietPeriod(CAPTURE_QUIET_MS, SystemClock.elapsedRealtime());
    private final WatchPause browsePause = new WatchPause();
    private PowerManager.WakeLock wakeLock;
    private int outstanding;
    private long dcimUnreadableSince = -1;
    private volatile boolean stop;
    private Thread worker;
    private Thread styleMonitor;
    private PendingPhotos journal;
    private volatile DiagnosticLog watchLog;


    private Thread scanner;
    private volatile boolean leaving;
    private final Map<String,CaptureFileState> captures = new HashMap<String,CaptureFileState>();

    private void startScanner() {
        scanner = new Thread(new Runnable() {
            public void run() {
                try {
                    scan(true);
                    if (!stop && !leaving && !busy) status="Waiting for new photos";
                    if (!stop && !leaving) trace("WATCH READY film=" + Prefs.stock(WatchService.this).id
                        + " baseline=" + seen.size() + " pending=" + pendingCount);
                    while (!stop && !leaving) {
                        Thread.sleep(POLL_MS);
                        if (!stop && !leaving) scan(false);
                    }
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                } catch (RuntimeException failure) {
                    if (!stop && !leaving) {
                        Log.e("Darkroom","Photo scan failed",failure);
                        lastError="Photo scan failed: "+failure.getMessage();
                        trace("FAIL SCAN "+failure);
                        stop=true;
                        stopSelf();
                    }
                }
            }
        }, "darkroom-sd-scan");
        scanner.start();
    }

    private void stopScanner() {
        if (scanner!=null) scanner.interrupt();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        starting = false;
        if (running) return START_STICKY;
        if (pauseOnStart) {
            pauseOnStart = false;
            if (Build.VERSION.SDK_INT >= 26) ForegroundHelper.start(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        SonyPowerGuard.restoreNormalIfIdle(this);
        running = true; stop = false; done = 0; percent = 0; last = ""; lastError = ""; info = "";
        active = this;
        styleWarning = "";
        busy = false; busyIndex = 0; busyTotal = 0;
        SharedPreferences diagnostics = getSharedPreferences("processing-diagnostics", MODE_PRIVATE);
        diagnostic = diagnostics.getString("active", "");
        recoveryBlocked = diagnostic.length() > 0;
        if (Build.VERSION.SDK_INT >= 26) ForegroundHelper.start(this);
        if (recoveryBlocked) {
            diagnostic = "Previous attempt interrupted (cause unknown): " + diagnostic;
            status = "Safety stop: no photos will be developed. Review and acknowledge the interruption.";
            return START_NOT_STICKY;
        }
        if (!startDiagnosticLog()) return START_NOT_STICKY;
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Darkroom:watch-processing");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire();
        status = "Waiting for new photos";
        try {
            journal = new PendingPhotos(this);
            pending.addAll(journal.all());
            pendingCount = pending.size();
        } catch (RuntimeException e) {
            Log.e("Darkroom", "Cannot read pending photo journal", e);
            lastError = "Cannot read pending photo journal: " + e.getMessage();
            trace("FAIL " + lastError + " " + e.toString());
            stopSelf();
            return START_NOT_STICKY;
        }
        status = "Scanning camera storage...";
        startScanner();
        startStyleMonitor();
        worker = new Thread(new Runnable() { public void run() { work(); } });
        worker.start();
        return START_STICKY;
    }

    private boolean startDiagnosticLog() {
        if (!Prefs.diagnosticLogging(this)) return true;
        try {
            watchLog = new DiagnosticLog(new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS"));
            info = "Diagnostic log: " + watchLog.file().getAbsolutePath();
            return trace("WATCH START wake=partial-enabled; " + memorySnapshot() + "; " + batterySnapshot());
        } catch (IOException e) {
            lastError = "Cannot create diagnostic log: " + e.getMessage();
            Log.e("Darkroom", lastError, e);
            stop = true;
            stopSelf();
            return false;
        } catch (SecurityException e) {
            lastError = "Cannot create diagnostic log: " + e.toString();
            Log.e("Darkroom", lastError, e);
            stop = true;
            stopSelf();
            return false;
        }
    }

    private void startStyleMonitor() {
        styleWarning = (Prefs.stock(this).bw && !Prefs.stock(this).spectral) ? "" : "Checking camera Creative Style...";
        styleMonitor = new Thread(new Runnable() {
            public void run() {
                while (!stop && !Thread.currentThread().isInterrupted()) {
                    final long revision;
                    synchronized (styleGuard) { revision = styleRevision; }
                    final FilmStock stock = Prefs.stock(WatchService.this);
                    postStyleWarning(revision, readStyleWarning(stock));
                    try {
                        synchronized (styleGuard) {
                            if (revision == styleRevision) styleGuard.wait(30000);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }

                }
            }
        }, "darkroom-style-check");
        styleMonitor.setDaemon(true);
        styleMonitor.start();
    }

    private String readStyleWarning(FilmStock stock) {
        int style = CameraStyle.UNKNOWN;
        try {
            if (!stock.bw || stock.spectral) style = CameraStyle.read(CameraStore.open());
        } catch (CameraStore.Failure e) {
            Log.w("Darkroom", "Creative Style check failed: " + e.getMessage());
        } catch (RuntimeException e) {
            Log.w("Darkroom", "Creative Style check failed", e);
        } catch (LinkageError e) {
            Log.w("Darkroom", "Creative Style check failed", e);
        }
        return CameraStyle.warning(stock.bw && !stock.spectral, style);
    }

    private void postStyleWarning(final long revision, final String warning) {
        h.post(new Runnable() {
            public void run() {
                synchronized (styleGuard) {
                    if (stop || revision != styleRevision) return;
                }
                boolean changed = !warning.equals(styleWarning);
                styleWarning = warning;
                if (changed && warning.length() > 0)
                    Toast.makeText(WatchService.this, warning, Toast.LENGTH_LONG).show();
            }
        });
    }

    // Called on the main thread. Stop polling now, let the current attempt commit.
    static void leaveDevelopment() {
        WatchService service = active;
        if (starting) pauseOnStart = true;
        if (service == null || service.leaving) return;
        service.leaving = true;
        service.stopScanner();
        service.finishPause.run();
    }

    private final Runnable finishPause = new Runnable() {
        public void run() {
            if (stop || active != WatchService.this) return;
            if (browsePause.pauseIfIdle()) {
                stop = true;
                stopSelf();
            } else h.postDelayed(this, 100);
        }
    };

    static void pauseForBrowsing() {
        WatchService service = active;
        if (service != null && running && !service.stop) service.browsePause.pause();
    }

    static void resumeAfterBrowsing() {
        WatchService service = active;
        if (service != null && !service.leaving) service.browsePause.resume();
    }

    static boolean pausedForBrowsing() {
        WatchService service = active;
        return service != null && service.browsePause.isPaused();
    }

    static boolean browsingQuiescent() {
        WatchService service = active;
        return service == null || service.browsePause.isQuiescent();
    }

    static void stopAfterManualSafetyFailure(String message) {
        WatchService service = active;
        if (service == null || service.stop) return;
        lastError = "Watching stopped after manual development: " + message;
        service.stop = true;
        service.stopSelf();
    }

    static void manualPhotoCompleted(Context context, File file) {
        WatchService service = active;
        if (service != null) {
            synchronized (service.wakeGuard) {
                if (!service.stop && service.journal != null) {
                    String path = file.getAbsolutePath();
                    if (service.pending.contains(path)) {
                        service.journal.remove(path);
                        service.pending.remove(path);
                    }
                    service.seen.add(path);
                    service.sizes.remove(path);
                    service.modified.remove(path);
                    pendingCount = service.pending.size();
                    return;
                }
            }
        }
        PendingPhotos journal = new PendingPhotos(context);
        try { journal.remove(file.getAbsolutePath()); }
        finally { journal.close(); }
    }

    private List<File> dirs() {
        File dcim = new File(Environment.getExternalStorageDirectory(), "DCIM");
        return PhotoFolders.immediate(dcim);
    }

    private boolean wanted(String name) {
        String n = name.toLowerCase();
        if (Pipeline.isOutputName(n)) return false;
        return Pipeline.hasJpegExtension(n);
    }

    private static final class ScanState {
        final Set<String> unreadable = new HashSet<String>();
        final Set<String> observed = new HashSet<String>();
        boolean writing;
        int deferred;
    }

    private void scan(boolean baseline) {
        List<File> directories = dirs();
        ScanState state = new ScanState();
        for (File directory : directories) {
            File[] files = directory.listFiles();
            if (files == null) {
                String path = directory.getAbsolutePath();
                state.unreadable.add(path);

                if (!unreadableFolders.contains(path)) {
                    Log.w("Darkroom", "Cannot read photo folder: " + path);
                    trace("WARNING Cannot read photo folder: " + path);
                }
                continue;
            }
            for (File file : files) if (!scanFile(file, baseline, state)) return;
        }
        synchronized (wakeGuard) {
            if (stop || leaving) return;
            captures.keySet().retainAll(state.observed);
            sizes.keySet().retainAll(state.observed);
            modified.keySet().retainAll(state.observed);
            releaseIfIdle();
            unreadableFolders.clear();
        unreadableFolders.addAll(state.unreadable);

        storageBlocked = !state.unreadable.isEmpty();
        quiet.scanFinished(state.writing || !state.unreadable.isEmpty(), SystemClock.elapsedRealtime());
        updateStorageWarning(state.unreadable.contains(directories.get(0).getAbsolutePath()));
            if (state.deferred>0 && !storageBlocked) info=state.deferred+" incomplete JPEG(s) waiting for changes";
        }
    }

    private boolean scanFile(File file, boolean baseline, ScanState state) {
        if (!file.isFile() || !wanted(file.getName())) return true;
        String path = file.getAbsolutePath();
        synchronized (wakeGuard) {
            if (stop || leaving || (seen.contains(path) && !pending.contains(path))) return true;
            if (baseline && !pending.contains(path)) {
                seen.add(path);
                return true;
            }
            if (!pending.contains(path)) {
                quiet.activity(SystemClock.elapsedRealtime());
                try {
                    journal.add(path);
                    pending.add(path);
                    pendingCount = pending.size();
                    if (!trace("DETECTED " + path + " bytes=" + file.length()
                            + " pending=" + pendingCount)) return false;
                } catch (RuntimeException e) {
    
                    Log.e("Darkroom", "Cannot save pending photo " + path, e);
                    lastError = "Cannot save pending photo " + file.getName() + ": " + e.getMessage();
                    trace("FAIL Cannot save pending photo " + path + " " + e.toString());
                    quiet.scanFinished(true,SystemClock.elapsedRealtime());
                    stop=true;
                    stopSelf();
                    return false;
                }
            }
        }
        long length = file.length(), stamp=file.lastModified(), now=SystemClock.elapsedRealtime();
        state.observed.add(path);
        CaptureFileState capture=captures.get(path);
        if (capture==null) { capture=new CaptureFileState(); captures.put(path,capture); }
        boolean changed=capture.observe(length,stamp,now);
        if (changed) quiet.activity(now);
        boolean alreadyQueued;
        synchronized (wakeGuard) { alreadyQueued=queued.contains(path); }
        if (!changed && (!alreadyQueued || capture.needsCheck()))
            capture.checked(CaptureFileState.complete(file));
        if (changed || capture.writing(now)) state.writing=true;
        if (!capture.ready() && !capture.writing(now)) {
            state.deferred++;
            if (capture.newlyDeferred(now)) trace("DEFER INCOMPLETE "+path+" bytes="+length);
        }
        synchronized (wakeGuard) {
            if (stop || leaving || !pending.contains(path)) return true;
            if (!wakeLock.isHeld()) wakeLock.acquire();
            sizes.put(path,Long.valueOf(length));
            modified.put(path,Long.valueOf(stamp));
            if (capture.ready() && !changed && !queued.contains(path)) {
                seen.add(path);
                queued.add(path);
                if (outstanding == 0) { estimate.reset(); busyIndex = 1; busyTotal = 0; percent = 0; }
                outstanding++;
                busyTotal++;
                busy = true;
                queue.add(file);
            }
        }
        return true;
    }

    private void updateStorageWarning(boolean dcimUnreadable) {
        if (dcimUnreadable) {
            long now = SystemClock.elapsedRealtime();
            if (dcimUnreadableSince < 0) dcimUnreadableSince = now;
            info = now - dcimUnreadableSince >= DCIM_WARNING_DELAY_MS
                ? "Waiting for camera storage: DCIM has been unavailable for 30 seconds." : "";
        } else {
            dcimUnreadableSince = -1;
            info = "";
        }
    }

    private void work() {
        long nextPhotoAt = 0;
        try {
            while (!stop) {
                final File f = queue.take();
                if (!isPending(f)) {
                    finishQueuedPhoto();
                    continue;
                }
                if (watchLog != null && !trace("QUEUED " + f.getAbsolutePath() + " bytes=" + f.length()
                        + " pending=" + pendingCount + "; " + memorySnapshot())) break;
                long wait = nextPhotoAt - SystemClock.elapsedRealtime();
                if (wait > 0) {
                    estimate.delayUntil(nextPhotoAt);

                    while (wait > 0 && isPending(f)) {
                        status = "Next photo in " + ((wait + 999)/1000) + "s   " + f.getName();
                        Thread.sleep(Math.min(wait, 250));
                        wait = nextPhotoAt - SystemClock.elapsedRealtime();
                    }
                }
                if (!isPending(f)) {
                    finishQueuedPhoto();
                    continue;
                }
                status = "Developing...";
                percent = 0;
                try {
                    final FilmStock jobStock = Prefs.stock(this);
                    final DevelopSettings jobSettings = journal.settings(f.getAbsolutePath());
                    if (jobSettings == null) continue;
                    if (watchLog != null && !trace("SETTINGS film=" + jobStock.id
                            + " resolution=" + (jobSettings.queuedFull ? "full" : "half")
                            + " contrast=" + jobSettings.contrast + " saturation=" + jobSettings.saturation
                            + " detail=" + jobSettings.detail + " grain=" + jobSettings.grain
                            + " halation=" + jobSettings.halation + " highlightTone=" + jobSettings.highlightTone
                            + " shadowTone=" + jobSettings.shadowTone + " highlightRolloff=" + jobSettings.highlightRolloff
                            + " imprint=" + jobSettings.queuedImprint)) break;
                    developQueuedPhoto(f, jobStock, jobSettings);
                } catch (RuntimeException e) {
                    Log.e("Darkroom", "Failed to develop " + f.getName(), e);
                    if (watchLog != null)
                        trace("FAIL " + f.getAbsolutePath() + " " + e.toString() + "; " + memorySnapshot());
                    lastError = "Error on " + f.getName() + ": " + e.toString();
                    updateFailure("Unexpected application error: " + e.getClass().getSimpleName());
                    stop = true;
                    stopSelf();
                } finally {
                    nextPhotoAt = SystemClock.elapsedRealtime() + Prefs.batchDelayMs();
                    finishQueuedPhoto();
                }
                percent = 0;
                status = "Waiting for new photos";
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            finishWorker();
        }
    }

    private boolean isPending(File file) {
        synchronized (wakeGuard) {
            return pending.contains(file.getAbsolutePath());
        }
    }

    private void developQueuedPhoto(File file, FilmStock stock, DevelopSettings settings)
            throws InterruptedException {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS;) {
            final long pauseGeneration = browsePause.awaitReady();
            if (!isPending(file)) break;
            waitForCaptureQuiet(file, pauseGeneration);
            if (!isPending(file) || browsePause.interrupted(pauseGeneration)) continue;
            final long generation = quiet.readyGeneration(SystemClock.elapsedRealtime());
            if (generation < 0) continue;
            if (!CaptureFileState.complete(file)) {
                synchronized (wakeGuard) { queued.remove(file.getAbsolutePath()); }
                trace("DEFER before processing "+file.getAbsolutePath());
                break;
            }
            if (!browsePause.startAttempt(pauseGeneration)) continue;
            boolean clearDiagnostic = false;
            try {
                estimate.started();
                long attemptStart=SystemClock.elapsedRealtime();
                File output = developAttempt(file, stock, settings, generation, pauseGeneration, attempt);
                markPhotoComplete(file);
                estimate.completed(SystemClock.elapsedRealtime()-attemptStart);
                done++;
                last = output.getName();
                if (watchLog != null)
                    trace("SUCCESS " + file.getAbsolutePath() + " output=" + output.getAbsolutePath()
                        + " bytes=" + output.length() + " pending=" + pendingCount + "; " + memorySnapshot());
                clearDiagnostic = true;
                break;
            } catch (InterruptedException e) {
                trace("INTERRUPTED " + file.getAbsolutePath() + " " + e.getMessage());
                clearDiagnostic = true;
                if (stop || Thread.currentThread().isInterrupted()) throw e;
                percent = 0;
                status = browsePause.interrupted(pauseGeneration)
                    ? "Waiting for file selection" : "Capture detected - waiting to restart " + file.getName();
            } catch (IOException e) {
                Log.w("Darkroom", "Attempt " + attempt + " failed for " + file.getName(), e);
                if (watchLog != null)
                    trace("FAIL " + file.getAbsolutePath() + " attempt=" + attempt + " " + e.toString()
                        + "; " + memorySnapshot());
                WatchRetryPolicy.Decision decision = WatchRetryPolicy.decide(stop, e, attempt, MAX_ATTEMPTS);
                if (decision == WatchRetryPolicy.Decision.STOPPED) break;
                if (decision == WatchRetryPolicy.Decision.WORKER_FAILURE) {
                    updateFailure(e.getMessage());
                    lastError = "Worker stopped; pending photos retained: " + e.getMessage();
                    stop = true;
                    stopSelf();
                    break;
                }
                if (decision == WatchRetryPolicy.Decision.MEMORY_PREFLIGHT
                        || decision == WatchRetryPolicy.Decision.MEMORY_PROCESSING) {
                    if (decision == WatchRetryPolicy.Decision.MEMORY_PREFLIGHT) clearDiagnostic = true;
                    else updateFailure("Not enough memory during development");
                    lastError = decision == WatchRetryPolicy.Decision.MEMORY_PREFLIGHT
                        ? e.getMessage() : "Not enough memory; watching stopped for safety";
                    stop = true;
                    stopSelf();
                    break;
                }
                clearDiagnostic = true;
                if (decision == WatchRetryPolicy.Decision.EXHAUSTED) {
                    lastError = "Error on " + file.getName() + ": " + e.getMessage();
                    break;
                }
                status = "Waiting to retry " + file.getName() + ": " + e.getMessage();
                attempt++;
                clearAttempt();
                Thread.sleep(RETRY_DELAY_MS);
            } finally {
                try {
                    if (clearDiagnostic) clearAttempt();
                } finally {
                    browsePause.finishAttempt();
                }
            }
        }
    }

    private void finishQueuedPhoto() {
        synchronized (wakeGuard) {
            outstanding--;
            if (outstanding == 0) busy = false;
            else { busyIndex++; percent = 0; }
            releaseIfIdle();
        }
    }

    private void finishWorker() {
        synchronized (wakeGuard) {
            if (!stop) {
                Log.e("Darkroom", "Photo processing worker stopped unexpectedly");
                trace("FAIL Photo processing worker stopped unexpectedly");
                info = "Photo processing stopped unexpectedly.";
                stop = true;
                stopScanner();
                stopSelf();
            }
            queue.clear();
            sizes.clear();
            modified.clear();
            outstanding = 0;
            if (active == null || active == this) busy = false;
            releaseIfIdle();
            if (journal != null) journal.close();
        }
    }

    private void waitForCaptureQuiet(File file, long pauseGeneration) throws InterruptedException {
        long remaining;
        while ((remaining = quiet.remaining(SystemClock.elapsedRealtime())) > 0) {
            if (stop) throw new InterruptedException("Watching stopped");
            if (!isPending(file) || browsePause.interrupted(pauseGeneration)) return;
            estimate.waitingForCamera();
            status = storageBlocked ? "Waiting for readable camera folders"
                : "Camera quiet time   " + ((remaining + 999)/1000) + "s   " + file.getName();
            Thread.sleep(Math.min(remaining, 1000));
        }
    }

    private File developAttempt(File file, FilmStock stock, DevelopSettings settings,
            long generation, long pauseGeneration, int attempt) throws IOException, InterruptedException {
        SonyPowerGuard.Lease powerGuard = SonyPowerGuard.acquire(this, "watched photo " + file.getName());
        try {
            if (watchLog != null && !trace("POWER_GUARD requested: Sony automatic power-off suppression for "
                    + file.getName()))
                throw new InterruptedException("Diagnostic log failed");
            synchronized (Pipeline.class) {
                if (stop || quiet.interrupted(generation) || browsePause.interrupted(pauseGeneration))
                    throw new InterruptedException("Processing paused");
                MemoryGuard.check(this, file);
                File output = Pipeline.unusedOutputFor(file);
                String details = recordAttempt(file, stock, settings);
                if (watchLog != null && !trace("BEGIN " + details + " attempt=" + attempt
                        + " output=" + output.getAbsolutePath() + "; " + memorySnapshot()))
                    throw new InterruptedException("Diagnostic log failed");
                WorkerClient.process(this, file, output, getExternalCacheDir(),
                    stock, settings, watchProgress(file, details, generation, pauseGeneration));
                return output;
            }
        } finally {
            powerGuard.release();
        }
    }

    private Pipeline.Progress watchProgress(final File file, final String details, final long generation,
            final long pauseGeneration) {
        return new WorkerClient.LifecycleProgress() {
            public void onWorkerExit(int pid,long bytes) {
                if (watchLog!=null) trace("WORKER EXIT "+details+" pid="+pid+" worker_native_bytes="+bytes);
            }
            public void onProfile(String summary) {
                if (watchLog != null) trace("PROFILE " + details + " " + summary);
            }
            private int lastMilestone = -1;

            public void onStage(String stage, int pct) {
                status = "Developing...";
                percent = pct;
                int milestone = pct / 10;
                if (milestone != lastMilestone) {
                    lastMilestone = milestone;
                    updateAttempt(details, stage, pct);
                    if (watchLog != null)
                        trace("STAGE " + details + " " + stage + " " + pct
                            + "%; " + memorySnapshot() + "; " + batterySnapshot());
                }
            }

            public boolean isCancelled() {
                return stop || quiet.interrupted(generation) || browsePause.interrupted(pauseGeneration);
            }
        };
    }

    private void markPhotoComplete(File file) {
        journal.remove(file.getAbsolutePath());
        synchronized (wakeGuard) {
            pending.remove(file.getAbsolutePath());
            sizes.remove(file.getAbsolutePath());
            modified.remove(file.getAbsolutePath());
            pendingCount = pending.size();
        }
    }

    private String recordAttempt(File file, FilmStock stock, DevelopSettings jobSettings) throws IOException {
        String details = file.getName() + ", film " + stock.id
                + ", " + (jobSettings.queuedFull ? "full" : "half") + " resolution";
        if (!saveAttempt(details + ", starting; " + memorySnapshot())) {
            throw new IOException("Cannot record processing diagnostic");
        }
        Log.i("Darkroom", "Development started: " + details);
        return details;
    }

    private boolean trace(String event) {
        DiagnosticLog log = watchLog;
        if (log == null) return true;
        try {
            log.write(event);
            return true;
        } catch (IOException e) {
            Log.e("Darkroom", "Diagnostic log failed", e);
            watchLog = null;
            lastError = "Diagnostic log failed; watching stopped: " + e.getMessage();
            stop = true;
            stopSelf();
            return false;
        } catch (SecurityException e) {
            Log.e("Darkroom", "Diagnostic log failed", e);
            watchLog = null;
            lastError = "Diagnostic log failed; watching stopped: " + e.toString();
            stop = true;
            stopSelf();
            return false;
        }
    }

    private String memorySnapshot() {
        Runtime runtime = Runtime.getRuntime();
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        return "Java used " + (runtime.totalMemory() - runtime.freeMemory()) / 1048576
                + " MiB, max " + runtime.maxMemory() / 1048576
                + " MiB; native allocated " + Debug.getNativeHeapAllocatedSize() / 1048576
                + " MiB; system available " + memory.availMem / 1048576
                + " MiB, low memory " + memory.lowMemory;
    }

    private String batterySnapshot() {
        Intent battery = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return battery == null ? "battery unknown" :
            "battery " + battery.getIntExtra("level", -1) + "/" + battery.getIntExtra("scale", -1)
            + ", temp tenths C " + battery.getIntExtra("temperature", -1);
    }

    private boolean saveAttempt(String details) {
        return getSharedPreferences("processing-diagnostics", MODE_PRIVATE).edit()
                .putString("active", details).commit();
    }

    private void updateAttempt(String details, String stage, int pct) {
        if (!saveAttempt(details + ", " + stage + " " + pct + "%; " + memorySnapshot())) {
            Log.e("Darkroom", "Could not update processing diagnostic");
            lastError = "Could not update processing diagnostic";
        }
    }

    private void updateFailure(String message) {
        SharedPreferences diagnostics = getSharedPreferences("processing-diagnostics", MODE_PRIVATE);
        String details = diagnostics.getString("active", "");
        if (!saveAttempt(details + "; " + message)) {
            Log.e("Darkroom", "Could not record processing failure");
        }
    }

    private void clearAttempt() {
        if (!getSharedPreferences("processing-diagnostics", MODE_PRIVATE).edit().remove("active").commit()) {
            Log.e("Darkroom", "Could not clear processing diagnostic");
            lastError = "Could not clear processing diagnostic";
        }
    }

    private void releaseIfIdle() {
        if (stop && outstanding == 0 && sizes.isEmpty() && wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    @Override public void onDestroy() {
        trace("WATCH STOP requested pending=" + pendingCount);
        stop = true;
        stopScanner();
        h.removeCallbacks(finishPause);
        synchronized (wakeGuard) {
            running = false;
            storageBlocked = false;
            if (active == this) active = null;
            recoveryBlocked = false;
            sizes.clear();
            if (worker == null) {
                outstanding = 0;
                releaseIfIdle();
                if (journal != null) journal.close();
            }
        }
        if (worker != null) worker.interrupt();
        if (styleMonitor != null) styleMonitor.interrupt();
        styleWarning = "";
        status = "";
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
