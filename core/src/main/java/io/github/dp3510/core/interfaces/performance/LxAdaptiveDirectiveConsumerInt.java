package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Push-side callback of the adaptive directive channel (sections/08 §3.2)
 * — implemented by the execution engine (scheduler/manager) and
 * registered on {@link LxAdaptivePolicyInt}; invoked on the adaptive
 * engine's thread, so implementations must return quickly and isolate
 * their own failures.
 *
 * @since 2.0.0-beta
 */
public interface LxAdaptiveDirectiveConsumerInt {

    /**
     * Receives one emitted directive; the consumer re-clamps
     * {@code suggestedValue} through the composed formula before
     * applying it.
     *
     * @param directive the emitted {@link AdaptiveDirective}
     * @return {@code true} when the directive was handled; an error
     *         {@link ProcessingResult} when it could not be applied
     */
    public ProcessingResult<Boolean> onAdaptiveDirective(
        AdaptiveDirective directive
    );
}
