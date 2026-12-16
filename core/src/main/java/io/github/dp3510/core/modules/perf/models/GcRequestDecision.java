package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable verdict of one explicit-GC request evaluation
 * (sections/08 §2.2) — every allow/deny decision is logged and metered by
 * the implementation; {@code reason} is a human-readable explanation of
 * the verdict.
 *
 * @since 2.0.0-beta
 */
public final class GcRequestDecision {

    // VARIABLES
    private final boolean allowed;
    private final String reason;

    // CONSTRUCTORS
    private GcRequestDecision(
        boolean allowed,
        String reason
    ) {
        this.allowed = allowed;
        this.reason = reason;
    }

    // FACTORIES
    public static GcRequestDecision allow(
        String reason
    ) {
        return new GcRequestDecision(true, reason);
    }

    public static GcRequestDecision deny(
        String reason
    ) {
        return new GcRequestDecision(false, reason);
    }

    // GETTERS
    public boolean isAllowed() { return this.allowed; }
    public String getReason() { return this.reason; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("GcRequestDecision [");

        sb.append("allowed=").append(this.allowed);
        sb.append(", reason=").append(this.reason);
        sb.append(']');

        return sb.toString();
    }
}
