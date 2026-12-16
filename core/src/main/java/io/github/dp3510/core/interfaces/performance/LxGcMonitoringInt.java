package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * GC-domain perf contract (sections/08 §2) — implemented by
 * {@code GcControllerModule}; JVM-wide monitoring and explicit-GC request
 * policy. GC events are never attributable to a specific task/workload —
 * consumers get temporal correlation hints only.
 *
 * @since 2.0.0-beta
 */
public interface LxGcMonitoringInt {

    /**
     * @return a rolling-window {@link GcStatsSnapshot} (counts, durations,
     *         frequency, pauses, reclaimed-bytes estimate); an error
     *         {@link ProcessingResult} when no data is available yet
     */
    public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot();

    /**
     * Evaluates whether an explicit GC request is permitted right now —
     * applies the {@code PERF_EXPLICIT_GC_ENABLED} /
     * {@code PERF_GC_AUTO_REQUEST_ENABLED} gates, DisableExplicitGC
     * detection, cooldown and max-per-window limits; every allow/deny
     * decision is logged and metered.
     *
     * @param context the {@link GcRequestContext} describing the request
     * @return the {@link GcRequestDecision}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<GcRequestDecision> evaluateGcRequest(
        GcRequestContext context
    );

    /**
     * @return {@code true} when the JVM runs with
     *         {@code -XX:+DisableExplicitGC} (or an equivalent mechanism
     *         detected at startup) — explicit GC requests must be denied
     */
    public boolean isExplicitGcDisabled();

    /**
     * @return {@code true} while the GC controller is running
     */
    public boolean isActive();
}
