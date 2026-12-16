package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// GC-domain perf contract (sections/08 §2) — implemented by
// GcControllerModule; JVM-wide monitoring and explicit-GC request policy.
// GC events are never attributable to a specific task/workload — consumers
// get temporal correlation hints only.
public interface LxGcMonitoringInt {

    // rolling-window GC statistics snapshot (counts, durations, frequency,
    // pauses, reclaimed-bytes estimate)
    public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot();

    // evaluates whether an explicit GC request is permitted right now —
    // applies the PERF_EXPLICIT_GC_ENABLED / PERF_GC_AUTO_REQUEST_ENABLED
    // gates, DisableExplicitGC detection, cooldown and max-per-window
    // limits; every allow/deny decision is logged and metered
    public ProcessingResult<GcRequestDecision> evaluateGcRequest(
        GcRequestContext context
    );

    // true when the JVM runs with -XX:+DisableExplicitGC (or an equivalent
    // mechanism detected at startup) — explicit GC requests must be denied
    public boolean isExplicitGcDisabled();

    public boolean isActive();
}
