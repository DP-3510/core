package io.github.dp3510.core.modules.perf;
// java
// mvn
// own

// thread-allocation counter seam (sections/08 §1.1–1.2) — abstracts the
// JVM-specific MXBean used to read cumulative allocated bytes so the
// capture layer stays testable without faking the whole ThreadMXBean
// surface. Implementations return -1 whenever a counter is unavailable;
// consumers treat any negative value as "allocation metrics disabled".
public interface MemoryAllocationProbeInt {

    // true when the JVM exposes thread-allocation counters at all
    public boolean isSupported();

    // true when the counters are currently enabled (they can be toggled
    // at runtime via -XX:+UnlockDiagnosticVMOptions style flags)
    public boolean isEnabled();

    // total allocated bytes summed over all live threads; -1 when
    // unsupported, disabled or a per-thread counter is unreadable
    public long fetchAllocatedBytesTotal();

    // allocated bytes of one thread (worker attribution, sections/08
    // §1.3); -1 when unsupported, disabled or the thread is gone
    public long fetchAllocatedBytes(
        long threadId
    );
}
