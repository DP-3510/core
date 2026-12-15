package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// global default failure-recovery policy for workload runs — stored on
// ExecutionModule.EXECUTION_MODULE_FAILURE_POLICY as the enum ordinal.
// FAIL_FAST: the first failed task-run cancels its sibling task-runs and the
// workload ends FAILED. CONTINUE_INDEPENDENT: the failed task-run is marked
// FAILED, siblings keep running, the workload completes with a partial-failure
// report. RETRY_ONCE: each failed task-run is retried exactly once with bounded
// backoff — never an infinite retry loop.
public enum ExecutionFailurePolicy {
    FAIL_FAST,
    CONTINUE_INDEPENDENT,
    RETRY_ONCE
}
