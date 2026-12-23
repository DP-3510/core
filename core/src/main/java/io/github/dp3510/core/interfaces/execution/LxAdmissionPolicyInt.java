package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Polymorphic admission-control contract (lifecycle-hardening c-03):
 * consulted BEFORE any queue/slot/thread allocation so NEW work stops
 * being accepted while the runtime is degraded, instead of every
 * producer discovering exhaustion inside the worker pool. The default
 * implementation is {@code DefaultAdmissionPolicyModule}, registered
 * as a typed module and reachable through
 * {@code ModuleManager.getAdmissionPolicy()}; L1/L2 layers may
 * substitute their own policy through the standard typed-module
 * replace path.
 *
 * <p><b>Allocation-free contract:</b> {@link #evaluate} and
 * {@link #evaluateWithDefer} run on every submit/dispatch and MUST be
 * safe under heap exhaustion — they return the shared
 * {@link AdmissionDecision#ADMIT} singleton or a per-kind preallocated
 * {@link AdmissionDecision.AdmissionRejection} singleton, never
 * allocate, never log and never perform I/O. Internal failures are
 * reported through {@link #getLastPolicyFailure()} (allocation happens
 * only on the failure path, throttled), never by allocating inside
 * {@code evaluate}.
 *
 * <p><b>Never throws into the caller:</b> implementations catch their
 * own internal exceptions and convert them to the preallocated
 * {@code POLICY} rejection (fail-closed for non-control-plane work;
 * control-plane work still admits so an operator can always reach
 * gc/stats/shutdown).
 *
 * <p><b>Lock ordering:</b> evaluation runs BEFORE and OUTSIDE every
 * caller lock/monitor (the worker-pool acceptance monitor,
 * {@code INPUT_LOCK}, {@code OUTPUT_LOCK}, module locks). ADMIT-then-
 * state-flip is LEGAL — admission is a point-in-time snapshot, not a
 * lease. The bounded defer sleeps on the CALLING thread with NO lock
 * held; every poll iteration re-reads the degraded state, the core
 * lifecycle state and the thread interrupt flag — all allocation-free
 * volatile reads — so a lifecycle flip to SHUTTING_DOWN/TERMINATED or
 * FAILED wakes the defer on the next poll tick (poll interval &le;
 * 100 ms) instead of sleeping out the timeout. Implementations MUST
 * NOT call back into {@code WorkerPoolInt}, {@code ModuleManager}
 * mutation paths or logging while evaluating — read-only
 * volatile/field access only (same discipline as
 * {@code LxRegistryMutationGateInt}).
 *
 * @since 2.0.0
 */
public interface LxAdmissionPolicyInt {

    /**
     * @return the stable policy identifier (diagnostics only)
     */
    public String getPolicyId();

    /**
     * Point-in-time admission verdict. Evaluated BEFORE any
     * queue/slot/thread allocation, OUTSIDE every caller
     * lock/monitor. Allocation-free on EVERY path: returns the shared
     * {@link AdmissionDecision#ADMIT} singleton or a per-kind
     * preallocated {@link AdmissionDecision.AdmissionRejection}
     * singleton — NO {@link ProcessingResult} construction per call.
     * Never returns {@code null}, never throws into the caller.
     *
     * <p>This method NEVER waits: a PRESSURE-degraded deferable work
     * kind is rejected here; callers that may bounded-wait use
     * {@link #evaluateWithDefer}.
     *
     * @param context the immutable admission snapshot
     * @return the admission decision — never {@code null}
     */
    public AdmissionDecision evaluate(
        AdmissionContext context
    );

    /**
     * Optional bounded wait for PRESSURE-state deferral; the default
     * implementation returns {@link #evaluate} immediately.
     * Implementations that defer MUST honor
     * {@code RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS} as the max
     * wait and MUST be cancellation-aware: EVERY poll iteration
     * re-evaluates BOTH {@code Thread.currentThread().isInterrupted()}
     * AND the lifecycle state via
     * {@code ModuleManager.getCoreLifecycleState()} (or the injected
     * lifecycle seam) — a PRESSURE defer sleeping when shutdown begins
     * MUST wake on the lifecycle flip and return the SHUTTING_DOWN
     * rejection, not sleep out the timeout. The defer NEVER holds any
     * lock the interrupt path or the pool acceptance monitor needs.
     *
     * @param context the immutable admission snapshot
     * @return the admission decision — never {@code null}
     */
    public default AdmissionDecision evaluateWithDefer(
        AdmissionContext context
    ) {
        return evaluate(context);
    }

    /**
     * Diagnostics for the last policy-internal failure (policy bugs,
     * not rejections); allocation happens only on the failure path and
     * is throttled — never per call.
     *
     * @return the last recorded policy failure, or a success result
     *         when no failure has been recorded yet
     */
    public ProcessingResult<Boolean> getLastPolicyFailure();
}
