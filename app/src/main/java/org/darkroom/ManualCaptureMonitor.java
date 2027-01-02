/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.os.Environment;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Watches for new JPEGs during manual development without adding them to the batch. */
final class ManualCaptureMonitor extends Thread {
    private final CaptureQuietPeriod quiet = new CaptureQuietPeriod(15000, SystemClock.elapsedRealtime());
    private final Map<String, CaptureFileState> known = new HashMap<String, CaptureFileState>();
    private final Set<String> active = new HashSet<String>();
    private volatile boolean stopped;

    ManualCaptureMonitor() throws IOException {
        scan(true);
    }

    void stopMonitor() { stopped = true; interrupt(); }
    long remaining() { return quiet.remaining(SystemClock.elapsedRealtime()); }
    long readyGeneration() { return quiet.readyGeneration(SystemClock.elapsedRealtime()); }
    boolean interrupted(long token) { return stopped || quiet.interrupted(token); }

    @Override public void run() {
        while (!stopped) {
            try {
                Thread.sleep(3000);
                scan(false);
            } catch (InterruptedException e) {
                if (!stopped) Thread.currentThread().interrupt();
                return;
            } catch (IOException e) {
                quiet.scanFinished(true, SystemClock.elapsedRealtime());
                Log.w("Darkroom", "Cannot monitor camera storage during manual development", e);
            }
        }
    }

    private void scan(boolean baseline) throws IOException {
        File dcim = new File(Environment.getExternalStorageDirectory(), "DCIM");
        File[] folders = dcim.listFiles();
        if (folders == null) throw new IOException("Cannot read DCIM");
        Set<String> observed = new HashSet<String>();
        boolean writing = false;
        writing |= scanFolder(dcim, baseline, observed);
        for (File folder : folders) if (folder.isDirectory()) writing |= scanFolder(folder, baseline, observed);
        for (Iterator<String> it = active.iterator(); it.hasNext();) {
            String path = it.next();
            if (!observed.contains(path)) {
                it.remove();
                known.remove(path);
                quiet.activity(SystemClock.elapsedRealtime());
                writing = true;
            }
        }
        quiet.scanFinished(writing, SystemClock.elapsedRealtime());
    }

    private boolean scanFolder(File folder, boolean baseline, Set<String> observed) throws IOException {
        File[] files = folder.listFiles();
        if (files == null) throw new IOException("Cannot read photo folder: " + folder);
        boolean writing = false;
        for (File file : files) {
            String name = file.getName().toLowerCase(java.util.Locale.US);
            if (!file.isFile() || Pipeline.isOutputName(name) || !Pipeline.hasJpegExtension(name)) continue;
            String path = file.getAbsolutePath();
            long now=SystemClock.elapsedRealtime();
            CaptureFileState state=known.get(path);
            if (state==null) { state=new CaptureFileState(); known.put(path,state); }
            boolean changed=state.observe(file.length(),file.lastModified(),now);
            if (baseline) continue;
            if (changed) {
                quiet.activity(now);
                active.add(path);
            }
            if (active.contains(path)) {
                observed.add(path);
                if (!changed && state.needsCheck()) state.checked(CaptureFileState.complete(file));
                if (changed || state.writing(now)) writing=true;
                else {
                    if (state.newlyDeferred(now)) Log.w("Darkroom","Deferred incomplete JPEG "+path);
                    active.remove(path);
                }
            }
        }
        return writing;
    }
}
