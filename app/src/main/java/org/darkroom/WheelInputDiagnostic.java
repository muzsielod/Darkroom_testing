/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Explicit, bounded experiment; never runs as part of development. */
final class WheelInputDiagnostic extends Thread {
    private static WheelInputDiagnostic active;
    private final DiagnosticLog log;
    private volatile boolean cancelled;

    static synchronized boolean isActive() { return active != null; }

    static synchronized String startTest() throws IOException {
        if (active != null) throw new IOException("A wheel test is already running");
        if (Build.VERSION.SDK_INT < 9 || Build.VERSION.SDK_INT > 15)
            throw new IOException("This test only supports Android 2.3 to 4.0");
        DiagnosticLog log = new DiagnosticLog(new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS"));
        log.write("WHEEL TEST prepared: four right/left pairs, 15 second delay, 30 second interval; no wake lock");
        active = new WheelInputDiagnostic(log);
        try {
            active.start();
        } catch (RuntimeException e) {
            active = null;
            throw e;
        }
        return log.file().getAbsolutePath();
    }

    static synchronized void stopTest() {
        if (active != null) {
            active.cancelled = true;
            active.interrupt();
        }
    }

    private WheelInputDiagnostic(DiagnosticLog log) {
        super("darkroom-wheel-test");
        this.log = log;
    }

    @Override public void run() {
        long start = SystemClock.elapsedRealtime();
        try {
            Class<?> services = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) services.getMethod("getService", String.class).invoke(null, "window");
            if (binder == null) throw new IOException("Window service unavailable");
            Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
            Object manager = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
            if (manager == null) throw new IOException("Window manager unavailable");
            Class<?> iface = Class.forName("android.view.IWindowManager");
            Method inject = iface.getMethod("injectKeyEvent", KeyEvent.class, boolean.class);
            for (int pair = 1; pair <= WheelTestSchedule.PAIRS; pair++) {
                long due = WheelTestSchedule.due(start, pair);
                long remaining;
                while (!cancelled && (remaining = due - SystemClock.elapsedRealtime()) > 0) {
                    Thread.sleep(remaining);
                }
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (!WheelTestSchedule.maySend(start, SystemClock.elapsedRealtime(), cancelled)) break;
                log.write("PAIR " + pair + " elapsed_ms=" + elapsed);
                sendKey(manager, inject, 635, "right");
                if (!WheelTestSchedule.maySend(start, SystemClock.elapsedRealtime(), cancelled)) break;
                sendKey(manager, inject, 634, "left");
            }
            log.write((cancelled ? "STOPPED" : "END") + " elapsed_ms=" + (SystemClock.elapsedRealtime() - start));
        } catch (InterruptedException e) {
            try { log.write("STOPPED elapsed_ms=" + (SystemClock.elapsedRealtime() - start)); }
            catch (IOException failure) { Log.e("Darkroom", "Wheel test log failed", failure); }
        } catch (Exception e) {
            Throwable cause = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            Log.e("Darkroom", "Wheel test stopped", cause);
            try { log.write("FAIL elapsed_ms=" + (SystemClock.elapsedRealtime() - start) + " " + cause.toString()); }
            catch (IOException failure) { Log.e("Darkroom", "Wheel test log failed", failure); }
        } finally {
            synchronized (WheelInputDiagnostic.class) {
                if (active == this) active = null;
            }
        }
    }

    private void sendKey(Object manager, Method inject, int scan, String direction) throws Exception {
        long time = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_UNKNOWN, 0, 0, -1, scan);
        log.write("ATTEMPT " + direction + " scan=" + scan + " down");
        boolean accepted = ((Boolean) inject.invoke(manager, down, false)).booleanValue();
        if (!accepted) throw new IOException("Wheel " + direction + " down was not accepted");
        KeyEvent up = new KeyEvent(time, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_UNKNOWN, 0, 0, -1, scan);
        boolean released = ((Boolean) inject.invoke(manager, up, false)).booleanValue();
        log.write("RESULT " + direction + " down=true up=" + released);
        if (!released) throw new IOException("Wheel " + direction + " up was not accepted");
    }
}
