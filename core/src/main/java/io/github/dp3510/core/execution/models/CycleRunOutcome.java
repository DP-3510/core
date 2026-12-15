package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// cycle loop result — richer than boolean so cancel/terminate/fail stay
// distinguishable from normal completion
public enum CycleRunOutcome {
    COMPLETED,
    CANCELLED,
    TERMINATED,
    FAILED
}
