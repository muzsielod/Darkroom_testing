package org.darkroom;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PowerSettingsDiagnosticTest {
    public static class Available {
        static boolean changed;
        public static int getAutoPowerOffTime() { return 1; }
        public static java.util.List<Integer> getSupportedAutoPowerOffTimes() {
            return Arrays.asList(1, 5, 30);
        }
        public static void setAutoPowerOffTime(int value) { changed = true; }
    }

    public static class Broken {
        public static int getAutoPowerOffTime() { throw new IllegalStateException("not supported"); }
    }

    @Test public void readsValuesWithoutCallingSetter() {
        Available.changed = false;
        String report = PowerSettingsDiagnostic.inspect(Available.class);
        assertTrue(report.contains("getAutoPowerOffTime: 1"));
        assertTrue(report.contains("getSupportedAutoPowerOffTimes: [1, 5, 30]"));
        assertTrue(report.contains("setAutoPowerOffTime(int): present (not called)"));
        assertFalse(Available.changed);
    }

    @Test public void reportsMissingMethodsAndInvocationFailures() {
        String report = PowerSettingsDiagnostic.inspect(Broken.class);
        assertTrue(report.contains("failed: java.lang.IllegalStateException: not supported"));
        assertTrue(report.contains("getSupportedAutoPowerOffTimes: unavailable"));
        assertTrue(report.contains("setAutoPowerOffTime(int): unavailable (not called)"));
    }
}
