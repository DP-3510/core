package io.github.dp3510.core.execution;
// java
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;

// bounded worker pool + global concurrency permit gate (sections/05 §5.3) —
// the only WorkerPoolInt implementation. Backed by a manually constructed
// ThreadPoolExecutor (core == max == composed ceiling) over a bounded
// PriorityAwareWorkerQueue (adaptive-policy-targets s3 — 10 FIFO lanes +
// shared capacity + time-based aging; EXECUTION_MODULE_QUEUE_CAPACITY
// bound, EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS aging step — both
// latched at construction);
// the ThreadFactory
// produces DAEMON threads named execution-worker-<poolId>-<n> so engine
// workers can never pin JVM exit (T-0002 lesson). Permits are counting
// units on a Semaphore sized to the boot ceiling; acquirePermit re-reads
// LxPerformanceConstraintsInt LIVE via ModuleManager.requireModule at every
// acquisition so tightened perf ceilings block NEW acquisitions immediately
// while already-granted permits are never revoked (tighten-only mid-run).
// Cancellation is cooperative: the wait loop checkpoints the owner token
// (registered via registerOwnerToken) and parks in <= PERMIT_WAIT_SLICE_MS
// slices, returning a WARNING result on cancel/interrupt/shutdown.
//
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk drains the pool on NON-exiting shutdowns. Only pools
// registered as WorkerPoolInt typed modules (the manager-owned pool) are
// discovered — a consumer-built pool that was never registered is
// unmanaged and the walk cannot reach it (EXTERNAL-by-omission; see the
// shutdown() javadoc note on WorkerPoolInt).
public class ExecutionWorkerPoolModule implements WorkerPoolInt, LxTeardownInt {

    // CONSTANTS
    private static final long PERMIT_WAIT_SLICE_MILLIS = 50L;
    private static final String DEFAULT_POOL_ID = "default";
    // adaptive-policy-targets s3 — WORKER_PRIORITY queue semantics:
    // level 1..10 (Thread priority scale), <=0/absent -> default lane 5
    // (NORM); aging step = +1 effective level per this much QUEUE WAIT,
    // so a level-1 entry is promoted to effective 10 after
    // 9 x step (~4.5 s starvation bound at the 500 ms default).
    // s6: the step is the EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS
    // knob latched from ExecutionModule at pool construction (same
    // lifecycle as EXECUTION_MODULE_QUEUE_CAPACITY — worker-pool
    // rebuild or restart, NOT hot-swappable)
    private static final int DEFAULT_PRIORITY_LEVEL = 5;
    // b-05 — fixed safety bound on the abandoned-owner tracking set
    // (same discipline as ExecutionMetricsRegistryModule.
    // MAX_TRACKED_SCOPES): permits granted-not-yet-released per owner,
    // owners declared abandoned by force-finalize, and the leaked-unit
    // gauge. Bounded by O(distinct live owners) plus at most this cap of
    // abandoned owners — oldest abandoned mark evicted first (FIFO via
    // abandonedOwnerOrder); an evicted owner's still-held units revert
    // to ordinary held accounting (still counted by the semaphore math,
    // just no longer inside the leaked gauge)
    private static final int MAX_TRACKED_ABANDONED_OWNERS = 4096;
    private static final LxPerformanceConstraintsInt UNCONSTRAINED_PERFORMANCE_CONSTRAINTS =
        new UnconstrainedPerformanceConstraints();

    // VARIABLES
    private final String poolId;
    private final ExecutionModule executionModule;
    private final int poolCeiling;
    private final int queueCapacity;
    private final Semaphore permits;
    private final ThreadPoolExecutor executor;
    private final Object permitGate;
    private final ConcurrentHashMap<String, LxCancellationTokenInt> ownerTokens;
    // b-05 leaked-permit accounting — ownerId -> granted-not-yet-
    // released semaphore units; mutated only inside permitGate so the
    // grant/release/abandon-mark sections stay atomic against each
    // other. Bounded by O(distinct live owners): zero-count entries are
    // removed on release/unregister
    private final ConcurrentHashMap<String, AtomicInteger> heldUnitsByOwner;
    private final Set<String> abandonedOwners;
    private final ConcurrentLinkedQueue<String> abandonedOwnerOrder;
    // gauge: sum of held units belonging to abandoned owners still
    // held — the permanently-reduced ceiling contribution of zombie
    // workers; self-heals as stragglers finally release their permits
    private final AtomicLong leakedPermitUnits;
    private final AtomicBoolean shutdownFlag;
    private final AtomicLong permitSequence;
    private final boolean permitWaitEnabled;
    private final long permitWaitMillis;
    // adaptive-policy-targets s5 — SCHEDULING_DELAY diagnostics: count of
    // tasks that actually parked for a directive delay and the summed
    // wall-clock nanos spent in those delays (delayed tasks only;
    // disarmed/early-exit paths increment nothing)
    private final AtomicLong adaptiveDelayedTasks;
    private final AtomicLong adaptiveDelayNanos;

    // CONSTRUCTORS
    // no-arg: resolves ExecutionModule from the ModuleManager typed registry
    // (seeded default or the EXE-17-configured slot) with a fresh-defaults
    // fallback — same absent-module semantics as §6.5
    public ExecutionWorkerPoolModule(

    ) {
        this(DEFAULT_POOL_ID, null);
    }

    public ExecutionWorkerPoolModule(
        ExecutionModule executionModule
    ) {
        this(DEFAULT_POOL_ID, executionModule);
    }

    public ExecutionWorkerPoolModule(
        String poolId,
        ExecutionModule executionModule
    ) {
        this.poolId = (poolId == null || poolId.isEmpty()) ? DEFAULT_POOL_ID : poolId;
        this.executionModule = resolveExecutionModule(executionModule);

        LxPerformanceConstraintsInt bootConstraints = fetchPerformanceConstraints();

        this.poolCeiling = resolvePoolCeiling(this.executionModule, bootConstraints);
        this.queueCapacity = Math.max(1, this.executionModule.EXECUTION_MODULE_QUEUE_CAPACITY);
        this.permits = new Semaphore(this.poolCeiling);
        this.executor = new ThreadPoolExecutor(
            this.poolCeiling,
            this.poolCeiling,
            0L,
            TimeUnit.MILLISECONDS,
            new PriorityAwareWorkerQueue(
                this.queueCapacity,
                // s6 K1 — env knob latched at construction; the builder
                // validates > 0 and the Math.max floor keeps a
                // hand-constructed module from killing the pool ctor
                // (the queue itself rejects <= 0)
                TimeUnit.MILLISECONDS.toNanos(Math.max(1L, this.executionModule.EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS)),
                System::nanoTime
            ),
            newWorkerThreadFactory(this.poolId)
        );
        this.permitGate = new Object();
        this.ownerTokens = new ConcurrentHashMap<>();
        this.heldUnitsByOwner = new ConcurrentHashMap<>();
        this.abandonedOwners = ConcurrentHashMap.newKeySet();
        this.abandonedOwnerOrder = new ConcurrentLinkedQueue<>();
        this.leakedPermitUnits = new AtomicLong(0L);
        this.shutdownFlag = new AtomicBoolean(false);
        this.permitSequence = new AtomicLong(0L);
        this.permitWaitEnabled = this.executionModule.EXECUTION_MODULE_PERMIT_WAIT_ENABLED;
        this.permitWaitMillis = Math.max(0L, this.executionModule.EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
        this.adaptiveDelayedTasks = new AtomicLong(0L);
        this.adaptiveDelayNanos = new AtomicLong(0L);

        ProcessingResult.success(LogStatus.INFO, "Execution worker pool [" + this.poolId + "] started with ceiling [" + this.poolCeiling + "] workers and queue capacity [" + this.queueCapacity + "].");
    }

    // GETTERS & SETTERS
    // plain accessors (getter exception to the ProcessingResult rule)
    public String getPoolId() { return this.poolId; }
    public int getPoolCeiling() { return this.poolCeiling; }
    public int getQueueCapacity() { return this.queueCapacity; }

    // b-05 diagnostic accessors (plain reads, not part of the SPI):
    // leakedPermitUnits is the gauge — semaphore units still held by
    // owners declared abandoned; effective ceiling degradation is
    //   effectiveAvailable = poolCeiling - (activeHeld + leakedHeld)
    // where activeHeld = poolCeiling - permits.availablePermits() and
    // leakedHeld is this value minus any units the same owners would
    // have released anyway — i.e. leaked units are simply the held
    // units of abandoned owners, self-healing to 0 as zombies finish
    public long getLeakedPermitUnits() { return this.leakedPermitUnits.get(); }
    public int getTrackedAbandonedOwnerCount() { return this.abandonedOwners.size(); }

    // adaptive-policy-targets s5 diagnostic accessors (plain reads, not
    // part of the SPI): delayed-task count + summed delay wall-clock nanos
    public long fetchAdaptiveDelayedTaskCount() { return this.adaptiveDelayedTasks.get(); }
    public long fetchAdaptiveDelayNanos() { return this.adaptiveDelayNanos.get(); }

    @Override
    public ProcessingResult<ExecutionPermitInt> acquirePermit(
        String ownerId,
        int maxConcurrency
    ) {
        try {
            if (ownerId == null || ownerId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [ownerId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot acquire permit, validations are not passed.");
            }

            // demand <= 0 means unconstrained — grant whatever the live
            // ceiling still allows (same 0/negative = unlimited convention
            // as the perf-ceiling contract). hard-A/#32: the
            // Integer.MAX_VALUE sentinel is only an UPPER BOUND — the
            // grant is Math.min(demand, allowed) inside permitGate, so
            // demand can never push held units past the live ceiling
            int demand = maxConcurrency <= 0 ? Integer.MAX_VALUE : maxConcurrency;

            return acquirePermitUnits(ownerId, demand);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while acquiring execution permit.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> releasePermit(
        ExecutionPermitInt permit
    ) {
        try {
            if (permit == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [permit] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release permit, validations are not passed.");
            }

            if (!(permit instanceof WorkerPermit)) {
                ProcessingResult.error(LogStatus.ERROR, "Permit [" + permit.getPermitId() + "] was not issued by this worker pool.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release permit, validations are not passed.");
            }

            WorkerPermit workerPermit = (WorkerPermit) permit;

            if (workerPermit.getPool() != this) {
                ProcessingResult.error(LogStatus.ERROR, "Permit [" + permit.getPermitId() + "] belongs to a different worker pool.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release permit, validations are not passed.");
            }

            if (!workerPermit.markReleased()) {
                ProcessingResult.error(LogStatus.WARNING, "Permit [" + permit.getPermitId() + "] was already released.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot release permit, it is already released.");
            }

            // b-05 — semaphore release + held-unit bookkeeping run under
            // the same permitGate monitor as the grant path so the
            // owner->held-units accounting can never interleave with a
            // grant or an abandon mark; only CHM/atomic ops inside, no
            // ProcessingResult construction (T-0002 discipline)
            boolean wasAbandonedOwner;

            synchronized (this.permitGate) {
                this.permits.release(workerPermit.getMaxConcurrency());
                wasAbandonedOwner = notePermitUnitsReleasedLocked(workerPermit.getOwnerId(), workerPermit.getMaxConcurrency());
            }

            // self-healing visibility: a zombie's late permit release
            // drops the leaked gauge — refresh the metrics gauge so the
            // recovery is observable, not just the leak
            if (wasAbandonedOwner)
                recordLeakedPermitMetricsQuietly(0L);

            return ProcessingResult.success(LogStatus.INFO, "Released execution permit [" + permit.getPermitId() + "] for owner [" + permit.getOwnerId() + "] with [" + workerPermit.getMaxConcurrency() + "] units.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing execution permit.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> submit(
        ExecutionTask task
    ) {
        try {
            if (task == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [task] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot submit task, validations are not passed.");
            }

            if (task.getRunnable() == null) {
                ProcessingResult.error(LogStatus.ERROR, "Task [" + task.getDescription() + "] has no runnable.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot submit task, validations are not passed.");
            }

            // lifecycle-hardening c-03 admission gate — evaluated BEFORE
            // queue acceptance and OUTSIDE permitGate: the AUD-001
            // atomic accept-or-reject contract holds because a rejection
            // returns here and NEVER enqueues-then-throws. ADMIT-then-
            // state-flip is legal (admission is a point-in-time
            // snapshot, not a lease); the bounded PRESSURE defer sleeps
            // on the CALLING thread with no lock held
            AdmissionDecision admissionDecision = evaluateTaskAdmission(task);

            if (admissionDecision != AdmissionDecision.ADMIT) {
                ProcessingResult.error(LogStatus.WARNING, "Task [" + task.getDescription() + "] was rejected by the admission policy: " + admissionDecision.getRejectionReason() + ".");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot submit task [" + task.getDescription() + "]: " + admissionDecision.getRejectionReason() + ".");
            }

            if (this.shutdownFlag.get() || this.executor.isShutdown()) {
                ProcessingResult.error(LogStatus.WARNING, "Cannot submit task [" + task.getDescription() + "], the worker pool is shut down.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot submit task, the worker pool is shut down.");
            }

            final ExecutionTask submittedTask = task;

            // adaptive-policy-targets s3 — resolve the scheduling level
            // ONCE at submit time and stamp it into the queue entry:
            // runtime directive changes affect only subsequently
            // submitted tasks; already-queued entries keep their level.
            // Resolved BEFORE executor.execute (outside permitGate, the
            // admission gate and the queue lock) — up to 2 CHM lookups +
            // volatile reads, same cost class as the permit loop's
            // fetchPerformanceConstraints calls
            final int priorityLevel = resolveTaskPriorityLevel(task);

            try {
                this.executor.execute(new PriorityAwareWorkerQueue.PriorityEntry(
                    new Runnable() {
                        @Override
                        public void run() {
                            runSubmittedTask(submittedTask);
                        }
                    },
                    priorityLevel
                ));
            }
            catch (RejectedExecutionException e) {
                ProcessingResult.error(LogStatus.WARNING, "Worker pool queue is full [" + ExecutionWorkerPoolModule.this.queueCapacity + "], task [" + task.getDescription() + "] was rejected.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot submit task, the worker pool queue is full.");
            }

            return ProcessingResult.success(LogStatus.INFO, "Submitted execution task [" + task.getDescription() + "] for owner [" + task.getOwnerId() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while submitting execution task.", e);
        }
    }

    // lifecycle-hardening c-03 — admission consult for one submitted
    // task; the policy contract guarantees no throw and no allocation
    // on the decision path, and the defensive catch converts a foreign
    // policy breach into the preallocated POLICY rejection (fail
    // closed) rather than admitting or propagating
    private AdmissionDecision evaluateTaskAdmission(
        ExecutionTask task
    ) {
        try {
            return ModuleManager.getAdmissionPolicy().evaluateWithDefer(
                AdmissionContext.snapshot(
                    AdmissionContext.WORK_KIND_WORKLOAD,
                    task.getOwnerId() + ":" + task.getDescription(),
                    false
                )
            );
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating task admission.", t);
            return AdmissionDecision.AdmissionRejection.POLICY;
        }
    }

    // adaptive-policy-targets s3 — effective scheduling level for one
    // submitted task, resolved ONCE at submit() time and stamped into
    // the queue entry (subsequent directive changes never re-prioritize
    // already-queued work). Precedence: an explicit ExecutionTask.
    // priorityHint > 0 wins over the adaptive directive; hint <= 0 /
    // absent falls back to LxAdaptiveRuntimeStateInt.
    // getWorkerPriorityLevel() (<=0 -> default lane); everything is
    // clamped to the Thread scale [1,10]. NOTE: the hint>0 early-return
    // bypasses fetchAdaptiveRuntimeState and therefore the getter's
    // ensureConsumerRegistered side effect (s1) — acceptable:
    // registration self-heals via any other getter (permit loop, delay
    // read); this call is best-effort only. Called OUTSIDE all monitors
    // (submit holds none) and OUTSIDE permitGate — the consumer's getter
    // is consumer-implemented code (F31 discipline, same as
    // resolveLiveCeiling)
    private int resolveTaskPriorityLevel(
        ExecutionTask task
    ) {
        int hint = task.getPriorityHint();

        if (hint > 0)
            return Math.min(Thread.MAX_PRIORITY, Math.max(Thread.MIN_PRIORITY, hint));

        LxAdaptiveRuntimeStateInt adaptiveState = fetchAdaptiveRuntimeState();

        if (adaptiveState == null)
            return DEFAULT_PRIORITY_LEVEL;

        int level = adaptiveState.getWorkerPriorityLevel();

        if (level <= 0)
            return DEFAULT_PRIORITY_LEVEL;

        return Math.min(Thread.MAX_PRIORITY, Math.max(Thread.MIN_PRIORITY, level));
    }

    @Override
    public ProcessingResult<Integer> getActiveWorkerCount() {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched active worker count.", this.executor.getActiveCount());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching active worker count.", e);
        }
    }

    @Override
    public ProcessingResult<Integer> getQueuedCount() {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched queued task count.", this.executor.getQueue().size());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching queued task count.", e);
        }
    }

    // CONTRACT NOTE (pool-shutdown ownership): shutdown() is part of the
    // WorkerPoolInt SPI but is manager-owned in practice — the only intended
    // caller is ExecutionManagerModule.requestGlobalShutdown, which drains
    // the active runs, escalates cancellation, then force-finalizes every
    // still-tracked ActiveWorkloadRun through forceFinalizeRun. A consumer
    // calling this method directly stops the pool without that bookkeeping:
    // the manager's activeRuns entries are orphaned until a later
    // forceFinalizeRun path runs, and submissions are rejected while the
    // pool is down. Do not call it directly; use the manager shutdown.
    @Override
    public ProcessingResult<Boolean> shutdown(
        long timeoutMillis
    ) {
        try {
            boolean firstCall = this.shutdownFlag.compareAndSet(false, true);

            if (firstCall) {
                this.executor.shutdown();

                // b-05 hygiene — permit bookkeeping is dead weight once
                // the pool stops accepting work; straggler releases
                // after this point no-op on the cleared maps (the
                // semaphore itself is already shut down). For a
                // non-exiting shutdown the metrics gauges simply stop
                // updating — the registry-side clearing is b-03's scope
                this.heldUnitsByOwner.clear();
                this.abandonedOwners.clear();
                this.abandonedOwnerOrder.clear();
                this.leakedPermitUnits.set(0L);
            }

            long drainMillis = Math.max(1L, timeoutMillis);
            boolean terminated = this.executor.awaitTermination(drainMillis, TimeUnit.MILLISECONDS);

            if (!terminated) {
                ProcessingResult.error(LogStatus.WARNING, "Worker pool [" + this.poolId + "] did not drain within [" + drainMillis + "] ms, forcing shutdownNow with [" + this.executor.getActiveCount() + "] active workers.");
                this.executor.shutdownNow();
                this.executor.awaitTermination(Math.min(drainMillis, 1000L), TimeUnit.MILLISECONDS);

                return ProcessingResult.error(LogStatus.WARNING, "Worker pool [" + this.poolId + "] was force-stopped with [" + this.executor.getActiveCount() + "] workers still active.", false);
            }

            return ProcessingResult.success(LogStatus.INFO, "Worker pool [" + this.poolId + "] drained and stopped.", true);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            this.executor.shutdownNow();
            return ProcessingResult.error(LogStatus.WARNING, "Worker pool shutdown wait was interrupted, forced shutdownNow.", e);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while shutting down worker pool.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: the worker pool is
    // core infrastructure; teardownOrder 0 sits in the default CORE_INFRA
    // band AFTER ExecutionManagerModule (-1) — the manager's hook
    // removals run first and the standard drain (requestGlobalShutdown)
    // normally precedes the whole walk anyway
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 0;
    }

    // lifecycle-hardening b-03 — shutdown teardown: delegates to the
    // existing idempotent shutdown(drain) with the configured
    // EXECUTION_MODULE_SHUTDOWN_DRAIN_MS budget; the shutdownFlag CAS
    // inside makes repeated calls (walk + explicit step + JVM hook)
    // safe — only the first performs executor.shutdown(), later calls
    // just re-await an already-terminated pool
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            ExecutionModule executionModule = resolveExecutionModule(null);
            return shutdown(executionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping worker pool [" + this.poolId + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> isShutdown() {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Checked worker pool shutdown state.", this.shutdownFlag.get() || this.executor.isShutdown());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking worker pool shutdown state.", e);
        }
    }

    // VALIDATORS — none beyond the per-method arg checks above

    // OWNER TOKEN REGISTRY — engine wiring binds each dispatch owner
    // (workload run id) to its LxCancellationTokenInt so the permit wait
    // loop can checkpoint during resource acquisition (sections/05 §5.4);
    // concrete-class helpers, not part of the WorkerPoolInt SPI.
    // ur-08b disposition: ownerTokens stays a plain ConcurrentHashMap —
    // it is a hot-path concurrency structure (lock-free get on every
    // permit wait slice), NOT a named registry; a RegistryModule store
    // would serialize every waiter on one MUTATION_LOCK monitor and its
    // mutation ops emit ProcessingResult logs the quiet wait loop must
    // not produce. Recorded in plan/universal-registry/research/
    // ur-08-disposition.md
    public ProcessingResult<Boolean> registerOwnerToken(
        String ownerId,
        LxCancellationTokenInt token
    ) {
        try {
            if (ownerId == null || ownerId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [ownerId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register owner token, validations are not passed.");
            }

            if (token == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [token] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register owner token, validations are not passed.");
            }

            // F42 — putIfAbsent, never a silent overwrite: a same-instance
            // re-register is idempotent, but a DIFFERENT token for an
            // already-registered owner is rejected so a stray
            // registration can never silently substitute the live run's
            // cancellation checkpoint. putIfAbsent is atomic — no
            // check-then-act race on the security-relevant binding.
            LxCancellationTokenInt existing = this.ownerTokens.putIfAbsent(ownerId, token);

            if (existing != null && existing != token) {
                ProcessingResult.error(LogStatus.SECURITY, "Cannot register owner token, owner [" + ownerId + "] already has a registered token.");
                return ProcessingResult.error(LogStatus.SECURITY, "Cannot register owner token, owner [" + ownerId + "] already has a registered token.");
            }

            return ProcessingResult.success(LogStatus.INFO, "Registered cancellation token for permit owner [" + ownerId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering owner token.", e);
        }
    }

    public ProcessingResult<Boolean> unregisterOwnerToken(
        String ownerId
    ) {
        try {
            if (ownerId == null || ownerId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [ownerId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot unregister owner token, validations are not passed.");
            }

            // b-05 — ownerTokens removal plus held-unit hygiene under
            // the same permitGate monitor as grant/release: a drained
            // (<= 0) held-units entry is dropped; a positive count is
            // KEPT — units still held past owner unregister are exactly
            // the leaked-permit signal this accounting exists for
            synchronized (this.permitGate) {
                this.ownerTokens.remove(ownerId);
                this.heldUnitsByOwner.computeIfPresent(ownerId, (key, held) -> held.get() <= 0 ? null : held);
            }

            return ProcessingResult.success(LogStatus.INFO, "Unregistered cancellation token for permit owner [" + ownerId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering owner token.", e);
        }
    }

    // b-05 — owner-abandon notification entry point, called by
    // ExecutionManagerModule.forceFinalizeRun when a workload run is
    // declared ABANDONED. Marks the owner so every semaphore unit it
    // still holds counts toward the leaked-permit gauge until the
    // zombie finally releases (self-healing). The held-unit snapshot,
    // the abandoned-mark insert and the FIFO eviction all run inside
    // permitGate — atomic against concurrent grant/release sections.
    // Owner-id contract: ownerId == workload run id for all built-in
    // schedulers; bounded by MAX_TRACKED_ABANDONED_OWNERS with
    // oldest-first eviction
    public void noteOwnerAbandoned(
        String ownerId
    ) {
        try {
            if (ownerId == null || ownerId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [ownerId] is null or empty.");
                return;
            }

            int newlyLeakedUnits = 0;

            synchronized (this.permitGate) {
                if (this.abandonedOwners.contains(ownerId))
                    return;

                // FIFO-bounded abandoned-owner set: evict the oldest
                // mark until there is room; an evicted owner's remaining
                // held units leave the leaked gauge (they are still held
                // — the semaphore math keeps counting them — they just
                // stop being attributed to an abandoned owner)
                while (this.abandonedOwners.size() >= MAX_TRACKED_ABANDONED_OWNERS) {
                    String oldest = this.abandonedOwnerOrder.poll();

                    if (oldest == null)
                        break;

                    if (this.abandonedOwners.remove(oldest)) {
                        AtomicInteger held = this.heldUnitsByOwner.get(oldest);
                        int heldUnits = held == null ? 0 : Math.max(0, held.get());

                        if (heldUnits > 0)
                            this.leakedPermitUnits.addAndGet(-heldUnits);
                    }
                }

                this.abandonedOwners.add(ownerId);
                this.abandonedOwnerOrder.add(ownerId);

                AtomicInteger held = this.heldUnitsByOwner.get(ownerId);
                newlyLeakedUnits = held == null ? 0 : Math.max(0, held.get());

                if (newlyLeakedUnits > 0)
                    this.leakedPermitUnits.addAndGet(newlyLeakedUnits);
            }

            // monotonic counter: every leaked unit is counted ONCE at
            // abandon time so the leak rate stays visible even after the
            // gauge self-heals back to zero; the gauge itself is
            // refreshed on every mutation below
            recordLeakedPermitMetricsQuietly(newlyLeakedUnits);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while noting abandoned permit owner.", e);
        }
    }

    // permit-release bookkeeping — caller MUST hold permitGate. Returns
    // true when the released owner is marked abandoned (caller refreshes
    // the metrics gauge outside the monitor). Decrements the owner's
    // held-unit count and, for abandoned owners, the leaked gauge by the
    // same amount — a zombie's late release is what makes the ceiling
    // degradation recoverable-visible
    private boolean notePermitUnitsReleasedLocked(
        String ownerId,
        int units
    ) {
        AtomicInteger held = this.heldUnitsByOwner.get(ownerId);

        if (held != null) {
            int remaining = held.addAndGet(-units);

            if (remaining <= 0)
                this.heldUnitsByOwner.remove(ownerId, held);
        }

        if (!this.abandonedOwners.contains(ownerId))
            return false;

        // clamp at zero — accounting drift must never drive the gauge
        // negative; the decrement is exact under permitGate but a
        // defensive floor costs nothing on this cold path
        long updated = this.leakedPermitUnits.addAndGet(-units);

        if (updated < 0)
            this.leakedPermitUnits.compareAndSet(updated, 0L);

        return true;
    }

    // quiet metrics fan-out for the leaked-permit gauges on GLOBAL_SCOPE
    // — counterDelta > 0 also increments the monotonic leaked-total
    // counter (once per leaked unit at abandon time); 0 refreshes only
    // the gauge (post-release self-heal). Never throws into callers
    private void recordLeakedPermitMetricsQuietly(
        long counterDelta
    ) {
        try {
            LxExecutionMetricsInt metrics = ModuleManager.getModule(LxExecutionMetricsInt.class);

            if (!(metrics instanceof ExecutionMetricsRegistryModule))
                return;

            ExecutionMetricsRegistryModule registry = (ExecutionMetricsRegistryModule) metrics;

            if (counterDelta > 0)
                registry.incrementCounter(ExecutionMetricsRegistryModule.METRIC_PERMITS_LEAKED_TOTAL, counterDelta);

            registry.setGauge(
                ExecutionMetricsRegistryModule.METRIC_PERMITS_LEAKED_UNITS,
                Math.max(0L, this.leakedPermitUnits.get())
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording leaked permit metrics.", e);
        }
    }

    // OTHER — permit gate internals
    // blocking acquisition loop: grant = min(demand, liveCeiling - held
    // units); the check-and-acquire runs inside permitGate so concurrent
    // acquirers cannot overshoot the live ceiling; between attempts the
    // owner token checkpoint + a <=50 ms park give the required
    // cooperative-cancellation checkpoints during resource acquisition.
    // T-0002 discipline: the synchronized block contains ONLY the grant
    // math and tryAcquire — every ProcessingResult is constructed AFTER
    // the monitor is released. F31: the live-ceiling read is hoisted OUT
    // of permitGate because it calls consumer-implemented
    // LxPerformanceConstraintsInt getters — arbitrary consumer code must
    // never run inside the central permit monitor (a blocking impl would
    // stall every acquirer). The ceiling is still re-read on every
    // attempt per the tighten-only contract; it may be microseconds
    // stale relative to the gate entry, which is harmless because
    // heldUnits is always sampled inside the monitor.
    // ur-09: per-level concurrency contract —
    // plan/universal-registry/research/concurrency-model.md
    private ProcessingResult<ExecutionPermitInt> acquirePermitUnits(
        String ownerId,
        int demand
    ) {
        try {
            // F18 — bounded permit wait (opt-in): waitStartedNanos anchors
            // the deadline checked once per wait-loop iteration AFTER the
            // cancellation checkpoint, so a cancelled token still ends the
            // wait promptly and shutdown/interrupt keep their existing
            // WARNING paths. permitWaitEnabled=false leaves the loop
            // byte-for-byte unbounded — the historical behavior.
            // Unbounded waiting does NOT imply unbounded resource
            // consumption: every waiter is already bounded by
            // EXECUTION_MODULE_QUEUE_CAPACITY (submitted tasks), the pool
            // ceiling (worker threads) and EXECUTION_MODULE_MAX_WORKLOADS
            // (admitted runs), so an unbounded wait can only park a
            // bounded number of threads.
            long waitStartedNanos = System.nanoTime();
            long permitWaitBoundNanos = this.permitWaitEnabled
                ? TimeUnit.MILLISECONDS.toNanos(this.permitWaitMillis)
                : -1L;

            while (true) {
                if (this.shutdownFlag.get()) {
                    ProcessingResult.error(LogStatus.WARNING, "Permit acquisition for owner [" + ownerId + "] aborted, the worker pool is shut down.");
                    return ProcessingResult.error(LogStatus.WARNING, "Permit acquisition aborted, the worker pool is shut down.");
                }

                // F31 — resolve the live ceiling BEFORE entering
                // permitGate: resolveLiveCeiling calls consumer-implemented
                // LxPerformanceConstraintsInt getters, and consumer code
                // must never execute inside the central permit monitor.
                // Re-read on every attempt so tightenings still apply to
                // NEW grants immediately.
                int liveCeiling = resolveLiveCeiling();

                WorkerPermit grantedPermit = null;
                boolean interrupted = false;
                // b-05 — units granted to an already-abandoned owner are
                // leaked from birth (they can never be released by a
                // live run); counted inside permitGate, reported to
                // metrics after the monitor is released
                int abandonedGrantUnits = 0;

                synchronized (this.permitGate) {
                    int heldUnits = this.poolCeiling - this.permits.availablePermits();
                    int allowed = liveCeiling - heldUnits;
                    int grant = Math.min(demand, allowed);

                    if (grant > 0) {
                        try {
                            if (this.permits.tryAcquire(grant, 0L, TimeUnit.MILLISECONDS)) {
                                try {
                                    grantedPermit = this.createWorkerPermit(ownerId, grant);
                                    // b-05 — account the granted units
                                    // under permitGate, atomically with
                                    // the semaphore acquisition; a
                                    // construction Throwable above skips
                                    // this line and the catch releases
                                    // the semaphore units, so the two
                                    // can never diverge
                                    this.heldUnitsByOwner.computeIfAbsent(ownerId, key -> new AtomicInteger()).addAndGet(grant);
                                    // a grant to an already-abandoned
                                    // owner is leaked from birth — the
                                    // gauge tracks ALL held units of
                                    // abandoned owners, not just the
                                    // abandon-time snapshot, so the
                                    // accounting stays exact under any
                                    // ownerId reuse
                                    if (this.abandonedOwners.contains(ownerId)) {
                                        this.leakedPermitUnits.addAndGet(grant);
                                        abandonedGrantUnits = grant;
                                    }
                                }
                                catch (Throwable t) {
                                    // hard-A/R-4 — a Throwable (e.g.
                                    // OutOfMemoryError) from permit
                                    // construction AFTER tryAcquire
                                    // succeeded must not leak the
                                    // just-acquired semaphore units:
                                    // release them, then propagate — the
                                    // Error still escapes the gate to the
                                    // caller's Throwable handling exactly
                                    // like a resolveLiveCeiling failure
                                    this.permits.release(grant);
                                    throw t;
                                }
                            }
                        }
                        catch (InterruptedException e) {
                            // NOT dead code: Semaphore.tryAcquire(permits,
                            // 0, MILLISECONDS) still routes through AQS
                            // tryAcquireSharedNanos, whose first action is
                            // Thread.interrupted() — an already-interrupted
                            // acquirer throws here even with a zero timeout.
                            // The flag is honored after the gate loop below
                            // (interrupt status restored + WARNING result),
                            // matching the Thread.sleep park path.
                            interrupted = true;
                        }
                    }
                }

                if (grantedPermit != null) {
                    if (abandonedGrantUnits > 0)
                        recordLeakedPermitMetricsQuietly(abandonedGrantUnits);

                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Acquired execution permit [" + grantedPermit.getPermitId() + "] for owner [" + ownerId + "] with [" + grantedPermit.getMaxConcurrency() + "] units.", (ExecutionPermitInt) grantedPermit);
                }

                if (interrupted) {
                    Thread.currentThread().interrupt();
                    ProcessingResult.error(LogStatus.WARNING, "Permit acquisition for owner [" + ownerId + "] was interrupted.");
                    return ProcessingResult.error(LogStatus.WARNING, "Permit acquisition was interrupted.");
                }

                LxCancellationTokenInt token = this.ownerTokens.get(ownerId);

                if (token != null) {
                    if (!token.checkpoint("worker-pool-acquire-permit")) {
                        ProcessingResult.error(LogStatus.WARNING, "Permit acquisition for owner [" + ownerId + "] cancelled.");
                        return ProcessingResult.error(LogStatus.WARNING, "Permit acquisition cancelled.");
                    }

                    ProcessingResult<Boolean> waitResult = token.awaitCheckpoint(PERMIT_WAIT_SLICE_MILLIS);

                    if (!waitResult.getSuccess()) {
                        ProcessingResult.error(LogStatus.WARNING, "Permit acquisition for owner [" + ownerId + "] ended: " + waitResult.getMessage());
                        return ProcessingResult.error(LogStatus.WARNING, "Permit acquisition cancelled or interrupted.");
                    }
                }
                else {
                    try {
                        Thread.sleep(PERMIT_WAIT_SLICE_MILLIS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        ProcessingResult.error(LogStatus.WARNING, "Permit acquisition for owner [" + ownerId + "] was interrupted.");
                        return ProcessingResult.error(LogStatus.WARNING, "Permit acquisition was interrupted.");
                    }
                }

                // F18 — bounded-wait deadline: checked once per slice
                // after the cancellation checkpoint so token cancellation
                // always wins over the timeout within the same iteration;
                // overshoot is bounded by PERMIT_WAIT_SLICE_MILLIS
                if (permitWaitBoundNanos >= 0L
                    && System.nanoTime() - waitStartedNanos >= permitWaitBoundNanos) {
                    ProcessingResult.error(LogStatus.WARNING, "Permit acquisition for owner [" + ownerId + "] timed out after [" + this.permitWaitMillis + "] ms.");
                    return ProcessingResult.error(LogStatus.WARNING, "Permit acquisition timed out after [" + this.permitWaitMillis + "] ms.");
                }
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while acquiring execution permit units.", e);
        }
    }

    // permit factory — the only allocation between tryAcquire and the
    // grant hand-off inside permitGate; package-private so tests in
    // this package can override it to inject construction failures
    // (hard-A/R-4 unit-leak probe)
    WorkerPermit createWorkerPermit(
        String ownerId,
        int units
    ) {
        return new WorkerPermit(this, ownerId, units);
    }

    // worker-thread body: acquire one permit unit for the task owner, run
    // the task, release in finally; a permit failure (cancel/shutdown)
    // still runs the task — its own cancellation checkpoints produce the
    // terminal CANCELLED notification, preserving exactly-once completion;
    // throwable is recorded, never propagated into silent thread death.
    // ki-16/R-1: an Error escaping the permit gate must NOT skip task.run()
    // — the slot's remainingTaskRuns counter is consumed only inside the
    // task body (runTaskRunAndNotify finally), so the task always runs
    // with permitHeld=false after a gate failure, same convention as a
    // refused acquisition; its own Throwable isolation still guarantees
    // the terminal notification and the slot decrement
    private void runSubmittedTask(
        ExecutionTask task
    ) {
        try {
            // adaptive-policy-targets s5 — SCHEDULING_DELAY preamble: the
            // ONLY statement before permit acquisition; disarmed (no
            // adaptive module or <=0 delay) costs ~3 volatile/CHM reads
            // and adds zero latency. The delay occupies the worker thread
            // BEFORE any permit is taken, so delayed tasks hold no permit
            // units and other owners' grants are unaffected
            applyAdaptiveSchedulingDelay(task);

            ProcessingResult<ExecutionPermitInt> permitResult = null;
            boolean permitHeld = false;

            try {
                permitResult = acquirePermit(task.getOwnerId() == null || task.getOwnerId().isEmpty() ? this.poolId : task.getOwnerId(), 1);
                permitHeld = permitResult.getSuccess();
            }
            catch (OutOfMemoryError oom) {
                // bounded emergency report (ki-10/D4) — the task still
                // runs below: runTaskRunAndNotify consumes the slot in
                // its finally even under memory pressure, so skipping
                // the run would leak remainingTaskRuns forever
                RuntimeDegradedModeModule.reportOutOfMemory("acquiring execution permit for submitted task [" + task.getDescription() + "]", oom);
            }
            catch (Throwable t) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while acquiring execution permit for submitted task [" + task.getDescription() + "]; running the task without a permit.", t);
            }

            // permit failure (owner cancel / pool shutdown / gate Error)
            // still runs the task: its own cancellation checkpoints
            // produce the terminal notification, preserving
            // exactly-once completion semantics
            try {
                task.run();
            }
            catch (OutOfMemoryError oom) {
                // ki-10/D4: bounded emergency report — the permit is
                // still released by the finally below and the worker
                // loop survives instead of dying silently
                RuntimeDegradedModeModule.reportOutOfMemory("running execution task [" + task.getDescription() + "]", oom);
            }
            catch (Throwable t) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Execution worker failed while running task [" + task.getDescription() + "].", t);
            }
            finally {
                if (permitHeld && permitResult != null)
                    releasePermit(permitResult.getData());
            }
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("running submitted execution task [" + task.getDescription() + "]", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while running submitted execution task [" + task.getDescription() + "].", t);
        }
    }

    // adaptive-policy-targets s5 — SCHEDULING_DELAY effect path: every
    // dequeued ExecutionTask parks up to the directive value BEFORE it
    // starts acquiring its permit, so the delay is a genuine dispatch
    // throttle (the worker thread is occupied) rather than a cosmetic
    // sleep. PINNED semantics:
    //   - unit = milliseconds; <=0 / absent module / expired directive ->
    //     early return after ~3 volatile/CHM reads — zero added latency
    //     on the disarmed path (the normal-load acceptance criterion)
    //   - the value is read ONCE per task at dequeue time (snapshot): a
    //     directive change mid-delay neither extends nor shortens the
    //     in-flight park; only subsequently dequeued tasks see it
    //   - granularity = per submitted ExecutionTask: sequential
    //     scheduling = one task per workload dispatch; parallel/batch/
    //     partitioning = one per task run. The delay is global, not
    //     per-lane — a high-priority task still pays it (priority only
    //     orders dequeue)
    //   - fixed PERMIT_WAIT_SLICE_MILLIS park slices with the deadline
    //     checked once per slice -> total overshoot <= 50 ms + jitter,
    //     identical bound to the permit-wait loop; shutdownFlag is
    //     pre-checked every slice -> exit within one slice of shutdown
    //     initiation; no separate bounded-wait deadline (the directive
    //     value, apply-clamped <= the live K2 ceiling
    //     (PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS via
    //     LxPerformanceConstraintsInt, 30 s built-in fallback), IS the
    //     bound; EXECUTION_MODULE_PERMIT_WAIT_* bounds permit
    //     acquisition only — worst-case added latency per task = delay
    //     + existing permit wait, both bounded)
    //   - cancel-aware: the owner token is resolved with the SAME
    //     ownerTokens.get(ownerId) lookup (same poolId fallback) the
    //     permit loop uses; checkpoint + awaitCheckpoint give
    //     interruptible, cancellation-waking parks for free. Cancel or
    //     interrupt exits the delay EARLY and the task still runs —
    //     its own checkpoints yield the terminal CANCELLED, preserving
    //     the exactly-once convention; the token restores the interrupt
    //     flag on awaitCheckpoint failure so it is NOT re-set here
    //   - owners without a registered token park via Thread.sleep slices
    //     (interrupt-restored break), same as the permit loop's
    //     no-token path; cancellation does not apply to them
    //   - fail-open: any exception inside the helper is caught and
    //     logged and the task runs undelayed — a scheduling delay can
    //     never kill a task (fail-safe execution stays with the task's
    //     own error handling)
    private void applyAdaptiveSchedulingDelay(
        ExecutionTask task
    ) {
        try {
            LxAdaptiveRuntimeStateInt adaptiveState = fetchAdaptiveRuntimeState();

            if (adaptiveState == null)
                return;

            int delayMillis = adaptiveState.getSchedulingDelayMillis();

            if (delayMillis <= 0)
                return;

            long waitStartedNanos = System.nanoTime();
            long deadlineNanos = waitStartedNanos + TimeUnit.MILLISECONDS.toNanos(delayMillis);

            String ownerId = task.getOwnerId() == null || task.getOwnerId().isEmpty()
                ? this.poolId
                : task.getOwnerId();
            LxCancellationTokenInt token = this.ownerTokens.get(ownerId);

            boolean delayed = false;

            while (true) {
                if (this.shutdownFlag.get())
                    break;

                if (deadlineNanos - System.nanoTime() <= 0L)
                    break;

                if (token != null) {
                    if (!token.checkpoint("adaptive-scheduling-delay"))
                        break;

                    ProcessingResult<Boolean> waitResult = token.awaitCheckpoint(PERMIT_WAIT_SLICE_MILLIS);

                    if (!waitResult.getSuccess())
                        break;
                }
                else {
                    try {
                        Thread.sleep(PERMIT_WAIT_SLICE_MILLIS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }

                // set only after a completed park slice — a task
                // cancelled/shutdown before its first slice records no
                // delay (it was not delayed)
                delayed = true;
            }

            if (delayed) {
                this.adaptiveDelayedTasks.incrementAndGet();
                this.adaptiveDelayNanos.addAndGet(System.nanoTime() - waitStartedNanos);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying the adaptive scheduling delay; running the task undelayed.", e);
        }
    }

    // LIVE ceiling: min(pool ceiling, perf maxWorkerThreads, perf
    // maxRealCores) with 0/negative normalized to unconstrained; re-read on
    // every acquisition attempt so tightenings apply to NEW grants while
    // held units are never revoked. Deliberately free of try/catch and
    // ProcessingResult construction — it runs OUTSIDE permitGate (F31:
    // the consumer-implemented perf getters must never execute inside
    // the central permit monitor); a failure propagates to the caller's
    // outer catch which builds the EXCEPTION result
    private int resolveLiveCeiling() {
        LxPerformanceConstraintsInt constraints = fetchPerformanceConstraints();

        int workerCap = normalizeCeiling(constraints.getMaxWorkerThreads());
        int realCap = normalizeCeiling(constraints.getMaxRealCores());

        int ceiling = Math.min(this.poolCeiling, Math.min(workerCap, realCap));

        // adaptive CONCURRENCY directive (adaptive-policy-targets s1) — an
        // additional ceiling input, re-read live on every attempt like the
        // perf caps. Symmetric semantics: RELAX directives raise the bound
        // back toward the static ceilings (still hard-bounded by
        // poolCeiling and the perf caps); only permit REVOCATION is
        // tighten-only — held permits are never revoked in either
        // direction, same discipline as the perf constraints re-read.
        // <=0/absent -> unconstrained (pre-initiative behavior). Cost: one
        // extra quiet CHM lookup + volatile read per permit attempt — the
        // same class as the fetchPerformanceConstraints pair above.
        LxAdaptiveRuntimeStateInt adaptiveState = fetchAdaptiveRuntimeState();

        if (adaptiveState != null) {
            int adaptiveCeiling = adaptiveState.getConcurrencyCeiling();

            if (adaptiveCeiling > 0 && adaptiveCeiling < ceiling)
                ceiling = adaptiveCeiling;
        }

        return Math.max(1, ceiling);
    }

    // boot ceiling: min(EXECUTION_MODULE_MAX_CONCURRENCY, available
    // processors minus reserved cores, perf worker/real-core caps) —
    // resolved once at pool start per sections/05 §5.3
    private static int resolvePoolCeiling(
        ExecutionModule executionModule,
        LxPerformanceConstraintsInt constraints
    ) {
        try {
            int reservedCores = Math.max(0, constraints.getReservedCores());
            int hardwareBound = Math.max(1, Runtime.getRuntime().availableProcessors() - reservedCores);

            int configured = executionModule != null
                ? executionModule.EXECUTION_MODULE_MAX_CONCURRENCY
                : Runtime.getRuntime().availableProcessors();

            int ceiling = Math.min(configured, hardwareBound);
            ceiling = Math.min(ceiling, normalizeCeiling(constraints.getMaxWorkerThreads()));
            ceiling = Math.min(ceiling, normalizeCeiling(constraints.getMaxRealCores()));

            return Math.max(1, ceiling);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving worker pool ceiling.", e);
            return 1;
        }
    }

    private static int normalizeCeiling(
        int value
    ) {
        return value <= 0 ? Integer.MAX_VALUE : value;
    }

    private static ExecutionModule resolveExecutionModule(
        ExecutionModule executionModule
    ) {
        try {
            if (executionModule != null)
                return executionModule;

            ExecutionModule registered = ModuleManager.getModule(ExecutionModule.class);

            if (registered != null)
                return registered;

            return new ExecutionModule();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving execution module.", e);
            return new ExecutionModule();
        }
    }

    // live perf-ceiling read per sections/05 §5.3 — engine internals MAY
    // read ModuleManager (the resolver's only permitted read is the
    // pinned adaptive BATCH_SIZE seam, adaptive-policy-targets s10);
    // absent module falls
    // back to the unconstrained sentinel (all getters 0). QUIET read:
    // ModuleManager.getModule is a lock-free CHM lookup returning null when
    // absent — it constructs no ProcessingResult, unlike requireModule
    // whose success result emits an INFO log per call (log spam inside the
    // ~50 ms permit wait loop). Both registry accessors are internally
    // exception-isolated (return null/false on failure), so this helper
    // cannot throw; F31: it is invoked OUTSIDE permitGate because the
    // returned consumer implementation's getters run arbitrary consumer
    // code that must never execute inside the central permit monitor
    private static LxPerformanceConstraintsInt fetchPerformanceConstraints() {
        if (!ModuleManager.existModule(LxPerformanceConstraintsInt.class))
            return UNCONSTRAINED_PERFORMANCE_CONSTRAINTS;

        LxPerformanceConstraintsInt constraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);

        if (constraints == null)
            return UNCONSTRAINED_PERFORMANCE_CONSTRAINTS;

        return constraints;
    }

    // live adaptive-directive read (adaptive-policy-targets s1) — same
    // QUIET discipline as fetchPerformanceConstraints: ModuleManager.
    // getModule is a lock-free CHM lookup returning null when absent, so
    // this cannot throw and emits no logs; F31: invoked OUTSIDE
    // permitGate because the returned consumer's getters are
    // consumer-implemented code that must never run inside the central
    // permit monitor. Absent module -> null -> unconstrained (the
    // resolveLiveCeiling caller treats null as "no directive constraint")
    private static LxAdaptiveRuntimeStateInt fetchAdaptiveRuntimeState() {
        if (!ModuleManager.existModule(LxAdaptiveRuntimeStateInt.class))
            return null;

        return ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);
    }

    // daemon thread factory: execution-worker-<poolId>-<n>, uncaught
    // exceptions logged via ProcessingResult (never silent thread death);
    // getDefaultWorkerPriority is re-read live at each thread creation and
    // applied as the scheduling priority when > 0
    private static ThreadFactory newWorkerThreadFactory(
        String poolId
    ) {
        try {
            return new ThreadFactory() {
                private final AtomicInteger threadCounter = new AtomicInteger(0);

                @Override
                public Thread newThread(
                    Runnable runnable
                ) {
                    int index = this.threadCounter.incrementAndGet();
                    Thread thread = new Thread(runnable, "execution-worker-" + poolId + "-" + index);
                    thread.setDaemon(true);

                    int priority = fetchPerformanceConstraints().getDefaultWorkerPriority();

                    if (priority > 0)
                        thread.setPriority(Math.min(Thread.MAX_PRIORITY, Math.max(Thread.MIN_PRIORITY, priority)));

                    thread.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                        @Override
                        public void uncaughtException(
                            Thread t,
                            Throwable e
                        ) {
                            ProcessingResult.error(LogStatus.EXCEPTION, "Execution worker thread [" + t.getName() + "] terminated with an uncaught exception.", e);
                        }
                    });

                    return thread;
                }
            };
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating worker thread factory.", e);
            return new ThreadFactory() {
                @Override
                public Thread newThread(
                    Runnable runnable
                ) {
                    Thread thread = new Thread(runnable);
                    thread.setDaemon(true);
                    return thread;
                }
            };
        }
    }

    // TOOLS — opaque permit implementation (package-private so the
    // createWorkerPermit test seam can name the type)
    static final class WorkerPermit implements ExecutionPermitInt {

        // VARIABLES
        private final ExecutionWorkerPoolModule pool;
        private final String permitId;
        private final String ownerId;
        private final int maxConcurrency;
        private final AtomicBoolean released;

        // CONSTRUCTORS
        WorkerPermit(
            ExecutionWorkerPoolModule pool,
            String ownerId,
            int maxConcurrency
        ) {
            this.pool = pool;
            this.ownerId = ownerId;
            this.maxConcurrency = maxConcurrency;
            this.permitId = "permit-" + pool.getPoolId() + "-" + pool.permitSequence.incrementAndGet();
            this.released = new AtomicBoolean(false);
        }

        // GETTERS
        public ExecutionWorkerPoolModule getPool() { return this.pool; }
        @Override
        public String getPermitId() { return this.permitId; }
        @Override
        public String getOwnerId() { return this.ownerId; }
        @Override
        public int getMaxConcurrency() { return this.maxConcurrency; }

        // OTHER
        private boolean markReleased() {
            return this.released.compareAndSet(false, true);
        }
    }

    // TOOLS — absent-module sentinel: every getter returns 0 = unconstrained
    // per the LxPerformanceConstraintsInt contract (PERF-03 owns the public
    // UnconstrainedPerformanceConstraintsModule; this private copy keeps the
    // pool self-sufficient until that module is registered)
    private static final class UnconstrainedPerformanceConstraints implements LxPerformanceConstraintsInt {

        @Override
        public int getMaxWorkerThreads() { return 0; }
        @Override
        public int getMaxRealCores() { return 0; }
        @Override
        public int getReservedCores() { return 0; }
        @Override
        public int getDefaultWorkerPriority() { return 0; }
    }
}
