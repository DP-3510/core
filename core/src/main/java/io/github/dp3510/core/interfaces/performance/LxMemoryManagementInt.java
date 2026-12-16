package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Memory-domain perf contract (sections/08 §1) — implemented by
 * {@code MemoryManagerModule}; consumers are the execution engine
 * (scope markers + cleanup points), the stats display, and the adaptive
 * engine. Memory/GC POLICY lives here and on {@link LxGcMonitoringInt} —
 * never in the execution config plane (Core orchestrates, perf-module
 * owns policies).
 *
 * @since 2.0.0-beta
 */
public interface LxMemoryManagementInt {

    /**
     * @return the current {@link MemoryPressureState} of the last
     *         completed sample; an error {@link ProcessingResult} before
     *         the first sample completes
     */
    public ProcessingResult<MemoryPressureState> fetchPressureState();

    /**
     * @return the latest completed MXBean capture {@link MemorySample}
     *         (heap/non-heap/direct/per-pool breakdown + allocation
     *         rate); quiet-path read — safe to poll every sample
     *         interval; an error {@link ProcessingResult} until the
     *         first sample completes
     */
    public ProcessingResult<MemorySample> fetchLatestSample();

    /**
     * @return {@code true} when the JVM runs with
     *         {@code -XX:+DisableExplicitGC} (detected once at startup
     *         from {@code RuntimeMXBean} input arguments; non-flag
     *         mechanisms such as agents are a documented limitation) —
     *         explicit GC requests must be denied; the flag is shared
     *         with {@link LxGcMonitoringInt} consumers
     */
    public boolean isExplicitGcDisabled();

    /**
     * Marks the start of a measurement scope around one unit of work
     * (task/batch).
     *
     * @param scopeId the scope identifier
     * @param threadId the worker thread the scope runs on
     * @return {@code true} when the scope was opened; an error
     *         {@link ProcessingResult} on invalid arguments or duplicate
     *         scope
     */
    public ProcessingResult<Boolean> beginScope(
        String scopeId,
        long threadId
    );

    /**
     * Closes a measurement scope opened by {@link #beginScope}.
     *
     * @param scopeId the scope identifier
     * @return {@code true} when the scope was closed; unknown scopeIds
     *         are reported as errors, never thrown
     */
    public ProcessingResult<Boolean> endScope(
        String scopeId
    );

    /**
     * Cooperative cleanup request at a named point; the implementation
     * applies the {@code PERF_CLEANUP_*} gates and degrades to
     * sweep+report when explicit GC is not permitted.
     *
     * @param cleanupPoint the named {@link CleanupPoint}
     * @param scopeId the owning scope, or {@code null} for global scope
     * @return {@code true} when the cleanup ran (possibly degraded);
     *         an error {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> requestCleanup(
        CleanupPoint cleanupPoint,
        String scopeId
    );

    /**
     * Registers an estimated temp resource owned by a scope; the
     * releasable action is invoked by sweeps — the registry tracks
     * estimates only and never frees memory itself.
     *
     * @param resourceId unique resource identifier
     * @param ownerScopeId the owning scope id
     * @param estimatedBytes estimated size in bytes
     * @param releasableAction invoked by sweeps to release the resource
     * @return {@code true} when registered; an error
     *         {@link ProcessingResult} on invalid arguments or duplicate
     *         id
     */
    public ProcessingResult<Boolean> registerTempResource(
        String resourceId,
        String ownerScopeId,
        long estimatedBytes,
        Runnable releasableAction
    );

    /**
     * Releases one registered temp resource.
     *
     * @param resourceId the resource identifier
     * @return {@code true} when released; unknown ids are errors
     */
    public ProcessingResult<Boolean> releaseTempResource(
        String resourceId
    );

    /**
     * Sweeps all unreferenced/expired temp resources across every scope.
     *
     * @return {@code true} when the sweep completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> sweepTempResources();

    /**
     * Sweeps temp resources owned by one scope only.
     *
     * @param scopeId the owning scope id
     * @return {@code true} when the sweep completed; an error
     *         {@link ProcessingResult} on failure or unknown scope
     */
    public ProcessingResult<Boolean> sweepTempResources(
        String scopeId
    );

    /**
     * @return {@code true} while the memory manager is running
     */
    public boolean isActive();
}
