package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable bounded adjustment directive emitted by the adaptive policy
 * engine (sections/08 §3.2); {@code suggestedValue}'s unit is
 * target-dependent (count, percent, priority or delay millis);
 * {@code expiresAtNanos} prevents stale directives surviving state
 * recovery.
 *
 * @since 2.0.0-beta
 */
public final class AdaptiveDirective {

    // VARIABLES
    private final AdaptiveDirectiveTarget target;
    private final String scopeId;
    private final long suggestedValue;
    private final String reason;
    private final long expiresAtNanos;
    private final int priority;

    // CONSTRUCTORS
    public AdaptiveDirective(
        AdaptiveDirectiveTarget target,
        String scopeId,
        long suggestedValue,
        String reason,
        long expiresAtNanos,
        int priority
    ) {
        this.target = target;
        this.scopeId = scopeId;
        this.suggestedValue = suggestedValue;
        this.reason = reason;
        this.expiresAtNanos = expiresAtNanos;
        this.priority = priority;
    }

    // GETTERS
    public AdaptiveDirectiveTarget getTarget() { return this.target; }
    public String getScopeId() { return this.scopeId; }
    public long getSuggestedValue() { return this.suggestedValue; }
    public String getReason() { return this.reason; }
    public long getExpiresAtNanos() { return this.expiresAtNanos; }
    public int getPriority() { return this.priority; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("AdaptiveDirective [");

        sb.append("target=").append(this.target);
        sb.append(", scopeId=").append(this.scopeId);
        sb.append(", suggestedValue=").append(this.suggestedValue);
        sb.append(", reason=").append(this.reason);
        sb.append(", expiresAtNanos=").append(this.expiresAtNanos);
        sb.append(", priority=").append(this.priority);
        sb.append(']');

        return sb.toString();
    }
}
