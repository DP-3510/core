package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// memory-domain perf contract (sections/08 §1) — implemented by
// MemoryManagerModule; consumers are the execution engine (scope markers +
// cleanup points), the stats display, and the adaptive engine. Memory/GC
// POLICY lives here and on LxGcMonitoringInt — never in the execution
// config plane (Core orchestrates, perf-module owns policies).
public interface LxMemoryManagementInt {

    // current pressure state of the last completed sample
    public ProcessingResult<MemoryPressureState> fetchPressureState();

    // latest completed MXBean capture sample (heap/non-heap/direct/per-pool
    // breakdown + allocation rate); quiet-path read — safe to poll every
    // sample interval; error until the first sample completes
    public ProcessingResult<MemorySample> fetchLatestSample();

    // true when the JVM runs with -XX:+DisableExplicitGC (detected once at
    // startup from RuntimeMXBean input arguments; non-flag mechanisms such
    // as agents are a documented limitation); explicit GC requests must be
    // denied — the flag is shared with LxGcMonitoringInt consumers
    public boolean isExplicitGcDisabled();

    // marks the start of a measurement scope around one unit of work
    // (task/batch); threadId is the worker thread the scope runs on
    public ProcessingResult<Boolean> beginScope(
        String scopeId,
        long threadId
    );

    // closes a measurement scope opened by beginScope; unknown scopeIds
    // are reported as errors, never thrown
    public ProcessingResult<Boolean> endScope(
        String scopeId
    );

    // cooperative cleanup request at a named point; the implementation
    // applies the PERF_CLEANUP_* gates and degrades to sweep+report when
    // explicit GC is not permitted; scopeId may be null for global scope
    public ProcessingResult<Boolean> requestCleanup(
        CleanupPoint cleanupPoint,
        String scopeId
    );

    // registers an estimated temp resource owned by a scope; the releasable
    // action is invoked by sweeps — the registry tracks estimates only and
    // never frees memory itself
    public ProcessingResult<Boolean> registerTempResource(
        String resourceId,
        String ownerScopeId,
        long estimatedBytes,
        Runnable releasableAction
    );

    // releases one registered temp resource; unknown ids are errors
    public ProcessingResult<Boolean> releaseTempResource(
        String resourceId
    );

    // sweeps all unreferenced/expired temp resources across every scope
    public ProcessingResult<Boolean> sweepTempResources();

    // sweeps temp resources owned by one scope only
    public ProcessingResult<Boolean> sweepTempResources(
        String scopeId
    );

    public boolean isActive();
}
