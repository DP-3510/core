package io.github.dp3510.core.modules.perf;
// java
// mvn
// own

/**
 * Thread-allocation counter seam (sections/08 §1.1–1.2) — abstracts the
 * JVM-specific MXBean used to read cumulative allocated bytes so the
 * capture layer stays testable without faking the whole
 * {@code ThreadMXBean} surface. Internal perf-module SPI, not a consumer
 * contract.
 *
 * <p>Implementations return {@code -1} whenever a counter is
 * unavailable; consumers treat any negative value as "allocation metrics
 * disabled".
 *
 * <p>CONTRACT: {@link #fetchAllocatedBytes(long)} is invoked by
 * {@link MemoryScopeRegistry} INSIDE its {@code REGISTRY_LOCK} so the
 * begin/end bracket stays atomic. Implementations MUST therefore return
 * quickly, MUST NOT block (no I/O, no sleeps, no locks that can be held
 * by scope callers) and MUST NOT call back into core modules — a slow
 * or re-entrant probe would stall every scope operation on the registry.
 * The reference implementation only reads a {@code ThreadMXBean}
 * counter, which satisfies this contract.
 *
 * @since 2.0.0-beta
 */
public interface MemoryAllocationProbeInt {

    /**
     * @return {@code true} when the JVM exposes thread-allocation
     *         counters at all
     */
    public boolean isSupported();

    /**
     * @return {@code true} when the counters are currently enabled (they
     *         can be toggled at runtime via
     *         {@code -XX:+UnlockDiagnosticVMOptions}-style flags)
     */
    public boolean isEnabled();

    /**
     * @return total allocated bytes summed over all live threads;
     *         {@code -1} when unsupported, disabled or a per-thread
     *         counter is unreadable
     */
    public long fetchAllocatedBytesTotal();

    /**
     * @param threadId the thread to read
     * @return allocated bytes of one thread (worker attribution,
     *         sections/08 §1.3); {@code -1} when unsupported, disabled or
     *         the thread is gone
     */
    public long fetchAllocatedBytes(
        long threadId
    );
}
