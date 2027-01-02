/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.util.NoSuchElementException;

final class WorkerClient {
    interface LifecycleProgress extends Pipeline.ProfileProgress {
        void onWorkerExit(int pid,long bytes);
    }
    interface MemoryProgress extends LifecycleProgress {
        void onWorkerMemory(int pid, long bytes, String stage, int percent);
        void onWorkerExit(int pid, long bytes);
    }

    static final class WorkerFailure extends IOException {
        WorkerFailure(String message) { super(message); }
    }

    private static volatile boolean unsafeToStart;
    private final Object monitor = new Object();
    private Messenger worker;
    private IBinder binder;
    private boolean linked;
    private boolean dead, resultReceived, cancelSent;
    private int result;
    private String error = "", stage, profileSummary;
    private int percent, pid;
    private long nativeBytes;

    private final IBinder.DeathRecipient death = new IBinder.DeathRecipient() {
        public void binderDied() {
            synchronized (monitor) { dead = true; monitor.notifyAll(); }
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder service) {
            synchronized (monitor) {
                binder = service;
                try {
                    service.linkToDeath(death, 0);
                    linked = true;
                    worker = new Messenger(service);
                } catch (RemoteException e) { dead = true; }
                monitor.notifyAll();
            }
        }
        public void onServiceDisconnected(ComponentName name) {
            synchronized (monitor) { dead = true; monitor.notifyAll(); }
        }
    };

    static void process(Context context, File in, File out, File scratch, FilmStock film,
            DevelopSettings settings, Pipeline.Progress progress) throws IOException, InterruptedException {
        if (unsafeToStart) throw new WorkerFailure("Previous worker did not exit; restart the camera before developing");
        Bundle request = WorkerJob.encode(in, out, scratch, film, settings,
            settings.queuedFull != null ? settings.queuedFull : Prefs.fullRes(context),
            settings.queuedImprint != null ? settings.queuedImprint : Prefs.dateImprint(context));
        request.putBoolean("shortPauses", Prefs.shortPauses);
        request.putBoolean("reuseRows", Prefs.reuseRows);
        request.putBoolean("reserved", progress instanceof MemoryProgress);
        new WorkerClient().run(context.getApplicationContext(), request, progress);
    }

    static void benchmark(Context context, Pipeline.ProfileProgress progress) throws IOException, InterruptedException {
        if (unsafeToStart) throw new WorkerFailure("Previous worker did not exit. Restart the camera.");
        Bundle request = new Bundle();
        request.putBoolean("cpuTest", true);
        new WorkerClient().run(context.getApplicationContext(), request, progress);
    }

    private void run(Context context, Bundle request, final Pipeline.Progress progress) throws IOException, InterruptedException {
        HandlerThread receiver = new HandlerThread("darkroom-worker-replies");
        receiver.start();
        final Messenger replies = new Messenger(new Handler(receiver.getLooper()) {
            @Override public void handleMessage(Message message) {
                receiveMessage(message);
            }
        });
        boolean bound = false, started = false, interrupted = false;
        RuntimeException callbackFailure = null;
        long cancelAt = 0, resultAt = 0;
        try {
            bound = context.bindService(new Intent(context, DevelopWorkerService.class), connection, Context.BIND_AUTO_CREATE);
            if (!bound) throw new WorkerFailure("Cannot start development worker");
            long deadline = SystemClock.elapsedRealtime() + 20000;
            synchronized (monitor) {
                while (worker == null && !dead && SystemClock.elapsedRealtime() < deadline) monitor.wait(250);
                if (worker == null || dead) throw new WorkerFailure("Development worker could not connect");
                Message start = Message.obtain(null, DevelopWorkerService.START);
                start.setData(request);
                start.replyTo = replies;
                try { worker.send(start); started = true; }
                catch (RemoteException e) { throw new WorkerFailure("Cannot send worker request: " + e); }
            }
            for (;;) {
                String nextStage, nextProfile;
                int nextPercent, nextPid;
                long nextNative;
                boolean unbind;
                synchronized (monitor) {
                    if (resultReceived && resultAt == 0) resultAt = SystemClock.elapsedRealtime();
                    unbind = resultReceived && bound;
                    if (dead) break;
                    nextStage = stage; stage = null;
                    nextProfile = profileSummary; profileSummary = null;
                    nextPercent = percent; nextPid = pid; nextNative = nativeBytes;
                }
                if (unbind) {
                    context.unbindService(connection);
                    bound = false;
                }
                if (nextStage != null && callbackFailure == null) {
                    try {
                        if (progress instanceof MemoryProgress)
                            ((MemoryProgress) progress).onWorkerMemory(nextPid, nextNative, nextStage, nextPercent);
                        progress.onStage(nextStage, nextPercent);
                    } catch (RuntimeException e) { callbackFailure = e; }
                }
                if (nextProfile != null && callbackFailure == null
                        && progress instanceof Pipeline.ProfileProgress) {
                    try { ((Pipeline.ProfileProgress) progress).onProfile(nextProfile); }
                    catch (RuntimeException e) { callbackFailure = e; }
                }
                if (!cancelSent && !resultReceived && (interrupted || callbackFailure != null || progress.isCancelled())) {
                    synchronized (monitor) {
                        try { worker.send(Message.obtain(null, DevelopWorkerService.CANCEL)); }
                        catch (RemoteException e) { /* Death will be observed by the binder. */ }
                        cancelSent = true; cancelAt = SystemClock.elapsedRealtime();
                    }
                }
                long now = SystemClock.elapsedRealtime();
                if ((cancelAt != 0 && now - cancelAt > 60000) || (resultAt != 0 && now - resultAt > 30000)) {
                    unsafeToStart = true;
                    throw new WorkerFailure("Development worker did not exit; restart the camera");
                }
                synchronized (monitor) {
                    if (!dead) {
                        try { monitor.wait(200); }
                        catch (InterruptedException e) { interrupted = true; }
                    }
                }
            }
            complete(progress, callbackFailure, interrupted);
        } finally {
            if (started && !dead) unsafeToStart = true;
            if (linked) {
                try { binder.unlinkToDeath(death, 0); }
                catch (NoSuchElementException e) {
                    if (!dead) throw e;
                }
            }
            if (bound) context.unbindService(connection);
            receiver.quit();
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private void receiveMessage(Message message) {
        synchronized (monitor) {
            if (message.what == DevelopWorkerService.STAGE) {
                Bundle data = message.getData();
                stage = data.getString("stage"); percent = data.getInt("percent");
                pid = data.getInt("pid"); nativeBytes = data.getLong("native");
            } else if (message.what == DevelopWorkerService.PROFILE) {
                profileSummary = message.getData().getString("summary");
            } else if (message.what == DevelopWorkerService.RESULT && !resultReceived) {
                resultReceived = true; result = message.arg1;
                error = message.getData().getString("error");
                pid = message.getData().getInt("pid");
                nativeBytes = message.getData().getLong("native");
            }
            monitor.notifyAll();
        }
    }

    private void complete(Pipeline.Progress progress, RuntimeException callbackFailure, boolean interrupted)
            throws IOException, InterruptedException {
        String problem = WorkerCompletion.problem(resultReceived, dead, result);
        if (problem != null) throw new WorkerFailure(problem);
        if (callbackFailure != null) throw callbackFailure;
        if (progress instanceof LifecycleProgress)
            ((LifecycleProgress) progress).onWorkerExit(pid, nativeBytes);
        if (result == WorkerCompletion.CANCELLED || interrupted)
            throw new InterruptedException("Development cancelled");
        if (result == WorkerCompletion.MEMORY) throw new MemoryGuard.LimitException(error);
        if (result == WorkerCompletion.INTERNAL) throw new WorkerFailure(error);
        if (result != WorkerCompletion.OK) throw new IOException(error);
    }

    private WorkerClient() {}
}
