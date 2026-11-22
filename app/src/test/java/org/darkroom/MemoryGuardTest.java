package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class MemoryGuardTest {
    @Test public void acceptsHeadroomAndRejectsConservativeBoundaries() {
        long m = MemoryGuard.MIB;
        assertNull(MemoryGuard.reason(20 * m, 100 * m, false, 4 * m));
        assertNotNull(MemoryGuard.reason(44 * m, 100 * m, false, 4 * m));
        assertNotNull(MemoryGuard.reason(20 * m, 68 * m, false, 4 * m));
        assertNotNull(MemoryGuard.reason(20 * m, 100 * m, true, 4 * m));
        assertNotNull(MemoryGuard.reason(20 * m, 0, false, 4 * m));
        assertNotNull(MemoryGuard.reason(20 * m, 100 * m, false, 0));
        assertNotNull(MemoryGuard.reason(Long.MAX_VALUE, Long.MAX_VALUE, false, 4 * m));
    }
}
