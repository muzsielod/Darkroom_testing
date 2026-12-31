/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;
import java.io.File;
import java.io.IOException;

/** A bound, single-use process. Its death is the cleanup barrier for the next image. */
public final class DevelopWorkerService extends Service {
    static final int START = 1, CANCEL = 2, STAGE = 4, RESULT = 5, PROFILE = 6;
    private volatile boolean cancelled;
    private volatile boolean finished;
    private boolean started;
    private final Handler inboundHandler = new Handler() {
        @Override public void handleMessage(Message message) {
            if (message.what == CANCEL) cancelled = true;
            else if (message.what == START && !started) {
                started = true;
                final Bundle job = message.getData();
                final Messenger reply = message.replyTo;
                new Thread(new Runnable() {
                    public void run() { execute(job, reply); }
                }, "darkroom-develop").start();
            }
        }
    };
    private final Messenger inbound = new Messenger(inboundHandler);

    @Override public IBinder onBind(Intent intent) { return inbound.getBinder(); }
    @Override public boolean onUnbind(Intent intent) {
        cancelled = true;
        if (!started || finished) android.os.Process.killProcess(android.os.Process.myPid());
        return false;
    }

    private void execute(Bundle job, final Messenger reply) {
        int result = WorkerCompletion.OK;
        String error = "";
        try {
            final boolean jobIsBenchmark = job.getBoolean("cpuTest");
            Pipeline.ProfileProgress progress = new Pipeline.ProfileProgress() {
                private int lastPercent = -1;
                private String lastStage = "";
                public void onStage(String stage, int percent) {
                    if (percent == lastPercent && stage.equals(lastStage)) return;
                    lastPercent = percent; lastStage = stage;
                    if (percent <= 9 && !jobIsBenchmark) {
                        Runtime rt = Runtime.getRuntime();
                        stage += " java_free_kib=" + ((rt.maxMemory() - rt.totalMemory() + rt.freeMemory()) / 1024)
                            + " native_kib=" + (Debug.getNativeHeapAllocatedSize() / 1024);
                    }
                    sendProgress(reply, stage, percent);
                }
                public boolean isCancelled() { return cancelled; }
                public void onProfile(String summary) { sendProfile(reply, summary); }
            };
            if (job.getBoolean("cpuTest")) {
                new CpuDiagnostic(this, progress).run();
            } else {
                String in = job.getString("input"), out = job.getString("output");
                if (in == null || out == null || reply == null) throw new IOException("Invalid worker request");
                File source = new File(in), output = new File(out);
                String scratch = job.getString("scratch");
                progress.onStage("Worker memory check", 1);
                MemoryGuard.check(this, source);
                Pipeline.process(this, source, output, scratch == null ? null : new File(scratch),
                    WorkerJob.film(job), WorkerJob.settings(job), progress, job.getBoolean("full"), job.getBoolean("imprint"),
                    job.getBoolean("shortPauses"), job.getBoolean("reuseRows"), job.getBoolean("reserved"));
                if (!DiagnosticQueue.completeJpeg(output)) throw new IOException("Output JPEG has no end marker");
            }
        } catch (InterruptedException e) {
            result = WorkerCompletion.CANCELLED; error = e.toString();
        } catch (MemoryGuard.LimitException e) {
            result = WorkerCompletion.MEMORY; error = e.getMessage();
        } catch (Pipeline.MemoryException e) {
            result = WorkerCompletion.MEMORY; error = e.getMessage();
        } catch (IOException e) {
            result = WorkerCompletion.ERROR; error = e.toString();
        } catch (RuntimeException e) {
            Log.e("Darkroom", "Development worker failed", e);
            result = WorkerCompletion.INTERNAL; error = e.toString();
        } catch (OutOfMemoryError e) {
            result = WorkerCompletion.MEMORY; error = "Worker out of memory";
        }
        sendResult(reply, result, error);
    }

    private void sendProgress(Messenger reply, String stage, int percent) {
        Message msg = Message.obtain(null, STAGE);
        Bundle data = new Bundle();
        data.putString("stage", stage); data.putInt("percent", percent);
        data.putLong("native", Debug.getNativeHeapAllocatedSize());
        data.putInt("pid", android.os.Process.myPid());
        msg.setData(data);
        try { reply.send(msg); }
        catch (RemoteException e) { cancelled = true; }
    }

    private void sendProfile(Messenger reply, String summary) {
        Message msg = Message.obtain(null, PROFILE);
        Bundle data = new Bundle();
        data.putString("summary", summary);
        msg.setData(data);
        try { reply.send(msg); }
        catch (RemoteException e) { cancelled = true; }
    }

    private void sendResult(Messenger reply, int result, String error) {
        Message done = Message.obtain(null, RESULT);
        done.arg1 = result;
        Bundle details = new Bundle();
        details.putString("error", error); details.putLong("native", Debug.getNativeHeapAllocatedSize());
        details.putInt("pid", android.os.Process.myPid());
        done.setData(details);
        finished = true;
        inboundHandler.postDelayed(new Runnable() {
            public void run() { android.os.Process.killProcess(android.os.Process.myPid()); }
        }, 20000);
        try { reply.send(done); }
        catch (RemoteException e) { android.os.Process.killProcess(android.os.Process.myPid()); }
    }
}
