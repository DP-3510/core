package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable input of one explicit-GC request evaluation
 * (sections/08 §2.2) — carries the readings the policy needs;
 * {@code cleanupPoint}/{@code scopeId} may be {@code null} for ad-hoc
 * requests that did not originate at a cleanup point.
 *
 * @since 2.0.0-beta
 */
public final class GcRequestContext {

    // VARIABLES
    private final int heapUsedPercent;
    private final long allocationRateBytesPerSec;
    private final CleanupPoint cleanupPoint;
    private final String scopeId;
    private final boolean automatic;

    // CONSTRUCTORS
    public GcRequestContext(
        int heapUsedPercent,
        long allocationRateBytesPerSec,
        CleanupPoint cleanupPoint,
        String scopeId,
        boolean automatic
    ) {
        this.heapUsedPercent = heapUsedPercent;
        this.allocationRateBytesPerSec = allocationRateBytesPerSec;
        this.cleanupPoint = cleanupPoint;
        this.scopeId = scopeId;
        this.automatic = automatic;
    }

    // GETTERS
    public int getHeapUsedPercent() { return this.heapUsedPercent; }
    public long getAllocationRateBytesPerSec() { return this.allocationRateBytesPerSec; }
    public CleanupPoint getCleanupPoint() { return this.cleanupPoint; }
    public String getScopeId() { return this.scopeId; }
    public boolean isAutomatic() { return this.automatic; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("GcRequestContext [");

        sb.append("heapUsedPercent=").append(this.heapUsedPercent);
        sb.append(", allocationRateBytesPerSec=").append(this.allocationRateBytesPerSec);
        sb.append(", cleanupPoint=").append(this.cleanupPoint);
        sb.append(", scopeId=").append(this.scopeId);
        sb.append(", automatic=").append(this.automatic);
        sb.append(']');

        return sb.toString();
    }
}
