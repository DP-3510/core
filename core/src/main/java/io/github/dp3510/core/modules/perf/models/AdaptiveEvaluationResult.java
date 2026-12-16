package io.github.dp3510.core.modules.perf.models;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own

/**
 * Immutable outcome of one {@code AdaptivePolicyEngine} evaluation
 * (sections/08 §3.4) — the emitted directives plus the oscillation-freeze
 * bookkeeping flags so the owning module can log the freeze transition
 * exactly once per trigger.
 *
 * @since 2.0.0-beta
 */
public final class AdaptiveEvaluationResult {

    // VARIABLES
    private final List<AdaptiveDirective> directives;
    private final boolean oscillationFreezeTriggered;
    private final boolean oscillationFreezeActive;

    // CONSTRUCTORS
    public AdaptiveEvaluationResult(
        List<AdaptiveDirective> directives,
        boolean oscillationFreezeTriggered,
        boolean oscillationFreezeActive
    ) {
        this.directives = Collections.unmodifiableList(
            new ArrayList<>(directives == null ? Collections.emptyList() : directives)
        );
        this.oscillationFreezeTriggered = oscillationFreezeTriggered;
        this.oscillationFreezeActive = oscillationFreezeActive;
    }

    // FACTORIES
    public static AdaptiveEvaluationResult empty() {
        return new AdaptiveEvaluationResult(null, false, false);
    }

    // GETTERS
    public List<AdaptiveDirective> getDirectives() { return this.directives; }
    public boolean isOscillationFreezeTriggered() { return this.oscillationFreezeTriggered; }
    public boolean isOscillationFreezeActive() { return this.oscillationFreezeActive; }
}
