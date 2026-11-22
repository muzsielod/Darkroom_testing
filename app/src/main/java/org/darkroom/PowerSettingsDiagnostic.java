/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Read-only probe of Sony's optional camera power-setting API. */
final class PowerSettingsDiagnostic {
    private static final String SETTINGS = "com.sony.scalar.sysutil.didep.Settings";
    private static final String PROPERTIES = "com.sony.scalar.sysutil.ScalarProperties";

    static String run() {
        return "READ ONLY: no settings changed; this does not prevent sleep.\n"
            + identity() + "\n" + settings();
    }

    private static String identity() {
        try {
            Class<?> type = Class.forName(PROPERTIES);
            return "model.name: " + invoke(type, "getString", new Class<?>[] { String.class },
                new Object[] { "model.name" }) + "\nfirmware: "
                + invoke(type, "getFirmwareVersion", new Class<?>[0], new Object[0]);
        } catch (ClassNotFoundException e) {
            return "Sony identity API unavailable: " + e;
        } catch (LinkageError e) {
            return "Sony identity API failed: " + e;
        } catch (SecurityException e) {
            return "Sony identity API denied: " + e;
        }
    }

    private static String settings() {
        try {
            return inspect(Class.forName(SETTINGS));
        } catch (ClassNotFoundException e) {
            return "Sony settings API unavailable: " + e;
        } catch (LinkageError e) {
            return "Sony settings API failed: " + e;
        } catch (SecurityException e) {
            return "Sony settings API denied: " + e;
        }
    }

    static String inspect(Class<?> type) {
        return "getAutoPowerOffTime: " + invoke(type, "getAutoPowerOffTime",
                new Class<?>[0], new Object[0])
            + "\ngetSupportedAutoPowerOffTimes: " + invoke(type, "getSupportedAutoPowerOffTimes",
                new Class<?>[0], new Object[0])
            + "\nsetAutoPowerOffTime(int): " + methodStatus(type, "setAutoPowerOffTime",
                new Class<?>[] { Integer.TYPE }) + " (not called)";
    }

    private static String methodStatus(Class<?> type, String name, Class<?>[] args) {
        try {
            type.getMethod(name, args);
            return "present";
        } catch (NoSuchMethodException e) {
            return "unavailable";
        } catch (SecurityException e) {
            return "denied: " + e;
        } catch (LinkageError e) {
            return "failed: " + e;
        }
    }

    private static String invoke(Class<?> type, String name, Class<?>[] signature, Object[] args) {
        try {
            Method method = type.getMethod(name, signature);
            return String.valueOf(method.invoke(null, args));
        } catch (NoSuchMethodException e) {
            return "unavailable";
        } catch (IllegalAccessException e) {
            return "denied: " + e;
        } catch (InvocationTargetException e) {
            return "failed: " + e.getCause();
        } catch (SecurityException e) {
            return "denied: " + e;
        } catch (LinkageError e) {
            return "failed: " + e;
        }
    }
}
