package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// engine-internal late-outcome audit sink bound to a WorkloadRun when it
// is force-finalized into ABANDONED (b-05). TaskRunExecutionSupport is a
// static utility with no manager reference, so the manager installs this
// callback on the run descriptor at finalize time; a zombie worker whose
// terminal-outcome claim loses delivers its observed outcome through it.
// The implementation performs the bounded-registry lookup itself — a
// lookup miss (cap-evicted or never-registered record) is logged as a
// WARNING, never dropped silently. Audit only: it must never re-fire
// onTaskRunFinished/onWorkloadFinished.
@FunctionalInterface
public interface AbandonedRunAuditInt {

    /**
     * Records one zombie-observed late task outcome against the run this
     * audit was bound to.
     *
     * @param outcome the observed late outcome (never {@code null} from
     *        engine call sites; implementations must still tolerate it)
     */
    public void recordLateOutcome(
        AbandonedRunRecord.LateTaskOutcome outcome
    );
}
