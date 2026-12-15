package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// scheduler run-ordering bookkeeping state for one task run (sections/05
// §5.3) — QUEUED/RUNNING are live states, the remaining values mirror
// TaskRunOutcome terminal classifications; maintained by
// ExecutionSchedulerModule in a ConcurrentHashMap<String, TaskRunState>
public enum TaskRunState {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
    TERMINATED
}
