/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.BitmapRegionDecoder;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/** Reprocesses selected JPEGs with and without a CPU wake lock. */
final class DiagnosticQueue extends Thread {
    interface Listener {
        void onProgress(int index, int total, String stage, int percent);
        void onFinished(boolean cancelled, String error, String logPath, boolean repeat);
    }

    private final Context context;
    private final List<File> files;
    private final FilmStock stock;
    private final DevelopSettings settings;
    private final boolean repeat;
    private final boolean decoderOnly;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private Listener listener;
    private int index, total, percent;
    private String stage = "", error = "", logPath = "";
    private boolean finished, finishedCancelled;

    DiagnosticQueue(Context context, List<File> files, FilmStock stock, DevelopSettings settings,
            boolean repeat, boolean decoderOnly, Listener listener) {
        this.context = context.getApplicationContext();
        this.files = new ArrayList<File>(files);
        this.stock = stock;
        this.settings = settings;
        this.repeat = repeat;
        this.decoderOnly = decoderOnly;
        this.listener = listener;
        total = decoderOnly ? 3 : files.size() * 2;
    }

    void cancelTest() { cancelled = true; interrupt(); }
    List<File> files() { return new ArrayList<File>(files); }
    FilmStock stock() { return stock; }
    DevelopSettings settings() { return settings; }
    boolean decoderOnly() { return decoderOnly; }

    void setListener(Listener l) {
        listener = l;
        if (l == null) return;
        if (finished) l.onFinished(finishedCancelled, error, logPath, repeat);
        else l.onProgress(index, total, stage, percent);
    }

    void clearListener(Listener l) { if (listener == l) listener = null; }

    private void progress(final int i, final String s, final int p) {
        ui.post(new Runnable() { public void run() {
            index = i; stage = s; percent = p;
            if (listener != null) listener.onProgress(index, total, stage, percent);
        } });
    }

    private static final class LogFailure extends RuntimeException {
        LogFailure(IOException cause) { super(cause); }
    }

    @Override public void run() {
        DiagnosticLog log = null;
        ManualCaptureMonitor monitor = null;
        String failure = "";
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS");
            log = new DiagnosticLog(dir);
            logPath = log.file().getAbsolutePath();
            writeStartLog(log);
            monitor = new ManualCaptureMonitor();
            monitor.start();
            final ManualCaptureMonitor capture = monitor;
            final DiagnosticLog record = log;
            if (decoderOnly) {
                testDecoder(files.get(0), capture, record);
                log.write("COMPLETE decoder-only test completed");
            } else {
                runDevelopmentTests(dir, capture, record);
                log.write("COMPLETE initial test completed");
            }
        } catch (InterruptedException e) {
            if (!cancelled) failure = "Interrupted by camera activity or sleep: " + e.getMessage();
            if (log != null) try { log.write((cancelled ? "STOPPED " : "FAIL ") + e.toString()); }
            catch (IOException logging) { failure = "Could not write diagnostic log: " + logging; }
        } catch (IOException e) {
            failure = e.toString();
            if (log != null) try { log.write("FAIL " + failure + "; " + memory()); }
            catch (IOException logging) { failure += "; could not write failure to log: " + logging; }
        } catch (RuntimeException e) {
            Log.e("Darkroom", "Diagnostic test failed", e);
            failure = e.toString();
            if (log != null) try { log.write("FAIL " + failure + "; " + memory()); }
            catch (IOException logging) { failure += "; could not write failure to log: " + logging; }
        } catch (OutOfMemoryError e) {
            failure = "Out of memory; diagnostic stopped";
            if (log != null) try { log.write("FAIL " + failure); }
            catch (IOException logging) { failure += "; could not write failure to log: " + logging; }
        } finally {
            if (monitor != null) monitor.stopMonitor();
        }
        final String result = failure;
        final boolean wasCancelled = cancelled;
        ui.post(new Runnable() { public void run() {
            error = result; finishedCancelled = wasCancelled; finished = true;
            if (listener != null) listener.onFinished(wasCancelled, result, logPath, repeat);
        } });
    }

    private void runDevelopmentTests(File dir, final ManualCaptureMonitor capture,
            final DiagnosticLog record) throws IOException, InterruptedException {
        int round = 0;
        do {
            round++;
            for (int mode = 0; mode < 2; mode++) {
                boolean held = mode == 0;
                for (int i = 0; i < files.size(); i++) {
                    if (cancelled) throw new InterruptedException("Cancelled");
                    if (dir.getUsableSpace() < 100L * 1024 * 1024)
                        throw new IOException("Less than 100 MiB free on diagnostic storage");
                    waitForCaptureQuiet(capture);
                    final long generation = capture.readyGeneration();
                    if (generation < 0) { i--; continue; }
                    developTestPhoto(dir, capture, record, generation, files.get(i),
                        mode * files.size() + i + 1, round, held);
                }
            }
        } while (repeat && !cancelled);
    }

    private void developTestPhoto(File dir, ManualCaptureMonitor capture, DiagnosticLog record,
            long generation, File input, int current, int round, boolean held)
            throws IOException, InterruptedException {
        MemoryGuard.check(context, input);
        File output = unusedOutput(dir);
        String run = "round=" + round + " item=" + current + "/" + total
            + " wake=" + (held ? "held" : "not-held")
            + " input=" + input.getAbsolutePath() + " bytes=" + input.length()
            + " output=" + output.getName();
        record.write("BEGIN " + run + "; " + memory());
        PowerManager.WakeLock lock = null;
        try {
            if (held) {
                PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Darkroom:diagnostic");
                lock.acquire();
            }
            long started = SystemClock.elapsedRealtime();
            synchronized (Pipeline.class) {
                WorkerClient.process(context, input, output, context.getExternalCacheDir(), stock, settings,
                    diagnosticProgress(record, run, current, started, capture, generation));
            }
            if (!completeJpeg(output)) throw new IOException("Output JPEG has no end marker: " + output);
            record.write("SUCCESS " + run + " output_bytes=" + output.length()
                + " elapsed_ms=" + (SystemClock.elapsedRealtime() - started) + "; " + memory());
        } finally {
            if (lock != null && lock.isHeld()) lock.release();
        }
        if (cancelled) throw new InterruptedException("Cancelled");
        progress(current, "Pausing between tests", 100);
        Thread.sleep(15000);
    }

    private WorkerClient.MemoryProgress diagnosticProgress(final DiagnosticLog record, final String run,
            final int current, final long started, final ManualCaptureMonitor capture, final long generation) {
        return new WorkerClient.MemoryProgress() {
            private int milestone = -1;
            private String lastStage = "";
            private int memoryMilestone = -1;

            public void onWorkerMemory(int pid, long bytes, String workerStage, int pct) {
                int m = pct / 10;
                if (m == memoryMilestone) return;
                memoryMilestone = m;
                try { record.write("WORKER " + run + " pid=" + pid + " native=" + bytes
                    + " stage=" + workerStage + " percent=" + pct); }
                catch (IOException e) { throw new LogFailure(e); }
            }

            public void onWorkerExit(int pid, long bytes) {
                try { record.write("WORKER_EXIT " + run + " pid=" + pid
                    + " final_native=" + bytes + "; parent_" + memory()); }
                catch (IOException e) { throw new LogFailure(e); }
            }

            public void onProfile(String summary) {
                try { record.write("PROFILE " + run + " " + summary); }
                catch (IOException e) { throw new LogFailure(e); }
            }

            public void onStage(String next, int pct) {
                progress(current, next, pct);
                int m = pct / 10;
                if (m != milestone || !next.equals(lastStage)) {
                    milestone = m; lastStage = next;
                    try { record.write("STAGE " + run + " " + next + " " + pct
                        + "% elapsed_ms=" + (SystemClock.elapsedRealtime() - started)
                        + "; " + memory()); }
                    catch (IOException e) { throw new LogFailure(e); }
                }
            }

            public boolean isCancelled() {
                return cancelled || capture.interrupted(generation);
            }
        };
    }

    private void writeStartLog(DiagnosticLog log) throws IOException {
        log.write("START mode=" + (decoderOnly ? "decoder-only" : (repeat ? "repeat" : "initial")) + " photos=" + files.size()
            + " film=" + stock.id + " resolution=" + (Prefs.fullRes(context) ? "full" : "half")
            + " imprint=" + Prefs.dateImprint(context)
            + " wake_modes=" + (decoderOnly ? "held" : "held,not-held"));
        log.write("SETTINGS contrast=" + settings.contrast + " saturation=" + settings.saturation
            + " detail=" + settings.detail + " grain=" + settings.grain + " halation=" + settings.halation
            + " highlightTone=" + settings.highlightTone + " shadowTone=" + settings.shadowTone
            + " highlightRolloff=" + settings.highlightRolloff);
        log.write(decoderOnly ? "NOTE Decoder-only test; no JPEG output is created."
            : "NOTE No shutter or hardware restart is simulated. Output is retained in LOGS.");
    }

    private void testDecoder(File input, ManualCaptureMonitor capture, DiagnosticLog log)
            throws IOException, InterruptedException {
        PowerManager manager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock lock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Darkroom:decoder-test");
        lock.acquire();
        try {
            for (int i = 1; i <= 3; i++) {
                if (cancelled) throw new InterruptedException("Cancelled");
                waitForCaptureQuiet(capture);
                long generation = capture.readyGeneration();
                if (generation < 0) { i--; continue; }
                progress(i, "Testing decoder", 0);
                synchronized (Pipeline.class) {
                    if (capture.interrupted(generation)) throw new InterruptedException("Camera activity");
                    MemoryGuard.check(context, input);
                    log.write("DECODER iteration=" + i + " input=" + input.getAbsolutePath()
                        + " bytes=" + input.length() + " before_open; " + memory());
                    BitmapRegionDecoder decoder = BitmapRegionDecoder.newInstance(input.getAbsolutePath(), false);
                    if (decoder == null) throw new IOException("Unable to create JPEG decoder");
                    try {
                        log.write("DECODER iteration=" + i + " after_open width=" + decoder.getWidth()
                            + " height=" + decoder.getHeight() + "; " + memory());
                    } finally {
                        decoder.recycle();
                    }
                    log.write("DECODER iteration=" + i + " after_recycle; " + memory());
                }
                if (cancelled || capture.interrupted(generation)) throw new InterruptedException("Cancelled or camera activity");
                System.gc();
                Thread.sleep(2000);
                log.write("DECODER iteration=" + i + " after_gc_request; " + memory());
                progress(i, "Decoder test", 100);
            }
        } finally {
            if (lock.isHeld()) lock.release();
        }
    }

    private void waitForCaptureQuiet(ManualCaptureMonitor capture) throws InterruptedException {
        long remaining;
        while ((remaining = capture.remaining()) > 0) {
            if (cancelled) throw new InterruptedException("Cancelled");
            Thread.sleep(Math.min(remaining, 1000));
        }
    }

    private String memory() {
        Runtime r = Runtime.getRuntime();
        ActivityManager m = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        m.getMemoryInfo(info);
        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        String batteryInfo = battery == null ? "unknown" :
            "level=" + battery.getIntExtra("level", -1) + "/" + battery.getIntExtra("scale", -1)
            + ",temp_tenths_c=" + battery.getIntExtra("temperature", -1);
        return "java_used=" + (r.totalMemory() - r.freeMemory()) + " java_max=" + r.maxMemory()
            + " native=" + Debug.getNativeHeapAllocatedSize() + " available=" + info.availMem
            + " low_memory=" + info.lowMemory + " battery=" + batteryInfo;
    }

    static File unusedOutput(File directory) throws IOException {
        for (int i = 1; i <= 99999; i++) {
            String n = Integer.toString(i);
            while (n.length() < 5) n = "0" + n;
            File file = new File(directory, "DRK" + n + ".JPG");
            if (file.createNewFile()) return file;
        }
        throw new IOException("No free diagnostic output names in " + directory);
    }

    static boolean completeJpeg(File file) throws IOException {
        RandomAccessFile in = new RandomAccessFile(file, "r");
        try {
            if (in.length() < 4) return false;
            in.seek(in.length() - 2);
            return in.readUnsignedByte() == 0xff && in.readUnsignedByte() == 0xd9;
        } finally { in.close(); }
    }
}
