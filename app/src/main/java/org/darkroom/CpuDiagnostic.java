/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.Debug;
import android.os.Environment;
import android.os.Process;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.HashSet;

final class CpuDiagnostic implements FilmBenchmark.Monitor {
    private static final String CPU = "/sys/devices/system/cpu/";
    private final Context context;
    private final Pipeline.ProfileProgress progress;
    private final DiagnosticLog log;
    private int runs;
    private boolean allocatedBuffers;

    CpuDiagnostic(Context context, Pipeline.ProfileProgress progress) throws IOException {
        this.context = context;
        this.progress = progress;
        log = new DiagnosticLog(new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS"));
    }

    private static String read(String path, String key) {
        try {
            BufferedReader reader = new BufferedReader(new FileReader(path));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (key == null) return line.trim();
                    int colon = line.indexOf(':');
                    if (colon >= 0 && key.equals(line.substring(0,colon).trim()))
                        return line.substring(colon + 1).trim();
                }
            } finally { reader.close(); }
        } catch (IOException ignored) {
        } catch (SecurityException ignored) {}
        return "unknown";
    }

    public String affinity() {
        String path = "/proc/self/task/" + Process.myTid() + "/status";
        String list = read(path,"Cpus_allowed_list");
        return "unknown".equals(list) ? "mask:" + read(path,"Cpus_allowed") : list;
    }

    private void hardware() throws IOException {
        log.write("CPU model=" + Build.MODEL + " abi=" + Build.CPU_ABI + " arch=" + System.getProperty("os.arch")
            + " runtime_processors=" + Runtime.getRuntime().availableProcessors()
            + " possible=" + read(CPU+"possible",null) + " present=" + read(CPU+"present",null)
            + " online=" + read(CPU+"online",null) + " allowed=" + affinity());
        String features = "unknown";
        try {
            BufferedReader reader = new BufferedReader(new FileReader("/proc/cpuinfo"));
            try {
                String line;
                HashSet<String> seen = new HashSet<String>();
                while ((line = reader.readLine()) != null) {
                    int pos = line.indexOf(':');
                    if (pos < 0) continue;
                    String key = line.substring(0,pos).trim().toLowerCase(Locale.US);
                    if (!key.matches("processor|model name|hardware|cpu architecture|cpu implementer|cpu part|features"))
                        continue;
                    String value = line.substring(pos+1).trim();
                    if (key.equals("features")) features = value.toLowerCase(Locale.US);
                    if (seen.add(key+"="+value)) log.write("CPUINFO " + key + "=" + value);
                }
            } finally { reader.close(); }
        } catch (SecurityException e) {
            log.write("CPUINFO restricted");
        } catch (IOException e) {
            log.write("CPUINFO unavailable " + e);
        }
        log.write("ARM reported_neon=" + feature(features,"neon|asimd")
            + " reported_vfp=" + feature(features,"vfp.*|fp"));
    }

    static String feature(String flags, String regex) {
        if (flags.length() == 0 || flags.equals("unknown")) return "unknown";
        for (String token : flags.split("\\s+")) if (token.matches(regex)) return "yes";
        return "not_listed";
    }

    public long cpuNs() { return Debug.threadCpuTimeNanos(); }

    public void record(String line) throws IOException {
        log.write(line);
        if (line.startsWith("RUN ")) {
            runs++;
            if (runs == 2 || runs == 8) snapshot("run_" + runs);
            progress.onStage("CPU test " + runs + "/14", runs * 100 / 14);
        }
    }

    public void check() throws InterruptedException, IOException {
        if (progress.isCancelled()) throw new InterruptedException("CPU test stopped");
        ActivityManager manager = (ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) throw new IOException("Cannot check system memory");
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        long allocated = Debug.getNativeHeapAllocatedSize();
        Runtime rt = Runtime.getRuntime();
        long used = rt.totalMemory() - rt.freeMemory();
        long reserve = allocatedBuffers ? MemoryGuard.MIB : 5 * MemoryGuard.MIB;
        String reason = MemoryGuard.reason(allocated, info.availMem, info.lowMemory, reserve);
        if (reason != null || rt.maxMemory() - used < reserve)
            throw new MemoryGuard.LimitException(reason == null ? "Insufficient Java heap" : reason);
    }

    private void snapshot(String stage) throws IOException {
        ActivityManager manager = (ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) throw new IOException("Cannot check system memory");
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        Runtime rt = Runtime.getRuntime();
        log.write("MEMORY " + stage + " java_used=" + (rt.totalMemory()-rt.freeMemory())
            + " java_max=" + rt.maxMemory() + " native=" + Debug.getNativeHeapAllocatedSize()
            + " available=" + info.availMem + " low=" + info.lowMemory
            + " online=" + read(CPU+"online",null) + " allowed=" + affinity());
    }

    void run() throws IOException, InterruptedException {
        try {
            log.write("CPU TEST BEGIN worker_pid=" + Process.myPid());
            hardware();
            snapshot("before");
            check();
            InputStream input = context.getAssets().open("films/portra400.film");
            FilmStock film;
            try { film = FilmStock.read("portra400.film", input, true); }
            finally { input.close(); }
            FilmBenchmark benchmark = new FilmBenchmark(film, this);
            allocatedBuffers = true;
            String summary = benchmark.run();
            snapshot("after");
            log.write("CPU TEST PASS");
            progress.onProfile(summary + " Log " + log.file().getName());
        } catch (InterruptedException stopped) {
            log.write("CPU TEST CANCELLED");
            throw stopped;
        } catch (IOException failure) {
            log.write("CPU TEST FAILED " + failure);
            throw failure;
        } catch (RuntimeException failure) {
            log.write("CPU TEST FAILED " + failure);
            throw failure;
        }
    }
}
