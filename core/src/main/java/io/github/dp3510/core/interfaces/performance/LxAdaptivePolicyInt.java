package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.List;

/**
 * Adaptive-policy perf contract (sections/08 §3) — implemented by
 * {@code AdaptivePolicyEngineModule}; emits bounded adjustment directives
 * that the execution engine applies. The perf module never mutates engine
 * internals — suggestedValues are pre-clamped by perf ceilings and
 * re-clamped by the execution resolver at apply time.
 *
 * @since 2.0.0-beta
 */
public interface LxAdaptivePolicyInt {

    /**
     * Pull API — directives currently active for a scope;
     * {@code scopeId} {@code null} or empty selects global-scope
     * directives; expired directives are never returned.
     *
     * @param scopeId the scope to query, or {@code null}/empty for global
     * @return the active {@link AdaptiveDirective}s; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(
        String scopeId
    );

    /**
     * Push API — registers the engine-side consumer that receives emitted
     * directives; passing {@code null} clears the registration; at most
     * one consumer is supported.
     *
     * @param consumer the {@link LxAdaptiveDirectiveConsumerInt} to
     *        register, or {@code null} to clear
     * @return {@code true} when the registration was applied
     */
    public ProcessingResult<Boolean> registerDirectiveConsumer(
        LxAdaptiveDirectiveConsumerInt consumer
    );

    /**
     * @return {@code true} while the adaptive engine is running
     */
    public boolean isActive();
}
