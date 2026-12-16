package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// push-side callback of the adaptive directive channel (sections/08 §3.2) —
// implemented by the execution engine (scheduler/manager) and registered on
// LxAdaptivePolicyInt; invoked on the adaptive engine's thread, so
// implementations must return quickly and isolate their own failures
public interface LxAdaptiveDirectiveConsumerInt {

    // receives one emitted directive; the consumer re-clamps suggestedValue
    // through the composed formula before applying it
    public ProcessingResult<Boolean> onAdaptiveDirective(
        AdaptiveDirective directive
    );
}
