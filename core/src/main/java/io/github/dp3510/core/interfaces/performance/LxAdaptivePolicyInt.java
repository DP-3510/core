package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.List;

// adaptive-policy perf contract (sections/08 §3) — implemented by
// AdaptivePolicyEngineModule; emits bounded adjustment directives that the
// execution engine applies. perf-module never mutates engine internals —
// suggestedValues are pre-clamped by perf ceilings and re-clamped by the
// EXE-05 resolver at apply time.
public interface LxAdaptivePolicyInt {

    // pull API — directives currently active for a scope; scopeId null or
    // empty selects global-scope directives; expired directives are never
    // returned
    public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(
        String scopeId
    );

    // push API — registers the engine-side consumer that receives emitted
    // directives; passing null clears the registration; at most one
    // consumer is supported
    public ProcessingResult<Boolean> registerDirectiveConsumer(
        LxAdaptiveDirectiveConsumerInt consumer
    );

    public boolean isActive();
}
