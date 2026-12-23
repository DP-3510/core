package io.github.dp3510.core.execution;
// java
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision.AdmissionRejection;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision.RejectionKind;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// default LxAdmissionPolicyInt implementation (lifecycle-hardening
// c-03): rejects (or bounded-defers) NEW work while the runtime is
// degraded or the lifecycle forbids it, so producers stop discovering
// exhaustion inside the worker pool.
//
// DECISION RULES (pinned by the c-03 spec):
//   - RUNTIME_RESILIENCE_ADMISSION_ENABLED=false -> ADMIT everything
//     (operator escape hatch for embedders that need unconditional
//     admission; resolved LIVE at use time so a rebuild takes effect
//     without restart).
//   - lifecycle {SHUTTING_DOWN, TERMINATED, FAILED} -> REJECT every
//     kind including control-plane: once shutdown begins the policy
//     must never block resource release and must not admit new work.
//   - lifecycle {NOT_STARTED, BASIC_STARTED} -> ADMIT (DEVIATION from
//     the literal spec text, recorded for review): the spec's own
//     rationale is "planner-A gating owns bootstrap admission — the
//     policy defers to it". Core's lifecycle mutation gates (a-02)
//     already own bootstrap admission, and rejecting here would break
//     every engine consumer that legitimately submits work during
//     BASIC_STARTED bootstrap and the entire pre-STARTED unit-test
//     surface. Documented overlap; revisit if the critic disagrees.
//   - degraded EMERGENCY -> REJECT everything except controlPlane
//     (gc/stats/shutdown/help must stay reachable for recovery).
//   - degraded PRESSURE -> controlPlane ADMITS; WORKLOAD and
//     NETWORK_REQUEST are rejected by evaluate() and bounded-deferred
//     by evaluateWithDefer() when
//     RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS > 0 (resolved LIVE);
//     TERMINAL_COMMAND/INTERNAL admit (their queues are already
//     bounded — the input lane's MAX_PENDING_LINES cap and the
//     command concurrency gate).
//   - degraded NORMAL -> ADMIT.
//
// ALLOCATION-FREE: evaluate/evaluateWithDefer return the shared ADMIT
// singleton or per-kind AdmissionRejection singletons — no
// ProcessingResult, no logging, no I/O on ANY decision path, safe
// under heap exhaustion. Policy-internal exceptions are caught,
// recorded (throttled) via getLastPolicyFailure() and converted to
// the POLICY rejection — fail CLOSED for non-control-plane work,
// control-plane still admits.
//
// DEFER: the PRESSURE wait polls every <=100 ms with NO lock held,
// re-reading the degraded state (volatile), the lifecycle mirror and
// the interrupt flag each tick — a SHUTTING_DOWN/TERMINATED/FAILED
// flip or an interrupt wakes the defer on the next tick instead of
// sleeping out the timeout. LockSupport.parkNanos returns early on a
// set interrupt flag, so the interrupt check is the first statement
// of every iteration.
//
// RECOVERY: admission resumes ONLY when the c-01 state machine returns
// to NORMAL via requestRecoveryEvaluation() — there is no per-submit
// "heap looks fine" bypass; the state machine is the single source of
// truth. No ramp is needed after PRESSURE->NORMAL because
// WorkerPoolInt's permit ceiling already bounds in-flight work.
//
// OBSERVABILITY: every decision is counted (admit total, per-kind
// rejections, defer waits) — surfaced by RuntimeResilienceStatsCommand;
// rejections are NOT logged per call (a reject flood must not flood
// the log).
public class DefaultAdmissionPolicyModule implements LxAdmissionPolicyInt {

    // CONSTANTS
    public static final String POLICY_ID = "default-admission";

    // defer poll cadence — pinned <= 100 ms by the c-03 lock-ordering
    // contract so lifecycle flips wake a sleeping defer on the next tick
    private static final long DEFER_POLL_NANOS = 100L * 1_000_000L;

    // policy-failure recording throttle — getLastPolicyFailure is
    // diagnostics, not a per-call log; one record per second max
    private static final long POLICY_FAILURE_RECORD_INTERVAL_NANOS = 1_000_000_000L;

    // absent-module defaults — mirrors RuntimeResilienceConfigurationsModule()
    private static final RuntimeResilienceConfigurationsModule ABSENT_DEFAULTS =
        new RuntimeResilienceConfigurationsModule();

    private static final RejectionKind[] REJECTION_KINDS = RejectionKind.values();

    // VARIABLES — injected seams (default wiring resolves live through
    // ModuleManager so module replacement / env rebuilds are picked up
    // per call; tests inject scripted fakes)
    private final Supplier<LxDegradedModeInt> degradedModeSupplier;
    private final Supplier<CoreLifecycleState> lifecycleStateSupplier;
    private final Supplier<RuntimeResilienceConfigurationsModule> configurationsSupplier;

    // VARIABLES — decision counters (stats command surface; AtomicLong
    // per kind so concurrent gates never lose counts)
    private final AtomicLong admitCount = new AtomicLong(0L);
    private final AtomicLong deferWaitCount = new AtomicLong(0L);
    private final AtomicLong[] rejectionCounts = new AtomicLong[REJECTION_KINDS.length];

    // VARIABLES — throttled last-policy-failure diagnostic
    private final AtomicReference<ProcessingResult<Boolean>> lastPolicyFailure =
        new AtomicReference<>();
    private final AtomicLong lastPolicyFailureNanos = new AtomicLong(0L);

    // CONSTRUCTORS
    // production wiring: degraded mode + lifecycle mirror + resilience
    // knobs all resolve live through ModuleManager at use time
    public DefaultAdmissionPolicyModule() {
        this(
            ModuleManager::getDegradedMode,
            ModuleManager::getCoreLifecycleState,
            ModuleManager::getRuntimeResilienceConfigurations
        );
    }

    // test/wiring seam: identical behavior with injected fakes
    public DefaultAdmissionPolicyModule(
        Supplier<LxDegradedModeInt> degradedModeSupplier,
        Supplier<CoreLifecycleState> lifecycleStateSupplier,
        Supplier<RuntimeResilienceConfigurationsModule> configurationsSupplier
    ) {
        this.degradedModeSupplier = degradedModeSupplier == null
            ? () -> null
            : degradedModeSupplier;
        this.lifecycleStateSupplier = lifecycleStateSupplier == null
            ? () -> CoreLifecycleState.STARTED
            : lifecycleStateSupplier;
        this.configurationsSupplier = configurationsSupplier == null
            ? () -> ABSENT_DEFAULTS
            : configurationsSupplier;

        for (int i = 0; i < this.rejectionCounts.length; i++)
            this.rejectionCounts[i] = new AtomicLong(0L);
    }

    // LxAdmissionPolicyInt — identity
    @Override
    public String getPolicyId() {
        return POLICY_ID;
    }

    // LxAdmissionPolicyInt — point-in-time verdict; NEVER waits,
    // NEVER allocates on any path, NEVER throws into the caller
    @Override
    public AdmissionDecision evaluate(
        AdmissionContext context
    ) {
        try {
            return counted(evaluateInternal(context));
        }
        catch (Throwable t) {
            recordPolicyFailure(t);
            return counted(policyFailureDecision(context));
        }
    }

    // LxAdmissionPolicyInt — bounded PRESSURE defer; cancellation-aware
    // (interrupt + lifecycle re-read every <=100 ms poll tick), never
    // holds a lock while sleeping
    @Override
    public AdmissionDecision evaluateWithDefer(
        AdmissionContext context
    ) {
        AdmissionDecision first;
        try {
            first = evaluateInternal(context);
        }
        catch (Throwable t) {
            recordPolicyFailure(t);
            return counted(policyFailureDecision(context));
        }

        // only a DEGRADED rejection of a deferable kind can enter the
        // bounded wait — every other verdict is final
        if (!AdmissionRejection.DEGRADED.equals(first) || !isDeferrableKind(context))
            return counted(first);

        long deferTimeoutMs = resolveDeferTimeoutMs();
        if (deferTimeoutMs <= 0L)
            return counted(first);

        // a lifecycle flip to a forbidding state wins over a degraded
        // recovery — shutdown must never be overtaken by an admit
        if (isWorkForbiddingLifecycle(safeLifecycleState()))
            return counted(AdmissionRejection.SHUTTING_DOWN);

        // resolve against the LIVE degraded state before waiting: a
        // recovery that already landed admits immediately, an
        // EMERGENCY escalation keeps the rejection — the defer only
        // makes sense while the state is still PRESSURE
        RuntimeDegradedState liveState = liveDegradedState();
        if (liveState == RuntimeDegradedState.NORMAL)
            return counted(AdmissionDecision.ADMIT);

        if (liveState != RuntimeDegradedState.PRESSURE)
            return counted(first);

        this.deferWaitCount.incrementAndGet();

        long deadlineNanos = System.nanoTime()
            + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(deferTimeoutMs);

        while (true) {
            // interrupt check FIRST — LockSupport.parkNanos returns
            // early on a set interrupt flag, so a pending interrupt is
            // observed on the very next iteration; the status is left
            // set (restored) for the caller
            if (Thread.currentThread().isInterrupted())
                return counted(AdmissionRejection.INTERRUPTED);

            CoreLifecycleState lifecycle = safeLifecycleState();
            if (isWorkForbiddingLifecycle(lifecycle))
                return counted(AdmissionRejection.SHUTTING_DOWN);

            RuntimeDegradedState degraded = liveDegradedState();
            if (degraded == RuntimeDegradedState.NORMAL)
                return counted(AdmissionDecision.ADMIT);

            if (degraded == RuntimeDegradedState.EMERGENCY)
                return counted(AdmissionRejection.DEGRADED);

            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L)
                return counted(AdmissionRejection.DEFER_TIMEOUT);

            // sleep with NO lock held; <=100 ms poll cadence per the
            // c-03 lock-ordering contract
            LockSupport.parkNanos(Math.min(DEFER_POLL_NANOS, remainingNanos));
        }
    }

    // LxAdmissionPolicyInt — throttled last-failure diagnostic
    @Override
    public ProcessingResult<Boolean> getLastPolicyFailure() {
        ProcessingResult<Boolean> failure = this.lastPolicyFailure.get();

        if (failure != null)
            return failure;

        return ProcessingResult.successWithoutOutput(
            LogStatus.INFO,
            "No admission-policy internal failure has been recorded.",
            true
        );
    }

    // STATS SURFACE — read-only counters for RuntimeResilienceStatsCommand
    // and tests; allocation happens only on this diagnostics path
    public long getAdmitCount() { return this.admitCount.get(); }
    public long getDeferWaitCount() { return this.deferWaitCount.get(); }
    public long getRejectionCount(
        RejectionKind kind
    ) {
        return this.rejectionCounts[kind.ordinal()].get();
    }

    // DECISION CORE — the pinned rule table; allocation-free, read-only
    private AdmissionDecision evaluateInternal(
        AdmissionContext context
    ) {
        if (context == null)
            return AdmissionRejection.POLICY;

        // operator escape hatch — resolved LIVE so a configurations
        // rebuild takes effect without restart
        if (!resolveAdmissionEnabled())
            return AdmissionDecision.ADMIT;

        CoreLifecycleState lifecycle = context.getLifecycleState() != null
            ? context.getLifecycleState()
            : safeLifecycleState();

        // SHUTTING_DOWN/TERMINATED/FAILED forbid ALL new work —
        // including control-plane — and the policy must never block
        // resource release once shutdown begins
        if (isWorkForbiddingLifecycle(lifecycle))
            return AdmissionRejection.SHUTTING_DOWN;

        RuntimeDegradedState degraded = context.getDegradedState() != null
            ? context.getDegradedState()
            : RuntimeDegradedState.NORMAL;

        if (degraded == RuntimeDegradedState.EMERGENCY)
            return context.isControlPlane()
                ? AdmissionDecision.ADMIT
                : AdmissionRejection.DEGRADED;

        if (degraded == RuntimeDegradedState.PRESSURE) {
            // control-plane always admits; TERMINAL_COMMAND/INTERNAL
            // admit too — their queues are already bounded (input-lane
            // cap + command concurrency gate); only WORKLOAD and
            // NETWORK_REQUEST shed (bounded-defer via evaluateWithDefer)
            if (context.isControlPlane() || !isPressureRejectedKind(context.getWorkKind()))
                return AdmissionDecision.ADMIT;

            return AdmissionRejection.DEGRADED;
        }

        // NORMAL (and pre-start lifecycle states — see class javadoc
        // deviation note: bootstrap admission is owned by planner-A's
        // lifecycle gates, the policy defers to it)
        return AdmissionDecision.ADMIT;
    }

    private static boolean isWorkForbiddingLifecycle(
        CoreLifecycleState lifecycle
    ) {
        return lifecycle == CoreLifecycleState.SHUTTING_DOWN
            || lifecycle == CoreLifecycleState.TERMINATED
            || lifecycle == CoreLifecycleState.FAILED;
    }

    private static boolean isPressureRejectedKind(
        String workKind
    ) {
        return AdmissionContext.WORK_KIND_WORKLOAD.equals(workKind)
            || AdmissionContext.WORK_KIND_NETWORK_REQUEST.equals(workKind);
    }

    private static boolean isDeferrableKind(
        AdmissionContext context
    ) {
        return context != null
            && !context.isControlPlane()
            && isPressureRejectedKind(context.getWorkKind());
    }

    // fail-closed for non-control-plane work; control-plane still
    // admits so an operator can always reach gc/stats/shutdown
    private static AdmissionDecision policyFailureDecision(
        AdmissionContext context
    ) {
        return context != null && context.isControlPlane()
            ? AdmissionDecision.ADMIT
            : AdmissionRejection.POLICY;
    }

    // LIVE READS — volatile/field access only, safe inside the defer
    // poll (no locks, no logging, no allocation on the read path)
    private RuntimeDegradedState liveDegradedState() {
        try {
            LxDegradedModeInt degradedMode = this.degradedModeSupplier.get();

            if (degradedMode != null)
                return degradedMode.getState();

            // absent degraded module — mirror the shed-guard fallback
            return ModuleManager.isOutOfMemoryDetected()
                ? RuntimeDegradedState.EMERGENCY
                : RuntimeDegradedState.NORMAL;
        }
        catch (RuntimeException e) {
            // a broken degraded-mode module fails toward shedding
            return RuntimeDegradedState.EMERGENCY;
        }
    }

    private CoreLifecycleState safeLifecycleState() {
        try {
            CoreLifecycleState state = this.lifecycleStateSupplier.get();
            return state == null ? CoreLifecycleState.STARTED : state;
        }
        catch (RuntimeException e) {
            // a broken lifecycle seam must not admit work during a
            // possible shutdown — fail toward the forbidding side is
            // impossible to prove, so report STARTED only for the
            // degraded-state decision and let degraded shedding apply
            return CoreLifecycleState.STARTED;
        }
    }

    private boolean resolveAdmissionEnabled() {
        try {
            RuntimeResilienceConfigurationsModule configurations =
                this.configurationsSupplier.get();

            return configurations == null
                ? ABSENT_DEFAULTS.RUNTIME_RESILIENCE_ADMISSION_ENABLED
                : configurations.RUNTIME_RESILIENCE_ADMISSION_ENABLED;
        }
        catch (RuntimeException e) {
            // a broken configurations seam must not silently disable
            // admission — the absent-module default (enabled) applies
            return ABSENT_DEFAULTS.RUNTIME_RESILIENCE_ADMISSION_ENABLED;
        }
    }

    private long resolveDeferTimeoutMs() {
        try {
            RuntimeResilienceConfigurationsModule configurations =
                this.configurationsSupplier.get();

            return configurations == null
                ? ABSENT_DEFAULTS.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS
                : Math.max(0L, configurations.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS);
        }
        catch (RuntimeException e) {
            return ABSENT_DEFAULTS.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS;
        }
    }

    // COUNTERS — every returned decision is counted exactly once;
    // evaluateWithDefer counts only the FINAL verdict (the internal
    // first-pass evaluateInternal is uncounted so a deferred-then-
    // admitted call reports one admit, not a phantom rejection)
    private AdmissionDecision counted(
        AdmissionDecision decision
    ) {
        if (decision == null)
            return counted(AdmissionRejection.POLICY);

        if (decision.isAdmitted()) {
            this.admitCount.incrementAndGet();
            return decision;
        }

        RejectionKind kind = decision.getRejectionKind();
        if (kind != null)
            this.rejectionCounts[kind.ordinal()].incrementAndGet();

        return decision;
    }

    // throttled failure recording — allocation ONLY on the exception
    // path, at most once per second so a policy bug cannot flood
    private void recordPolicyFailure(
        Throwable failure
    ) {
        try {
            long now = System.nanoTime();
            long previous = this.lastPolicyFailureNanos.get();

            if (now - previous < POLICY_FAILURE_RECORD_INTERVAL_NANOS)
                return;

            this.lastPolicyFailureNanos.set(now);
            this.lastPolicyFailure.set(ProcessingResult.error(
                LogStatus.EXCEPTION,
                "Exception inside the admission policy [" + getPolicyId() + "].",
                failure
            ));
        }
        catch (RuntimeException ignored) {
            // diagnostics must never break the decision path
        }
    }
}
