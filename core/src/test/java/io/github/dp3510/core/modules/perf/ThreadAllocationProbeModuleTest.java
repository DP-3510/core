package io.github.dp3510.core.modules.perf;
// java
// mvn
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.perf.MemoryAllocationProbeInt;

import static org.junit.jupiter.api.Assertions.*;

// mat-07 — MOD-PRF-06 was the only `none` row left inside the mat-07
// touch set: the real ThreadMXBean allocation probe was never
// instantiated in tests (MemoryManagerModuleTest injects
// FakeAllocationProbe instead). These tests pin the degrade contract:
// a null/unavailable MXBean reports unsupported and every fetch
// returns -1, and the platform probe honours the same
// supported -> enabled -> value ladder on any JVM
public class ThreadAllocationProbeModuleTest {

    @Test
    public void testNullBeanDegradesToUnsupported() {
        ThreadAllocationProbeModule probe = new ThreadAllocationProbeModule(null);

        assertFalse(probe.isSupported(), "A null MXBean must report unsupported.");
        assertFalse(probe.isEnabled(), "A null MXBean must report disabled.");
        assertEquals(-1L, probe.fetchAllocatedBytesTotal(), "An unsupported probe must return -1 for the total.");
        assertEquals(-1L, probe.fetchAllocatedBytes(1L), "An unsupported probe must return -1 for a thread id.");
    }

    @Test
    public void testPlatformProbeHonoursSupportEnabledValueLadder() {
        ThreadAllocationProbeModule probe = new ThreadAllocationProbeModule();

        if (!probe.isSupported()) {
            // JVMs without the com.sun.management.ThreadMXBean extension
            // take the documented degrade path — same assertions as the
            // null-bean case
            assertFalse(probe.isEnabled());
            assertEquals(-1L, probe.fetchAllocatedBytesTotal());
            assertEquals(-1L, probe.fetchAllocatedBytes(Thread.currentThread().threadId()));
            return;
        }

        if (!probe.isEnabled()) {
            // supported but disabled counters still report -1, never a
            // fabricated zero
            assertEquals(-1L, probe.fetchAllocatedBytesTotal());
            assertEquals(-1L, probe.fetchAllocatedBytes(Thread.currentThread().threadId()));
            return;
        }

        long totalAllocatedBytes = probe.fetchAllocatedBytesTotal();
        assertTrue(totalAllocatedBytes >= 0L, "An enabled probe must return a non-negative total, got [" + totalAllocatedBytes + "].");

        long threadAllocatedBytes = probe.fetchAllocatedBytes(Thread.currentThread().threadId());
        assertTrue(threadAllocatedBytes >= 0L, "An enabled probe must return a non-negative per-thread value, got [" + threadAllocatedBytes + "].");
        assertTrue(totalAllocatedBytes >= threadAllocatedBytes,
            "The summed total must cover the current thread's own counter [" + threadAllocatedBytes + "] of [" + totalAllocatedBytes + "].");
    }

    @Test
    public void testProbeImplementsAllocationProbeContract() {
        ThreadAllocationProbeModule probe = new ThreadAllocationProbeModule();
        assertTrue(probe instanceof MemoryAllocationProbeInt);
    }
}
