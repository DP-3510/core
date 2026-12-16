package io.github.dp3510.core.modules.perf.models;
// java
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;

/**
 * Immutable per-workload runtime performance profile
 * (sections/07 §4) — carries performance INTENT (hints), never policy;
 * the execution resolver composes it with task/workload config, core
 * defaults and the app-level perf ceilings via
 * {@code applyComposedClamp}. Value object: same fields always produce
 * an equal profile. This is the built-in implementation of
 * {@link LxWorkloadPerformanceProfileInt}.
 *
 * @since 2.0.0-beta
 */
public final class WorkloadPerformanceProfile implements LxWorkloadPerformanceProfileInt {

    // VARIABLES
    private final String workloadId;
    private final String taskId;
    private final String displayName;
    private final int requestedBatchSize;
    private final int requestedConcurrency;
    private final int requestedWorkerPriority;
    private final long memoryBudgetBytes;
    private final long expectedElementsPerCycle;
    private final Map<String, String> metricLabels;

    // CONSTRUCTORS
    public WorkloadPerformanceProfile(
        String workloadId,
        String taskId,
        String displayName,
        int requestedBatchSize,
        int requestedConcurrency,
        int requestedWorkerPriority,
        long memoryBudgetBytes,
        long expectedElementsPerCycle,
        Map<String, String> metricLabels
    ) {
        this.workloadId = workloadId;
        this.taskId = taskId;
        this.displayName = displayName;
        this.requestedBatchSize = requestedBatchSize;
        this.requestedConcurrency = requestedConcurrency;
        this.requestedWorkerPriority = requestedWorkerPriority;
        this.memoryBudgetBytes = memoryBudgetBytes;
        this.expectedElementsPerCycle = expectedElementsPerCycle;
        this.metricLabels = Collections.unmodifiableMap(
            new LinkedHashMap<>(metricLabels == null ? Collections.emptyMap() : metricLabels)
        );
    }

    // FACTORIES
    // built-in fallback profile — every hint unspecified, resolution falls
    // through to app-level ceilings (sections/07 §4 resolution order)
    public static WorkloadPerformanceProfile defaults(
        String workloadId
    ) {
        return defaults(workloadId, null);
    }

    public static WorkloadPerformanceProfile defaults(
        String workloadId,
        String taskId
    ) {
        return new WorkloadPerformanceProfile(
            workloadId,
            taskId,
            null,
            0,
            0,
            0,
            0,
            0,
            null
        );
    }

    // GETTERS & SETTERS
    public String getWorkloadId() { return this.workloadId; }
    public String getTaskId() { return this.taskId; }
    public String getDisplayName() { return this.displayName; }
    public int getRequestedBatchSize() { return this.requestedBatchSize; }
    public int getRequestedConcurrency() { return this.requestedConcurrency; }
    public int getRequestedWorkerPriority() { return this.requestedWorkerPriority; }
    public long getMemoryBudgetBytes() { return this.memoryBudgetBytes; }
    public long getExpectedElementsPerCycle() { return this.expectedElementsPerCycle; }
    public Map<String, String> getMetricLabels() { return this.metricLabels; }

    // OTHER
    // composed-clamp primitive (sections/07 §4): every limit-type perf value
    // resolves as min(executionCeiling, perfCeiling, request); non-positive
    // inputs mean unconstrained/unspecified and normalize to MAX_VALUE
    // before the min, so app-level ceilings always win over profile hints.
    // The strictest plane wins — no plane can raise another's ceiling.
    // Returns MAX_VALUE when every input is unconstrained.
    public static int applyComposedClamp(
        int executionCeiling,
        int perfCeiling,
        int requestedValue
    ) {
        return Math.min(
            Math.min(normalizeLimit(executionCeiling), normalizeLimit(perfCeiling)),
            normalizeLimit(requestedValue)
        );
    }

    public static long applyComposedClamp(
        long executionCeiling,
        long perfCeiling,
        long requestedValue
    ) {
        return Math.min(
            Math.min(normalizeLimit(executionCeiling), normalizeLimit(perfCeiling)),
            normalizeLimit(requestedValue)
        );
    }

    // value equality over every profile field — same hints must produce
    // equal profiles wherever the profile is compared or cached
    public boolean equals(
        Object other
    ) {
        if (this == other)
            return true;

        if (!(other instanceof WorkloadPerformanceProfile))
            return false;

        WorkloadPerformanceProfile that = (WorkloadPerformanceProfile) other;

        return (this.workloadId == null ? that.workloadId == null : this.workloadId.equals(that.workloadId)) &&
            (this.taskId == null ? that.taskId == null : this.taskId.equals(that.taskId)) &&
            (this.displayName == null ? that.displayName == null : this.displayName.equals(that.displayName)) &&
            this.requestedBatchSize == that.requestedBatchSize &&
            this.requestedConcurrency == that.requestedConcurrency &&
            this.requestedWorkerPriority == that.requestedWorkerPriority &&
            this.memoryBudgetBytes == that.memoryBudgetBytes &&
            this.expectedElementsPerCycle == that.expectedElementsPerCycle &&
            this.metricLabels.equals(that.metricLabels);
    }

    public int hashCode() {
        int result = 1;

        result = 31 * result + (this.workloadId == null ? 0 : this.workloadId.hashCode());
        result = 31 * result + (this.taskId == null ? 0 : this.taskId.hashCode());
        result = 31 * result + (this.displayName == null ? 0 : this.displayName.hashCode());
        result = 31 * result + this.requestedBatchSize;
        result = 31 * result + this.requestedConcurrency;
        result = 31 * result + this.requestedWorkerPriority;
        result = 31 * result + (int) (this.memoryBudgetBytes ^ (this.memoryBudgetBytes >>> 32));
        result = 31 * result + (int) (this.expectedElementsPerCycle ^ (this.expectedElementsPerCycle >>> 32));
        result = 31 * result + this.metricLabels.hashCode();

        return result;
    }

    public String toString() {
        StringBuilder sb = new StringBuilder("WorkloadPerformanceProfile [");

        sb.append("workloadId=").append(this.workloadId);
        sb.append(", taskId=").append(this.taskId);
        sb.append(", displayName=").append(this.displayName);
        sb.append(", requestedBatchSize=").append(this.requestedBatchSize);
        sb.append(", requestedConcurrency=").append(this.requestedConcurrency);
        sb.append(", requestedWorkerPriority=").append(this.requestedWorkerPriority);
        sb.append(", memoryBudgetBytes=").append(this.memoryBudgetBytes);
        sb.append(", expectedElementsPerCycle=").append(this.expectedElementsPerCycle);
        sb.append(", metricLabels=").append(this.metricLabels);
        sb.append(']');

        return sb.toString();
    }

    // TOOLS
    private static int normalizeLimit(
        int value
    ) {
        if (value <= 0)
            return Integer.MAX_VALUE;

        return value;
    }

    private static long normalizeLimit(
        long value
    ) {
        if (value <= 0)
            return Long.MAX_VALUE;

        return value;
    }
}
