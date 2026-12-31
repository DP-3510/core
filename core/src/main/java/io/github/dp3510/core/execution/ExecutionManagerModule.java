package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.RegisteredWorkload;
import io.github.dp3510.core.execution.models.TaskDispatchState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityListenerInt;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// workload-run orchestrator (sections/05 §5.7) — the only
// LxExecutionManagerInt implementation and the composition root of the
// execution engine. Owns workload registration, per-run orchestration
// (lifecycle -> token -> validate -> fetchTasks -> resolve profiles ->
// contexts -> scheduler dispatch), outcome aggregation through an internal
// LxExecutionListenerInt (terminal latch + lifecycle transition + metrics +
// exactly-once finalization), the global failure-policy matrix, cooperative
// cancellation, global drain shutdown and run-state snapshots.
// Deps are ctor-injected engine SPIs (worker pool, scheduler, cycle
// controller, resolver) so tests can substitute fakes; metrics/token/
// progress/app-activity modules are fetched per run via ModuleManager quiet
// getters — the resolver purity contract is preserved (it never reads
// ModuleManager; perf ceilings arrive as an explicit argument).
// Deviation notes vs §5.7 text: LxPerformanceConstraintsInt is fetched via
// the quiet ModuleManager.getPerformanceConstraints() (null == the
// documented unconstrained sentinel inside the resolver) instead of a
// per-run requireModule error log; there is no isAutoUnregister() contract
// on LxWorkloadInt, so registrations persist until explicit
// unregisterWorkload; cycle-loop TERMINATED folds into the task CANCELLED
// bucket (see ExecutionTaskProcessorAdapter doc); a task may satisfy the
// processor role through EITHER LxTaskProcessorInt OR LxCycleProcessorInt
// (the adapter routes the latter into the Core-owned cycle loop).
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk releases the manager's external hooks on NON-exiting
// shutdowns — the abandon watchdog thread, the app-activity
// subscription and the JVM shutdown hook. Run/state bookkeeping
// (activeRuns/workloadRegistry/abandonedRuns) is deliberately NOT
// cleared: the drain already finalized runs and leftovers belong to
// b-05's abandoned registry.
public class ExecutionManagerModule implements LxExecutionManagerInt, LxAppActivityListenerInt, LxTeardownInt {

    // CONSTANTS
    private static final long AWAIT_POLL_SLICE_MILLIS = 50L;
    private static final long SHUTDOWN_ESCALATION_WAIT_MILLIS = 1000L;
    private static final int MAX_LIFECYCLE_HOPS = 8;
    private static final String ABANDON_WATCHDOG_THREAD_NAME = "execution-abandon-watchdog";
    private static final long ABANDON_WATCH_POLL_MILLIS = 100L;
    private static final long ABANDON_INTERRUPT_GRACE_MILLIS = 250L;
    private static final String ABANDON_ESCALATION_REASON = "cancellation-abandon-escalation";
    private static final String ABANDON_FINALIZE_REASON = "cancellation-abandoned";
    // ur-08a: the workload registry runs on a dedicated NON-ROOT
    // universal-registry store (own MUTATION_LOCK domain, consumer-owned
    // and never LOCKed because workload registration legitimately
    // continues after the core bootstrap window closes)
    private static final String WORKLOAD_REGISTRY_ID = "core-execution-workload-registry";
    private static final String OWNER_EXECUTION_MANAGER = "execution-manager-module";

    // VARIABLES
    private final WorkerPoolInt workerPool;
    private final ExecutionSchedulerInt scheduler;
    private final CycleControllerInt cycleController;
    private final ConfigurationResolverInt configurationResolver;
    // ur-08a: registeredWorkloads migrated onto the universal registry —
    // workload registrations are long-lived named entries (register once,
    // explicit unregister), the true-registry profile. activeRuns stays a
    // ConcurrentHashMap ON PURPOSE (NOT-A-REGISTRY, see
    // plan/universal-registry/research/ur-08-disposition.md): every
    // finalized run would leave a REMOVED tombstone retaining the whole
    // ActiveWorkloadRun graph for the registry lifetime — an unbounded
    // leak on the run-churn path — and the map participates in the
    // admission/finalization concurrency protocol (atomic conditional
    // remove, live values() sweeps coordinated with the inFlightRuns CAS
    // counter), which is a concurrency structure, not a named registry
    private final RegistryModule workloadRegistry;
    private final ConcurrentHashMap<String, ActiveWorkloadRun> activeRuns;
    // b-05 — bounded audit registry of force-finalized (ABANDONED) runs:
    // keeps zombies observable after activeRuns.remove and carries the
    // uncapped late-outcome counters. Residency bound
    // O(EXECUTION_MODULE_ABANDONED_RUNS_MAX x (1 +
    // MAX_LATE_OUTCOMES_PER_RUN)); -1 = operator-accepted unlimited,
    // 0 = disabled, >0 = cap with oldest-by-abandonedAtNanos FIFO
    // eviction (O(cap) min-scan on overflow put only). abandonedRunsLock
    // serializes the size-check+evict+put section so the bound holds
    // under concurrent force-finalizes; reads stay lock-free
    private final ConcurrentHashMap<String, AbandonedRunRecord> abandonedRuns;
    private final Object abandonedRunsLock;
    // hard-A/B-UNREGISTER-TOCTOU — single monitor pairing
    // unregisterWorkload's active-run scan + registry removal with
    // runWorkload's admission-time registry re-validation + activeRuns
    // publication, so a run can never slip between "no active run seen"
    // and "workload entry removed". Critical sections are tiny (map
    // scan / one keyed registry op / one CHM put) and never span task
    // execution, so the hot dispatch path is not serialized
    private final Object admissionGate;
    private final AtomicLong runSequence;
    private final AtomicInteger inFlightRuns;
    private final AtomicBoolean shutdownInitiated;
    private final AtomicBoolean appActivitySubscribed;
    private final AtomicBoolean shutdownHookRegistered;
    private final AtomicBoolean shutdownHookRemoved;
    private final AtomicBoolean abandonWatchdogRunning;
    private volatile Thread abandonWatchdogThread;

    // lifecycle-hardening b-03: the subscription id returned by
    // LxAppActivityInt.subscribe — retained so stop() can unsubscribe
    // the exact listener registration instead of leaking it
    private volatile String appActivitySubscriptionId;

    // lifecycle-hardening b-03: the registered JVM shutdown-hook thread,
    // retained so stop() can removeShutdownHook the exact instance —
    // Runtime requires the identical Thread object
    private volatile Thread executionShutdownHook;

    // CONSTRUCTORS
    public ExecutionManagerModule(
        WorkerPoolInt workerPool,
        ExecutionSchedulerInt scheduler,
        CycleControllerInt cycleController,
        ConfigurationResolverInt configurationResolver
    ) {
        this.workerPool = workerPool;
        this.scheduler = scheduler;
        this.cycleController = cycleController;
        this.configurationResolver = configurationResolver;
        this.workloadRegistry = new RegistryModule(WORKLOAD_REGISTRY_ID, false);
        this.activeRuns = new ConcurrentHashMap<>();
        this.abandonedRuns = new ConcurrentHashMap<>();
        this.abandonedRunsLock = new Object();
        this.admissionGate = new Object();
        this.runSequence = new AtomicLong(0L);
        this.inFlightRuns = new AtomicInteger(0);
        this.shutdownInitiated = new AtomicBoolean(false);
        this.appActivitySubscribed = new AtomicBoolean(false);
        this.shutdownHookRegistered = new AtomicBoolean(false);
        this.shutdownHookRemoved = new AtomicBoolean(false);
        this.abandonWatchdogRunning = new AtomicBoolean(false);
        this.abandonWatchdogThread = null;
        this.appActivitySubscriptionId = null;
        this.executionShutdownHook = null;
    }

    // GETTERS & SETTERS — diagnostic surface only, not part of the SPI
    public int getRegisteredWorkloadCount() { return this.workloadRegistry.getRegisteredKeys().size(); }
    public int getActiveRunCount() { return this.activeRuns.size(); }
    public int getAbandonedRunCount() { return this.abandonedRuns.size(); }

    // ur-08a: the universal-registry store backing the workload registry;
    // a NON-ROOT consumer-owned registry that self-registers with the
    // registry-of-registries on first use. DANGEROUS-USE CONTRACT
    // (ur-16 hardening note): direct register/replace/remove calls bypass
    // the validation and duplicate guards this module applies —
    // test/bootstrap inspection only; production code must go through
    // LxExecutionManagerInt
    public RegistryModule getRegistryStore() { return this.workloadRegistry; }
    public boolean isShutdownHookRegistered() { return this.shutdownHookRegistered.get(); }
    public boolean isAbandonWatchdogRunning() { return this.abandonWatchdogRunning.get(); }

    // VALIDATORS
    private boolean validateWorkloadId(
        String workloadId
    ) {
        try {
            if (workloadId == null || workloadId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadId] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating workload id.", e);
            return false;
        }
    }

    private boolean validateRunId(
        String workloadRunId
    ) {
        try {
            if (workloadRunId == null || workloadRunId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadRunId] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating workload run id.", e);
            return false;
        }
    }

    private boolean validateListener(
        LxExecutionListenerInt listener
    ) {
        try {
            if (listener == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [listener] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating run listener.", e);
            return false;
        }
    }

    // LxExecutionManagerInt — registration
    @Override
    public ProcessingResult<String> registerWorkload(
        LxWorkloadInt workload
    ) {
        try {
            if (workload == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workload] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            String workloadId = workload.getWorkloadId();

            if (!validateWorkloadId(workloadId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            ensureWorkloadRegistryRegistered();

            // F38 review — this early check is advisory only: a
            // registration that races requestGlobalShutdown can still
            // land in the store afterwards, but the entry is inert —
            // runWorkload re-validates shutdownInitiated inside
            // admissionGate at publication time, so no run can ever be
            // admitted for it once shutdown was requested. Consumer
            // workload.validate() above must stay OUTSIDE admissionGate
            // (arbitrary consumer code never runs inside the central
            // monitor), so the check cannot be made atomic here without
            // violating that discipline; the admission gate is the
            // authoritative enforcement point.
            if (this.shutdownInitiated.get())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register workload [" + workloadId + "], global shutdown was already requested.");

            if (this.workloadRegistry.exists(workloadId))
                return ProcessingResult.error(LogStatus.ERROR, "Workload [" + workloadId + "] is already registered.");

            ProcessingResult<Boolean> workloadValidation = workload.validate();

            if (!workloadValidation.getSuccess() || !Boolean.TRUE.equals(workloadValidation.getData()))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register workload [" + workloadId + "], validation failed: " + workloadValidation.getMessage());

            RegisteredWorkload registered = new RegisteredWorkload(workload);

            // register() rejects an existing ACTIVE entry atomically under
            // the store monitor — the putIfAbsent race-loser path maps to
            // the same "already registered" error; a non-duplicate
            // rejection (LOCKED store) is reported with the store's own
            // status instead of being misreported as a duplicate
            ProcessingResult<Boolean> registerResult = this.workloadRegistry.register(OWNER_EXECUTION_MANAGER, workloadId, registered);

            if (!registerResult.getSuccess()) {
                if (this.workloadRegistry.exists(workloadId))
                    return ProcessingResult.error(LogStatus.ERROR, "Workload [" + workloadId + "] is already registered.");

                return ProcessingResult.error(registerResult.getLogStatus(), "Cannot register workload [" + workloadId + "], the workload registry store rejected the mutation.");
            }

            return ProcessingResult.success(LogStatus.INFO, "Workload [" + workloadId + "] registered for execution.", workloadId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering workload.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> unregisterWorkload(
        String workloadId
    ) {
        try {
            if (!validateWorkloadId(workloadId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot unregister workload, validations are not passed.");

            ensureWorkloadRegistryRegistered();

            // hard-A/B-UNREGISTER-TOCTOU — the active-run scan and the
            // registry removal run inside ONE admissionGate section, and
            // runWorkload's admission re-validation + activeRuns.put runs
            // inside the same gate: a run either lands in activeRuns
            // before this scan (unregister then refuses) or observes the
            // removed/replaced entry at admission and is discarded — the
            // scan-then-remove window can no longer admit a run for an
            // unregistered workload. Registry calls inside the gate take
            // the store's own MUTATION_LOCK; lock order is always
            // admissionGate -> MUTATION_LOCK and the store never calls
            // back into this module, so no deadlock cycle exists. No
            // ProcessingResult is constructed inside the monitor —
            // outcomes are captured as plain values and reported after
            // release (same discipline as the pool's permitGate)
            String conflictingRunId = null;
            RegisteredWorkload removedWorkload = null;
            ProcessingResult<Boolean> removeResult = null;

            synchronized (this.admissionGate) {
                for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                    if (workloadId.equals(activeRun.getWorkloadId())) {
                        conflictingRunId = activeRun.getRun().getRunId();
                        break;
                    }
                }

                if (conflictingRunId == null) {
                    removedWorkload = this.workloadRegistry.get(workloadId, RegisteredWorkload.class);

                    if (removedWorkload != null)
                        removeResult = this.workloadRegistry.remove(workloadId);
                }
            }

            if (conflictingRunId != null) {
                ProcessingResult.error(LogStatus.WARNING, "Cannot unregister workload [" + workloadId + "], run [" + conflictingRunId + "] is still active.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot unregister workload, a run is still active.");
            }

            // the universal keyed remove() rejects an absent entry and
            // returns no payload, so the entry is fetched first; a
            // concurrent removal between the fetch and the remove leaves
            // the desired end state (workload gone) and still reports
            // success — only a still-present entry makes the store
            // rejection a real failure
            if (removedWorkload == null)
                return ProcessingResult.error(LogStatus.WARNING, "Workload [" + workloadId + "] is not registered.");

            if (!removeResult.getSuccess() && this.workloadRegistry.exists(workloadId))
                return ProcessingResult.error(removeResult.getLogStatus(), "Cannot unregister workload [" + workloadId + "], the workload registry store rejected the removal.");

            return ProcessingResult.success(LogStatus.INFO, "Workload [" + workloadId + "] unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering workload.", e);
        }
    }

    // LxExecutionManagerInt — run orchestration
    @Override
    public ProcessingResult<String> runWorkload(
        String workloadId
    ) {
        // rollback state for the catch below — the run built by this
        // call and whether its capacity slot was reserved
        ActiveWorkloadRun escapedRun = null;
        boolean runSlotReserved = false;

        try {
            if (!validateWorkloadId(workloadId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload, validations are not passed.");

            ensureWorkloadRegistryRegistered();

            ExecutionModule executionModule = fetchExecutionModule();

            if (!executionModule.EXECUTION_MODULE_ENABLED)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], the execution module is disabled.");

            if (this.shutdownInitiated.get())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], global shutdown was already requested.");

            // lifecycle-hardening c-03 admission gate — BEFORE any
            // task-run slot allocation: a rejection surfaces as a normal
            // error result and the shed guards in the dispatch path stay
            // as the observability layer. The bounded PRESSURE defer
            // sleeps on the CALLING thread with no lock held; skip/
            // reject paths stay counted through the policy counters
            AdmissionDecision workloadAdmission = evaluateWorkloadAdmission(workloadId);

            if (workloadAdmission != AdmissionDecision.ADMIT)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot run workload [" + workloadId + "]: " + workloadAdmission.getRejectionReason() + ".");

            RegisteredWorkload registered = this.workloadRegistry.get(workloadId, RegisteredWorkload.class);

            if (registered == null)
                return ProcessingResult.error(LogStatus.ERROR, "Workload [" + workloadId + "] is not registered.");

            // advisory fast-path only — the real ceiling enforcement is
            // the atomic reservation at dispatch (<= 0 means unlimited,
            // so the check itself is gated on a positive ceiling)
            if (executionModule.EXECUTION_MODULE_MAX_WORKLOADS > 0
                && this.inFlightRuns.get() >= executionModule.EXECUTION_MODULE_MAX_WORKLOADS)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], the max concurrent workloads ceiling [" + executionModule.EXECUTION_MODULE_MAX_WORKLOADS + "] is reached.");

            ensureAppActivitySubscription();
            ensureExecutionShutdownHook();

            LxWorkloadInt workload = registered.getWorkload();
            String runId = "wrun-" + workloadId + "-" + this.runSequence.incrementAndGet();
            WorkloadRun run = new WorkloadRun(runId, workload);

            LifecycleControllerModule lifecycle = new LifecycleControllerModule(runId);
            lifecycle.transition(ExecutionLifecycleState.READY, "run-accepted");
            lifecycle.transition(ExecutionLifecycleState.RUNNING, "run-dispatching");

            // D6/ki-12 — bind the authoritative lifecycle controller so
            // WorkloadRun.getState() derives from it instead of a
            // divergent volatile mirror
            run.bindLifecycle(lifecycle);

            // cancellation token — workload scope, direct child of the global root
            ExecutionCancellationTokenModule tokenModule = fetchTokenModule();

            if (tokenModule == null) {
                driveLifecycleToTerminal(lifecycle, ExecutionLifecycleState.FAILED, "cancellation-token-unavailable");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], the execution cancellation token module is not available.");
            }

            ProcessingResult<ExecutionCancellationToken> tokenResult = tokenModule.createToken(runId);

            if (!tokenResult.getSuccess() || tokenResult.getData() == null) {
                driveLifecycleToTerminal(lifecycle, ExecutionLifecycleState.FAILED, "cancellation-token-create-failed");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], failed to create the workload cancellation token.");
            }

            ExecutionCancellationToken workloadToken = tokenResult.getData();
            run.setCancellationToken(workloadToken);

            // LOG-06 — workload-scope perf lifecycle marker; paired by
            // emitWorkloadFinished on every terminal notification path
            ExecutionTaskLogSupport.emitWorkloadStarted(runId);

            // workload-level validation + task fetch — once per run
            ProcessingResult<Boolean> workloadValidation = workload.validate();

            if (!workloadValidation.getSuccess() || !Boolean.TRUE.equals(workloadValidation.getData())) {
                attachRegisteredListeners(run, registered);
                ProcessingResult<Boolean> ignored = failRunBeforeDispatch(run, lifecycle, workloadToken, "workload-validation-failed: " + workloadValidation.getMessage());
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], validation failed: " + workloadValidation.getMessage());
            }

            ProcessingResult<List<LxTaskInt>> tasksResult = workload.fetchTasks();

            if (!tasksResult.getSuccess() || tasksResult.getData() == null) {
                attachRegisteredListeners(run, registered);
                ProcessingResult<Boolean> ignored = failRunBeforeDispatch(run, lifecycle, workloadToken, "fetch-tasks-failed: " + tasksResult.getMessage());
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], fetchTasks failed: " + tasksResult.getMessage());
            }

            List<LxTaskInt> tasks = tasksResult.getData();

            // progress opt-out — perpetual maintenance workloads
            // (LxWorkloadInt.isProgressReportingEnabled) suppress BOTH
            // bar levels: a 0%-forever bar repaints into fresh
            // console/scrollback lines forever, which is noise
            boolean progressEnabled = workload == null
                || workload.isProgressReportingEnabled();

            // progress + metrics handles — quiet fetches, null-safe per contract
            LxProgressSessionInt workloadProgress = progressEnabled
                ? startWorkloadProgress(runId, workload, tasks.size()) : null;
            ExecutionMetricsRegistryModule metricsRegistry = fetchMetricsRegistry();
            LxExecutionMetricsInt workloadMetrics = createWorkloadMetricsHandle(metricsRegistry, runId);

            // perf ceilings — fetched ONCE per run, passed explicitly to the
            // pure resolver (null == unconstrained sentinel per its contract)
            LxPerformanceConstraintsInt perfConstraints = ModuleManager.getPerformanceConstraints();

            // build phase — every task gets a TaskRun + context + adapter even
            // when an earlier task failed validation/resolution, so the
            // orphan-failure path below can report uniform per-task events
            String buildError = null;
            ExecutionFailurePolicy failurePolicy = resolveFailurePolicy(executionModule);
            Map<String, LifecycleControllerInt> taskLifecycles = new HashMap<>();

            for (int i = 0; i < tasks.size(); i++) {
                LxTaskInt task = tasks.get(i);
                String taskRunId = runId + "-task-" + i;

                TaskPreparation preparation = prepareTaskProfile(workload, task, executionModule, perfConstraints, i);

                if (preparation.getErrorMessage() != null && buildError == null)
                    buildError = preparation.getErrorMessage();

                ExecutionCancellationTokenModule tokenModuleRef = tokenModule;
                ProcessingResult<ExecutionCancellationToken> taskTokenResult = tokenModuleRef.createChildToken(workloadToken, taskRunId);

                ExecutionCancellationToken taskToken = taskTokenResult.getSuccess() ? taskTokenResult.getData() : null;

                if (taskToken == null && buildError == null)
                    buildError = "task-token-create-failed at index [" + i + "]";

                LifecycleControllerModule taskLifecycle = new LifecycleControllerModule(taskRunId);
                taskLifecycle.transition(ExecutionLifecycleState.READY, "task-accepted");
                taskLifecycles.put(taskRunId, taskLifecycle);

                LxExecutionMetricsInt taskMetrics = createTaskMetricsHandle(metricsRegistry, runId, taskRunId);
                LxProgressSessionInt taskProgress = progressEnabled
                    ? startTaskProgress(taskRunId, workloadProgress) : null;

                ExecutionTaskContext taskContext = new ExecutionTaskContext(
                    workloadId,
                    runId,
                    task == null ? "task-" + i : task.getTaskId(),
                    workloadToken,
                    taskToken,
                    taskMetrics,
                    workloadProgress,
                    taskProgress,
                    preparation.getProfile(),
                    workload.getConfiguration(),
                    this
                );

                ExecutionTaskProcessorAdapter adapter = new ExecutionTaskProcessorAdapter(task, this.cycleController, failurePolicy);
                TaskRun taskRun = new TaskRun(taskRunId, i, adapter, run);
                taskRun.setProfile(preparation.getProfile());
                taskRun.setContext(taskContext);
                taskRun.setCancellationToken(taskToken);
                // D6/ki-12 — same lifecycle binding as the workload run;
                // the controller was created above before this TaskRun
                taskRun.bindLifecycle(taskLifecycle);
                adapter.bindTaskRun(taskRun);

                run.addTaskRun(taskRun);

                // LOG-06 — per-task log/perf start bracket at the same
                // point the nested task progress bar is created; every
                // built task reaches exactly one terminal emitTaskFinished
                ExecutionTaskLogSupport.emitTaskStarted(taskRun);
            }

            // shared workload context + run state record
            ExecutionWorkloadContext workloadContext = new ExecutionWorkloadContext(
                workloadId,
                runId,
                workloadToken,
                workloadMetrics,
                workloadProgress,
                workload.getConfiguration(),
                this
            );

            run.setContext(workloadContext);

            ActiveWorkloadRun activeRun = new ActiveWorkloadRun(workloadId, run, lifecycle, workloadToken, workloadContext);
            escapedRun = activeRun;

            // b-06 — wire the once-only cancel-observation hook BEFORE
            // the run can be cancelled: the first engine checkpoint/poll
            // that sees the cancel stamps the acknowledgement and drives
            // STOP_REQUESTED -> STOPPING. Foreign tokens have no hook —
            // their runs simply never report an acknowledgement
            wireCancelObservation(activeRun);

            // register per-task lifecycle/progress handles for the listener
            List<TaskRun> builtTaskRuns = run.getTaskRuns();

            for (int i = 0; i < builtTaskRuns.size(); i++) {
                TaskRun taskRun = builtTaskRuns.get(i);
                LxProgressSessionInt taskProgress = taskRun.getContext() instanceof ExecutionTaskContext
                    ? ((ExecutionTaskContext) taskRun.getContext()).getTaskProgress()
                    : null;

                activeRun.registerTaskRun(taskRun, taskLifecycles.get(taskRun.getTaskRunId()), taskProgress);
            }

            // shared pending-slot counter arm (AUD-001, D-EXE-3): armed
            // once to the built task-run count BEFORE any dispatch path
            // runs, so every terminal accounting path — accepted slot
            // completion, rejected/undispatched slot synthesis, null
            // slot — decrements the same counter and the
            // workload-finished notification can only fire after every
            // built slot reached exactly one terminal accounting. The
            // scheduler/strategy tryArm fallbacks are no-ops against
            // this already-armed counter
            run.tryArmPendingTaskCount(builtTaskRuns.size());

            attachRegisteredListeners(run, registered);

            // atomic admission reservation — the ceiling check at the
            // top of this method is only an advisory fast-path; the real
            // enforcement is this CAS loop so no interleaving can push
            // inFlightRuns above a positive EXECUTION_MODULE_MAX_WORKLOADS
            // (<= 0 reserves unconditionally — unlimited). A rejected run
            // was fully built but never registered nor counted: it is
            // unwound via discardUnadmittedRun — no counter touch, and
            // (D3/ki-09) exactly one FAILED onWorkloadFinished still
            // reaches the already-attached consumer listeners, mirroring
            // failRunBeforeDispatch's synthesized-result contract.
            runSlotReserved = tryReserveInFlightSlot(executionModule.EXECUTION_MODULE_MAX_WORKLOADS);

            if (!runSlotReserved) {
                discardUnadmittedRun(activeRun, "admission-ceiling");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], the max concurrent workloads ceiling [" + executionModule.EXECUTION_MODULE_MAX_WORKLOADS + "] is reached.");
            }

            run.addListener(new RunAggregationListener(activeRun, metricsRegistry, failurePolicy, executionModule));

            // hard-A/B-UNREGISTER-TOCTOU — admission is the second half
            // of the unregister gate: inside the SAME admissionGate
            // section unregisterWorkload uses for scan+remove, the
            // registry entry is re-validated by IDENTITY (== registered)
            // and only then is the run published into activeRuns. A
            // workload unregistered — or removed and re-registered,
            // which yields a different RegisteredWorkload instance —
            // during the build window is rejected here and the fully
            // built run is discarded through the same exactly-once
            // unwind as the ceiling rejection; the in-flight slot
            // reserved above is released exactly once and the consumer
            // listeners still observe one FAILED onWorkloadFinished.
            // F38 — the same gate section also re-checks
            // shutdownInitiated: requestGlobalShutdown sets the flag
            // INSIDE this monitor, so a run can never be published into
            // activeRuns (and dispatched) after shutdown was requested —
            // it is discarded here with the "global-shutdown" reason
            // before it can reach scheduleWorkload
            boolean admissionRejected = false;
            boolean rejectedByShutdown = false;

            synchronized (this.admissionGate) {
                if (this.shutdownInitiated.get())
                    rejectedByShutdown = true;
                else if (this.workloadRegistry.get(workloadId, RegisteredWorkload.class) == registered)
                    this.activeRuns.put(runId, activeRun);
                else
                    admissionRejected = true;
            }

            if (admissionRejected || rejectedByShutdown) {
                discardUnadmittedRun(activeRun, rejectedByShutdown ? "global-shutdown" : "workload-unregistered");
                this.inFlightRuns.decrementAndGet();
                activeRun.getCompletionLatch().countDown();

                if (rejectedByShutdown)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], run [" + runId + "] was discarded because global shutdown was already requested.");

                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], run [" + runId + "] was discarded because the workload registration was removed during preparation.");
            }

            if (this.workerPool instanceof ExecutionWorkerPoolModule)
                ((ExecutionWorkerPoolModule) this.workerPool).registerOwnerToken(runId, workloadToken);

            // pre-dispatch build failure — fail every slot synchronously so
            // per-task + workload-finished events still fire exactly once
            if (buildError != null) {
                // pre-dispatch build failure — at this point no slot can
                // have been accepted, so the shared-counter reconcile
                // marks every slot REJECTED and fails it exactly once
                // through run.getPendingTaskCount(); per-task +
                // workload-finished events still fire exactly once
                TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(run, builtTaskRuns, run.getPendingTaskCount(), buildError);
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], run [" + runId + "] failed during preparation: " + buildError);
            }

            // empty workload — the scheduler accepts but never fires events;
            // synthesize the terminal notification on this thread
            if (run.getTaskRuns().isEmpty()) {
                ProcessingResult<Boolean> ignored = completeEmptyRun(activeRun);
                return ProcessingResult.success(LogStatus.INFO, "Workload [" + workloadId + "] run [" + runId + "] completed with no task runs.", runId);
            }

            ProcessingResult<Boolean> scheduleResult = this.scheduler.scheduleWorkload(run, workloadContext);

            if (!scheduleResult.getSuccess()) {
                // AUD-001 (D-EXE-4) — mark-based dispatch reconciliation;
                // the terminalTaskCount heuristic is gone: terminal
                // notifications prove nothing about acceptance because an
                // accepted task may still be in flight when the scheduler
                // returns its error

                // narrow pass first: synthesize FAILED only for slots
                // explicitly marked REJECTED with no terminal outcome
                // (a foreign conforming scheduler may mark rejected
                // without synthesizing) plus null-slot accounting; it
                // never touches NOT_SUBMITTED, SUBMISSION_IN_PROGRESS or
                // ACCEPTED slots
                failDispatchRejectedTaskRunsQuietly(run, builtTaskRuns, "schedule-failed: " + scheduleResult.getMessage());

                int provenAccepted = countProvenAcceptedTaskRuns(builtTaskRuns);
                int ambiguous = countAmbiguousTaskRuns(builtTaskRuns);

                if (provenAccepted > 0) {
                    // partial dispatch already entered — accepted tasks
                    // finalize through the listener path and are never
                    // falsified by this error; ambiguous slots are left
                    // untouched for real terminal events or explicit
                    // force-finalization (D-EXE-6)
                    ProcessingResult.error(LogStatus.WARNING, "Workload run [" + runId + "] schedule returned an error after partial dispatch; the run will finalize through listener events.");
                }
                else if (ambiguous == 0) {
                    // proven zero-accepted — every slot is terminal or
                    // REJECTED-synthesized above, so the shared counter
                    // already fired the workload-finished notification
                    // exactly once
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot run workload [" + workloadId + "], run [" + runId + "] could not be dispatched: " + scheduleResult.getMessage());
                }
                else {
                    // acceptance unknown — a non-conforming foreign
                    // scheduler returned an error without marking its
                    // slots; the manager must NOT synthesize FAILED for
                    // possibly-accepted tasks, so the run stays tracked
                    // and can still finish via real terminal events or
                    // explicit force-finalization (D-EXE-6, OQ-2)
                    ProcessingResult.error(LogStatus.WARNING, "Workload run [" + runId + "] schedule returned an error with unmarked task runs; acceptance is unknown, the run stays tracked and will finalize through listener events or explicit force-finalization.");
                }
            }

            return ProcessingResult.success(LogStatus.INFO, "Workload [" + workloadId + "] run [" + runId + "] dispatched for execution.", runId);
        }
        catch (Throwable t) {
            // compensating rollback — a Throwable/Error escape after
            // registration must not leak the capacity slot, the
            // activeRuns entry or the completion latch; the finalized
            // CAS inside the rollback paths keeps this exactly-once
            // against runs that already reached a designed terminal path
            rollbackEscapedRun(escapedRun, runSlotReserved);
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running workload.", t);
        }
    }

    // lifecycle-hardening c-03 — run-entry admission consult; the
    // policy contract guarantees no throw into the caller, and the
    // defensive catch converts a foreign policy breach into the
    // preallocated POLICY rejection (fail closed) rather than
    // admitting or propagating
    private AdmissionDecision evaluateWorkloadAdmission(
        String workloadId
    ) {
        try {
            return ModuleManager.getAdmissionPolicy().evaluateWithDefer(
                AdmissionContext.snapshot(
                    AdmissionContext.WORK_KIND_WORKLOAD,
                    workloadId,
                    false
                )
            );
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating workload admission.", t);
            return AdmissionDecision.AdmissionRejection.POLICY;
        }
    }

    @Override
    public ProcessingResult<String> runWorkloadSync(
        String workloadId
    ) {
        try {
            ProcessingResult<String> runResult = runWorkload(workloadId);

            if (!runResult.getSuccess())
                return runResult;

            String runId = runResult.getData();

            if (runId == null)
                return ProcessingResult.error(LogStatus.ERROR, "Run workload returned no run id.");

            ActiveWorkloadRun activeRun = this.activeRuns.get(runId);

            if (activeRun == null)
                return ProcessingResult.success(LogStatus.INFO, "Workload run [" + runId + "] already reached a terminal state.", runId);

            ExecutionModule executionModule = fetchExecutionModule();
            long budgetMillis = executionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;

            boolean completed = awaitLatch(activeRun.getCompletionLatch(), budgetMillis);

            if (!completed)
                ProcessingResult.error(LogStatus.WARNING, "runWorkloadSync timed out after [" + budgetMillis + "] ms for run [" + runId + "]; the run is still tracked.");

            return ProcessingResult.success(LogStatus.INFO, "Workload run [" + runId + "] sync wait finished.", runId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running workload synchronously.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> requestWorkloadCancellation(
        String workloadRunId,
        String reason
    ) {
        try {
            if (!validateRunId(workloadRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot cancel workload, validations are not passed.");

            if (reason == null || reason.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [reason] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot cancel workload, validations are not passed.");
            }

            ExecutionModule executionModule = fetchExecutionModule();

            if (!executionModule.EXECUTION_MODULE_CANCELLATION_ENABLED)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot cancel workload [" + workloadRunId + "], cancellation is disabled by the execution module.");

            ActiveWorkloadRun activeRun = fetchActiveRun(workloadRunId);

            if (activeRun == null)
                return ProcessingResult.error(LogStatus.WARNING, "No active workload run matches [" + workloadRunId + "].");

            // lifecycle first (best-effort — may already be terminal or
            // stop-requested), then the cooperative token cancel
            activeRun.getLifecycle().transition(ExecutionLifecycleState.STOP_REQUESTED, "cancel-requested: " + reason);

            ProcessingResult<Boolean> cancelResult = activeRun.getWorkloadToken().requestCancellation(reason, false);

            if (!cancelResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot cancel workload [" + workloadRunId + "], token cancellation failed.");

            // abandon watchdog (ki-11/D5) — stamp the first cooperative
            // cancel and lazily start the daemon watchdog when the opt-in
            // EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS is > 0
            markRunCancellationRequested(activeRun, executionModule);

            return ProcessingResult.success(LogStatus.INFO, "Cancellation requested for workload run [" + workloadRunId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting workload cancellation.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> requestGlobalShutdown(
        long drainTimeoutMillis
    ) {
        try {
            ExecutionModule executionModule = fetchExecutionModule();
            long drainMillis = drainTimeoutMillis > 0 ? drainTimeoutMillis : executionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;

            // F38 — the flag is set INSIDE admissionGate: runWorkload's
            // admission section re-reads the same flag under the same
            // monitor before publishing into activeRuns, so no run can
            // slip between flag-set and the activeRuns snapshot below —
            // a run that published before this section is in the
            // snapshot, a run arriving after is rejected at the gate.
            // Lock order stays admissionGate-outermost; the critical
            // section is a single atomic flag write and nothing inside
            // the gate blocks on locks the gate-holder needs (the
            // registry store's MUTATION_LOCK is only taken by other
            // admissionGate sections in the established
            // admissionGate -> MUTATION_LOCK order)
            synchronized (this.admissionGate) {
                this.shutdownInitiated.set(true);
            }
            stopAbandonWatchdog();

            List<ActiveWorkloadRun> runs = new ArrayList<>(this.activeRuns.values());

            for (int i = 0; i < runs.size(); i++) {
                ActiveWorkloadRun activeRun = runs.get(i);

                activeRun.getLifecycle().transition(ExecutionLifecycleState.STOP_REQUESTED, "global-shutdown");
                activeRun.getWorkloadToken().requestCancellation("global-shutdown", false);
                markRunCancellationRequested(activeRun, executionModule);
            }

            // cooperative drain within the budget
            awaitTermination(drainMillis);

            // escalate interruptThreads=true for stragglers, short grace, then
            // pool shutdown — shutdown must never hang past the budget
            List<ActiveWorkloadRun> stragglers = new ArrayList<>(this.activeRuns.values());

            if (!stragglers.isEmpty()) {
                for (int i = 0; i < stragglers.size(); i++) {
                    ActiveWorkloadRun activeRun = stragglers.get(i);

                    activeRun.getWorkloadToken().requestCancellation("global-shutdown-escalation", true);
                }

                awaitTermination(Math.min(drainMillis, SHUTDOWN_ESCALATION_WAIT_MILLIS));
            }

            if (this.workerPool != null)
                this.workerPool.shutdown(drainMillis);

            // force-finalize anything still tracked — daemon threads cannot
            // pin JVM exit and their slots are released best-effort
            List<ActiveWorkloadRun> remaining = new ArrayList<>(this.activeRuns.values());

            for (int i = 0; i < remaining.size(); i++)
                forceFinalizeRun(remaining.get(i));

            return ProcessingResult.success(LogStatus.INFO, "Global execution shutdown completed with drain budget [" + drainMillis + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting global shutdown.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: the execution
    // engine is core infrastructure; teardownOrder -1 places the
    // manager's hook/subscription removals BEFORE the default-band
    // candidates — in particular before ExecutionWorkerPoolModule
    // (teardownOrder 0) whose drain stragglers must not re-subscribe
    // or re-register hooks while the walk tears down
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return -1;
    }

    // lifecycle-hardening b-03 — shutdown teardown: releases ONLY the
    // manager's external hooks — abandon watchdog thread, app-activity
    // subscription, JVM shutdown hook. It deliberately does NOT drain
    // (requestGlobalShutdown already ran in the standard sequence) and
    // does NOT clear activeRuns/workloadRegistry/abandonedRuns: run
    // bookkeeping is b-05's abandoned-registry concern and clearing it
    // here would hide post-shutdown audit state. Every step is
    // best-effort and failure-isolated — the method NEVER throws and a
    // repeated call is a clean no-op returning success. A stop() that
    // observes no prior global shutdown (custom non-exiting path)
    // still performs the removals but reports a WARNING so the skipped
    // drain is observable.
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            // 1. abandon watchdog — idempotent CAS inside
            stopAbandonWatchdog();

            // 2. app-activity unsubscribe — quiet getter: never trigger
            // lazy init during teardown; the unsubscribe WARNING on an
            // unknown id is treated as already-removed, not a failure
            LxAppActivityInt appActivity = ModuleManager.getModule(LxAppActivityInt.class);
            if (appActivity != null && this.appActivitySubscribed.get()) {
                String subscriptionId = this.appActivitySubscriptionId;

                if (subscriptionId != null) {
                    try {
                        appActivity.unsubscribe(subscriptionId);
                    }
                    catch (Exception e) {
                        ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unsubscribing the execution manager from app activity.", e);
                    }
                }

                // cleared only after the unsubscribe call returned — a
                // racing ensureAppActivitySubscription may re-subscribe
                // until the flag drops, which is the honest state
                this.appActivitySubscriptionId = null;
                this.appActivitySubscribed.set(false);
            }

            // 3. JVM shutdown hook — removeShutdownHook requires the
            // identical Thread instance retained at registration;
            // IllegalStateException during JVM halt is expected (the
            // hook list is frozen) and is not a failure
            if (this.shutdownHookRegistered.get() && !this.shutdownHookRemoved.get()) {
                if (this.shutdownHookRemoved.compareAndSet(false, true)) {
                    Thread hook = this.executionShutdownHook;

                    if (hook != null) {
                        try {
                            Runtime.getRuntime().removeShutdownHook(hook);
                        }
                        catch (IllegalStateException e) {
                            // JVM already shutting down — nothing to remove
                        }
                        catch (Exception e) {
                            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing the execution shutdown hook.", e);
                        }
                    }

                    this.shutdownHookRegistered.set(false);
                    this.executionShutdownHook = null;
                }
            }

            if (!this.shutdownInitiated.get())
                return ProcessingResult.success(LogStatus.WARNING, "The execution manager stopped without a prior global shutdown drain; hooks were released but in-flight runs were not drained.", true);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The execution manager stopped; external hooks released.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the execution manager.", e);
        }
    }

    @Override
    public ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates() {
        try {
            List<WorkloadStateSnapshot> snapshots = new ArrayList<>();

            for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                ProcessingResult<WorkloadStateSnapshot> snapshotResult = activeRun.getLifecycle().fetchSnapshot();

                if (snapshotResult.getSuccess() && snapshotResult.getData() != null)
                    snapshots.add(snapshotResult.getData());
            }

            // b-05 — abandoned runs stay observable after
            // activeRuns.remove: append their ABANDONED snapshots
            // (active first, then abandoned). A record whose run is
            // still in activeRuns is skipped — the active path already
            // reports the same lifecycle controller's snapshot, so no
            // duplicate runId can appear
            for (AbandonedRunRecord record : this.abandonedRuns.values()) {
                if (this.activeRuns.containsKey(record.getWorkloadRunId()))
                    continue;

                snapshots.add(fetchAbandonedSnapshot(record));
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched [" + snapshots.size() + "] workload run states.", snapshots);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching workload states.", e);
        }
    }

    // b-05 — live audit records of force-finalized (ABANDONED) runs,
    // bounded by EXECUTION_MODULE_ABANDONED_RUNS_MAX; records are LIVE —
    // zombie late outcomes may still append after the fetch
    @Override
    public ProcessingResult<List<AbandonedRunRecord>> fetchAbandonedRuns() {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched [" + this.abandonedRuns.size() + "] abandoned run records.", new ArrayList<>(this.abandonedRuns.values()));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching abandoned runs.", e);
        }
    }

    // snapshot for one abandoned record — prefers the retained lifecycle
    // controller's own snapshot (it was driven to ABANDONED during
    // force-finalize, so it carries the honest terminal timestamps); a
    // missing/failed snapshot degrades to a synthesized ABANDONED entry
    // built from the record's own stamps
    private WorkloadStateSnapshot fetchAbandonedSnapshot(
        AbandonedRunRecord record
    ) {
        try {
            LifecycleControllerInt lifecycle = record.getLifecycleController();

            if (lifecycle != null) {
                ProcessingResult<WorkloadStateSnapshot> snapshotResult = lifecycle.fetchSnapshot();

                if (snapshotResult.getSuccess() && snapshotResult.getData() != null)
                    return snapshotResult.getData();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching abandoned-run snapshot for [" + record.getWorkloadRunId() + "].", e);
        }

        return new WorkloadStateSnapshot(
            record.getWorkloadRunId(),
            ExecutionLifecycleState.ABANDONED,
            record.getAbandonReason(),
            record.getRunStartedAtNanos(),
            record.getAbandonedAtNanos(),
            record.getAbandonedAtNanos(),
            record.getCancelRequestedAtNanos(),
            0L,
            null
        );
    }

    // F19 — map view of fetchWorkloadStates: same retention semantics
    // (activeRuns only — finalized runs are removed from tracking and drop
    // out), keyed by workload run id, returned as an unmodifiable snapshot
    // copy so callers can never mutate engine state through the map. The
    // CHM values() sweep is weakly consistent — entries may appear or
    // disappear mid-iteration, which is exactly the live-view contract
    @Override
    public ProcessingResult<Map<String, WorkloadStateSnapshot>> fetchWorkloadStateMap() {
        try {
            Map<String, WorkloadStateSnapshot> stateMap = new LinkedHashMap<>();

            for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                ProcessingResult<WorkloadStateSnapshot> snapshotResult = activeRun.getLifecycle().fetchSnapshot();

                if (snapshotResult.getSuccess() && snapshotResult.getData() != null)
                    stateMap.put(snapshotResult.getData().getRunId(), snapshotResult.getData());
            }

            // b-05 — same abandoned-run merge as fetchWorkloadStates:
            // force-finalized runs stay observable keyed by run id
            for (AbandonedRunRecord record : this.abandonedRuns.values()) {
                if (this.activeRuns.containsKey(record.getWorkloadRunId()))
                    continue;

                WorkloadStateSnapshot snapshot = fetchAbandonedSnapshot(record);

                if (snapshot != null)
                    stateMap.put(snapshot.getRunId(), snapshot);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched workload state map for [" + stateMap.size() + "] tracked runs.", Collections.unmodifiableMap(stateMap));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching workload state map.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> awaitTermination(
        long timeoutMillis
    ) {
        try {
            long deadlineNanos = timeoutMillis > 0
                ? System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
                : System.nanoTime();

            while (true) {
                boolean allDone = true;

                for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                    if (activeRun.getCompletionLatch().getCount() > 0) {
                        allDone = false;
                        break;
                    }
                }

                if (allDone)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "All active workload runs reached a terminal state.", true);

                long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());

                if (remainingMillis <= 0)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "awaitTermination timed out with [" + this.activeRuns.size() + "] runs still active.", false);

                try {
                    Thread.sleep(Math.min(AWAIT_POLL_SLICE_MILLIS, remainingMillis));
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "awaitTermination was interrupted.", false);
                }
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while awaiting termination.", e);
        }
    }

    @Override
    public ProcessingResult<String> addRunListener(
        String workloadRunId,
        LxExecutionListenerInt listener
    ) {
        try {
            if (!validateRunId(workloadRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot add run listener, validations are not passed.");

            if (!validateListener(listener))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot add run listener, validations are not passed.");

            ensureWorkloadRegistryRegistered();

            ActiveWorkloadRun activeRun = this.activeRuns.get(workloadRunId);

            if (activeRun != null) {
                activeRun.getRun().addListener(listener);
                return ProcessingResult.success(LogStatus.INFO, "Run listener added to active workload run [" + workloadRunId + "].", workloadRunId);
            }

            RegisteredWorkload registered = this.workloadRegistry.get(workloadRunId, RegisteredWorkload.class);

            if (registered != null) {
                registered.addListener(listener);
                return ProcessingResult.success(LogStatus.INFO, "Run listener added to registered workload [" + workloadRunId + "].", workloadRunId);
            }

            return ProcessingResult.error(LogStatus.WARNING, "No active run or registered workload matches [" + workloadRunId + "].");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while adding run listener.", e);
        }
    }

    // LxAppActivityListenerInt — deactivation fans out as a cooperative
    // workload-token cancel on every active run; never blocks
    @Override
    public void onAppActivityChanged(
        boolean active,
        String reason
    ) {
        try {
            if (active)
                return;

            String cancelReason = "app-deactivated" + (reason == null || reason.isEmpty() ? "" : ": " + reason);
            ExecutionModule executionModule = fetchExecutionModule();

            for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                try {
                    activeRun.getLifecycle().transition(ExecutionLifecycleState.STOP_REQUESTED, cancelReason);
                    activeRun.getWorkloadToken().requestCancellation(cancelReason, false);
                    markRunCancellationRequested(activeRun, executionModule);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while propagating app deactivation to run [" + activeRun.getRun().getRunId() + "].", e);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while handling app activity change.", e);
        }
    }

    // OTHER — run-build helpers
    // validates the task + its configs and resolves the profile ONCE;
    // returns a holder carrying either the resolved profile or the first
    // build error (resolution is pure, so a single resolve per task per
    // run satisfies the §5.7 contract)
    private TaskPreparation prepareTaskProfile(
        LxWorkloadInt workload,
        LxTaskInt task,
        ExecutionModule executionModule,
        LxPerformanceConstraintsInt perfConstraints,
        int taskIndex
    ) {
        try {
            if (task == null)
                return TaskPreparation.error("task at index [" + taskIndex + "] is null");

            ProcessingResult<Boolean> taskValidation = task.validate();

            if (!taskValidation.getSuccess() || !Boolean.TRUE.equals(taskValidation.getData()))
                return TaskPreparation.error("task [" + task.getTaskId() + "] validation failed: " + taskValidation.getMessage());

            boolean hasProcessorRole = task instanceof LxTaskProcessorInt || task instanceof LxCycleProcessorInt;

            if (!hasProcessorRole)
                return TaskPreparation.error("task [" + task.getTaskId() + "] implements neither LxTaskProcessorInt nor LxCycleProcessorInt");

            if (task.getConfiguration() != null) {
                ProcessingResult<Boolean> configValidation = task.getConfiguration().validate();

                if (!configValidation.getSuccess() || !Boolean.TRUE.equals(configValidation.getData()))
                    return TaskPreparation.error("task [" + task.getTaskId() + "] configuration validation failed: " + configValidation.getMessage());
            }

            if (workload.getConfiguration() != null) {
                ProcessingResult<Boolean> workloadConfigValidation = workload.getConfiguration().validate();

                if (!workloadConfigValidation.getSuccess() || !Boolean.TRUE.equals(workloadConfigValidation.getData()))
                    return TaskPreparation.error("workload configuration validation failed: " + workloadConfigValidation.getMessage());
            }

            if (this.configurationResolver == null)
                return TaskPreparation.error("configuration resolver is not available");

            ProcessingResult<LxExecutionProfileInt> resolveResult = this.configurationResolver.resolve(workload, task, executionModule, perfConstraints);

            if (!resolveResult.getSuccess() || resolveResult.getData() == null)
                return TaskPreparation.error("profile resolution failed for task [" + task.getTaskId() + "]: " + resolveResult.getMessage());

            return TaskPreparation.success(resolveResult.getData());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating/resolving task at index [" + taskIndex + "].", e);
            return TaskPreparation.error("exception while preparing task at index [" + taskIndex + "]");
        }
    }

    private void attachRegisteredListeners(
        WorkloadRun run,
        RegisteredWorkload registered
    ) {
        try {
            List<LxExecutionListenerInt> listeners = registered.getListeners();

            for (int i = 0; i < listeners.size(); i++)
                run.addListener(listeners.get(i));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while attaching registered listeners.", e);
        }
    }

    private ProcessingResult<Boolean> failRunBeforeDispatch(
        WorkloadRun run,
        LifecycleControllerInt lifecycle,
        LxCancellationTokenInt workloadToken,
        String reason
    ) {
        try {
            if (workloadToken != null)
                workloadToken.requestCancellation(reason, false);

            driveLifecycleToTerminal(lifecycle, ExecutionLifecycleState.FAILED, reason);

            // synthesized terminal notification so consumer listeners still
            // observe exactly one onWorkloadFinished for the failed run
            WorkloadRunResult result = aggregateWorkloadResult(run, WorkloadOutcome.FAILED, reason);

            ExecutionTaskLogSupport.emitWorkloadFinished(result);
            notifyWorkloadFinishedListeners(run, result);

            recordWorkloadMetricsQuietly(result);
            releaseSharedDataQuietly(run);
            releaseSchedulerBookkeepingQuietly(run.getRunId());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Pre-dispatch failure finalized for run [" + run.getRunId() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while failing run before dispatch.", e);
        }
    }

    // AUD-001 (D-EXE-4) — schedule-error reconciliation helpers. The
    // manager never guesses acceptance: it counts only PROVEN accepted
    // slots (dispatch-state ACCEPTED or worker-start evidence
    // startedAtNanos > 0) and treats bare NOT_SUBMITTED /
    // SUBMISSION_IN_PROGRESS slots with no terminal outcome as
    // ambiguous — a non-conforming foreign scheduler may have accepted
    // them without marking, so they are never synthesized FAILED here
    // (explicit force-finalization remains the escape, D-EXE-6)
    private void failDispatchRejectedTaskRunsQuietly(
        WorkloadRun run,
        List<TaskRun> taskRuns,
        String reason
    ) {
        try {
            TaskRunExecutionSupport.failDispatchRejectedTaskRuns(run, taskRuns, run == null ? null : run.getPendingTaskCount(), reason);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while failing dispatch-rejected task runs.", e);
        }
    }

    private int countProvenAcceptedTaskRuns(
        List<TaskRun> taskRuns
    ) {
        try {
            int provenAccepted = 0;

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null)
                    continue;

                if (taskRun.getDispatchState() == TaskDispatchState.ACCEPTED || taskRun.getStartedAtNanos() > 0L)
                    provenAccepted++;
            }

            return provenAccepted;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while counting proven accepted task runs.", e);
            return 0;
        }
    }

    private int countAmbiguousTaskRuns(
        List<TaskRun> taskRuns
    ) {
        try {
            int ambiguous = 0;

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null)
                    continue;

                if (taskRun.getOutcome() != null)
                    continue;

                if (taskRun.getDispatchState() == TaskDispatchState.NOT_SUBMITTED
                    || taskRun.getDispatchState() == TaskDispatchState.SUBMISSION_IN_PROGRESS)
                    ambiguous++;
            }

            return ambiguous;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while counting ambiguous task runs.", e);
            return 0;
        }
    }

    private ProcessingResult<Boolean> completeEmptyRun(
        ActiveWorkloadRun activeRun
    ) {
        try {
            WorkloadRun run = activeRun.getRun();
            long finishedAtNanos = System.nanoTime();

            run.setOutcome(WorkloadOutcome.COMPLETED);
            run.setFinishedAtNanos(finishedAtNanos);

            WorkloadRunResult result = new WorkloadRunResult(
                run.getRunId(),
                run.getWorkload() == null ? null : run.getWorkload().getWorkloadId(),
                WorkloadOutcome.COMPLETED,
                finishedAtNanos - run.getStartedAtNanos(),
                0, 0, 0, 0, 0L, null
            );

            activeRun.setWorkloadResult(result);
            // no emitWorkloadFinished here — notifyWorkloadFinishedListeners
            // reaches RunAggregationListener.onWorkloadFinished, which owns
            // the exactly-once finalized claim and emits the facade finish
            notifyWorkloadFinishedListeners(run, result);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Empty workload run [" + run.getRunId() + "] completed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while completing empty run.", e);
        }
    }

    private void forceFinalizeRun(
        ActiveWorkloadRun activeRun
    ) {
        forceFinalizeRun(activeRun, "shutdown-drain-exceeded");
    }

    // shared terminal path for shutdown stragglers AND the opt-in abandon
    // watchdog (ki-11/D5) — reason names the actual cause in the forced
    // outcomes; the finalized/finished-notification CAS claims keep it
    // exactly-once against every other terminal path.
    //
    // b-04 — this path ALWAYS records ABANDONED, never FAILED: its
    // contract is precisely "declared terminal while the worker may
    // still be executing" (cancel timeout exceeded or shutdown drain
    // exceeded, or a runWorkload escape whose workers may be live).
    // FAILED stays reserved for paths where no live worker ever existed
    // (discardUnadmittedRun / failRunBeforeDispatch / dispatch-rejected
    // slots). The distinction is documented on the enum constants.
    private void forceFinalizeRun(
        ActiveWorkloadRun activeRun,
        String reason
    ) {
        try {
            if (!activeRun.getFinalized().compareAndSet(false, true))
                return;

            WorkloadRun run = activeRun.getRun();

            // b-04 review — stamp the ABANDONED declaration on the run
            // IMMEDIATELY, before the O(slots) claim loop and the
            // aggregateWorkloadResult re-stamp below: a straggler worker
            // draining the pending-task counter inside that window can
            // win tryClaimFinishedNotification and run
            // TaskRunExecutionSupport.fireWorkloadFinished, which reads
            // run.getOutcome() — without the early stamp it would see
            // null and recompute FAILED/COMPLETED, emitting a WRONG
            // onWorkloadFinished result ahead of this path's own
            // exactly-once notification. aggregateWorkloadResult later
            // re-stamps the same ABANDONED value (its forcedOutcome is
            // always non-null here, so it can never clobber the
            // declaration with a recomputed outcome)
            run.setOutcome(WorkloadOutcome.ABANDONED);

            // b-05 — PINNED INSERTION ORDER (Critic-C C-8): the audit
            // record shell is built and put into abandonedRuns
            // IMMEDIATELY here — after the finalized CAS + early outcome
            // stamp but BEFORE the tryClaimTerminalNotification
            // pre-claims, notifyWorkloadFinishedListeners and
            // activeRuns.remove below. Every zombie-observation path can
            // only fire after the claims this method takes, so the
            // record is guaranteed visible to abandonedRuns.get(runId)
            // at every observable claim-failed point; a lookup miss
            // then means a genuinely absent record (cap-evicted or
            // registry disabled), never a registration race
            AbandonedRunRecord abandonedRecord = registerAbandonedRunQuietly(activeRun, run, reason);

            // D3/ki-09 — the finished-notification claim is NOT taken
            // here anymore: the EXE-11 finding-2 rationale (a notify
            // could double-fire when stragglers drain) is stale now that
            // tryClaimFinishedNotification is the shared exactly-once CAS
            // AND every per-task terminal slot is claimed below, so
            // stragglers exit early and can never re-notify. The claim +
            // consumer fan-out happens through
            // notifyWorkloadFinishedListeners once the forced ABANDONED
            // outcomes are recorded — every built run reaches exactly
            // one onWorkloadFinished, including shutdown force-finalize
            // (listener callbacks during JVM-exit drain are accepted).

            // D2 — claim the once-only per-task consumer notification on
            // EVERY slot WITHOUT firing it, as early as possible: a task
            // thread still in flight (or finishing during the drain
            // below) can then never emit a post-finalize
            // onTaskRunFinished; slots that already notified are
            // unaffected (the claim returns false)
            List<TaskRun> taskRuns = run.getTaskRuns();

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun != null)
                    taskRun.tryClaimTerminalNotification();
            }

            WorkloadRunResult result = aggregateWorkloadResult(run, WorkloadOutcome.ABANDONED, reason);

            ExecutionTaskLogSupport.emitWorkloadFinished(result);
            driveLifecycleToTerminal(activeRun.getLifecycle(), ExecutionLifecycleState.ABANDONED, reason);
            recordWorkloadMetricsQuietly(result);
            completeWorkloadProgressQuietly(activeRun, result.getOutcome());
            finalizeStragglerTaskProgressQuietly(activeRun, reason);

            // D1/D2 — record the forced ABANDONED outcome on every
            // still-open slot through the same atomic first-wins claim
            // the worker and dispatch-failure paths use; placed AFTER
            // the straggler progress finalization (which discriminates
            // unfinished tasks on outcome == null) — stragglers that
            // reached a terminal outcome during the drain keep their
            // recorded outcome, and their notification was already
            // suppressed above so no post-finalize event can escape.
            // hard-A/R-2 audit: aggregateWorkloadResult deliberately
            // stays BEFORE this claim loop — swapping is safe for the
            // COUNTS (an unset outcome already folds into failedTasks,
            // so the tallies are identical either way) but strictly
            // WORSE for diagnostics: stamping ABANDONED+reason first would
            // give every still-open straggler errorMessage=reason and
            // mask a genuine per-task failure message that sits later
            // in index order (first non-null errorMessage wins). The
            // current order preserves real task errors over the generic
            // forced reason, so the placement is kept as designed
            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null)
                    continue;

                boolean abandonedStampClaimed = taskRun.trySetTerminalOutcome(
                    TaskRunOutcome.ABANDONED,
                    System.nanoTime(),
                    reason
                );

                // b-05 — count only slots a live worker could still
                // complete late: newly ABANDONED-stamped AND worker-bound
                // (worker-start evidence or a dispatch state that can
                // still reach a worker). Never-dispatched slots are
                // stamped for bookkeeping but can never produce a late
                // outcome, so they must not inflate declaredOpenTaskSlots
                if (abandonedStampClaimed && abandonedRecord != null && isWorkerBoundTaskSlot(taskRun))
                    abandonedRecord.declareOpenTaskSlot();

                // D6/ki-12 — straggler task lifecycles would otherwise
                // stay RUNNING/READY forever now that TaskRun.getState()
                // derives from the bound controller. Drive each to the
                // terminal state of the RECORDED outcome, not blindly
                // FAILED: a worker that won the outcome claim with
                // COMPLETED but has not been listener-driven yet must
                // keep COMPLETED — forcing FAILED here would reintroduce
                // the outcome/lifecycle divergence this step removed
                // (review r1). The recorded outcome is always non-null
                // after the claim attempt (first-wins).
                LifecycleControllerInt taskLifecycle = activeRun.fetchTaskLifecycle(taskRun.getTaskRunId());

                if (taskLifecycle != null)
                    driveLifecycleToTerminal(taskLifecycle, toTaskTerminalState(taskRun.getOutcome()), reason);
            }

            // D3/ki-09 — emit the single consumer onWorkloadFinished
            // (ABANDONED, reason); the shared
            // tryClaimFinishedNotification CAS keeps this exactly-once
            // against the scheduler remaining-counter path and any
            // other synthesized result, and RunAggregationListener hits
            // its already-claimed finalized CAS so it only records the
            // result and counts the latch down (idempotent)
            notifyWorkloadFinishedListeners(run, result);

            releaseSharedDataQuietly(run);
            releaseSchedulerBookkeepingQuietly(run.getRunId());
            unregisterPoolOwnerQuietly(run.getRunId());

            this.activeRuns.remove(run.getRunId(), activeRun);
            this.inFlightRuns.decrementAndGet();
            activeRun.getCompletionLatch().countDown();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while force-finalizing run [" + (activeRun == null ? "null" : activeRun.getRun().getRunId()) + "].", e);

            try {
                if (activeRun != null)
                    activeRun.getCompletionLatch().countDown();
            }
            catch (Exception inner) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while counting down forced-finalize latch.", inner);
            }
        }
    }

    // b-05 — abandoned-run observability: builds the audit record,
    // installs the bounded-registry entry BEFORE any terminal claim
    // (C-8 pinned order — see the call site), binds the late-outcome
    // audit sink on the run descriptor and marks the pool owner
    // abandoned for leaked-permit accounting. Returns the record so the
    // caller can declare open slots during its claim loop; null when
    // registration itself failed (the audit sink is still installed so
    // late outcomes surface as lookup-miss WARNINGs, never silent drops)
    private AbandonedRunRecord registerAbandonedRunQuietly(
        ActiveWorkloadRun activeRun,
        WorkloadRun run,
        String reason
    ) {
        try {
            String runId = run.getRunId();

            AbandonedRunRecord record = new AbandonedRunRecord(
                runId,
                activeRun.getWorkloadId(),
                run.getStartedAtNanos(),
                System.nanoTime(),
                reason,
                activeRun.getCancelRequestedAtNanos(),
                activeRun.getAbandonInterruptAtNanos(),
                activeRun.getLifecycle()
            );

            putAbandonedRunBounded(record);

            // the audit sink performs the registry lookup itself on every
            // late outcome — a cap-evicted record surfaces as a WARNING,
            // never as a silent drop; installed unconditionally so a
            // disabled (max == 0) registry still reports every observation
            run.setAbandonedRunAudit(outcome -> recordAbandonedLateOutcomeQuietly(runId, outcome));

            notePoolOwnerAbandonedQuietly(runId);

            return record;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering abandoned run record.", e);
            return null;
        }
    }

    // bounded insert — EXECUTION_MODULE_ABANDONED_RUNS_MAX semantics:
    // < 0 = unlimited (operator-accepted unbounded residency, the
    // MAX_CYCLES -1 convention), 0 = registry disabled (declared bound
    // of zero — no records retained), > 0 = cap. Overflow evicts the
    // oldest record by abandonedAtNanos (FIFO); the O(cap) min-scan runs
    // ONLY on an overflow put, never on reads or non-overflow inserts.
    // The check+evict+put section is serialized on abandonedRunsLock so
    // the bound holds under concurrent force-finalizes
    private void putAbandonedRunBounded(
        AbandonedRunRecord record
    ) {
        try {
            int max = fetchExecutionModule().EXECUTION_MODULE_ABANDONED_RUNS_MAX;

            if (max == 0)
                return;

            if (max < 0) {
                this.abandonedRuns.put(record.getWorkloadRunId(), record);
                return;
            }

            synchronized (this.abandonedRunsLock) {
                while (this.abandonedRuns.size() >= max && evictOldestAbandonedRun()) {
                    // evict until below the cap; the loop guard also
                    // covers the pathological empty-map case
                }

                this.abandonedRuns.put(record.getWorkloadRunId(), record);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering abandoned run record.", e);
        }
    }

    // caller must hold abandonedRunsLock — removes the record with the
    // smallest abandonedAtNanos; returns false when the map is empty
    private boolean evictOldestAbandonedRun() {
        String oldestRunId = null;
        long oldestNanos = Long.MAX_VALUE;

        for (Map.Entry<String, AbandonedRunRecord> entry : this.abandonedRuns.entrySet()) {
            long nanos = entry.getValue().getAbandonedAtNanos();

            if (nanos < oldestNanos) {
                oldestNanos = nanos;
                oldestRunId = entry.getKey();
            }
        }

        if (oldestRunId == null)
            return false;

        AbandonedRunRecord current = this.abandonedRuns.get(oldestRunId);

        return current != null && this.abandonedRuns.remove(oldestRunId, current);
    }

    // zombie late-outcome sink — looks up the bounded registry on every
    // observation; a miss means a genuinely absent record (cap-evicted
    // or registry disabled — the pinned early-put ordering closes the
    // registration race), logged WARNING per occurrence and NEVER
    // dropped silently. Audit only — must never re-fire
    // onTaskRunFinished/onWorkloadFinished
    private void recordAbandonedLateOutcomeQuietly(
        String runId,
        AbandonedRunRecord.LateTaskOutcome outcome
    ) {
        try {
            AbandonedRunRecord record = this.abandonedRuns.get(runId);

            if (record == null) {
                ProcessingResult.error(LogStatus.WARNING, "Late task outcome observed for run [" + runId + "] but no abandoned-run record is tracked (registry disabled or record evicted); the outcome is not audited. observedOutcome [" + (outcome == null ? "null" : String.valueOf(outcome.getObservedOutcome())) + "].");
                return;
            }

            record.recordLateOutcome(outcome);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording abandoned-run late outcome.", e);
        }
    }

    // a still-open slot counts toward declaredOpenTaskSlots only when a
    // live worker could still complete it: worker-start evidence
    // (startedAtNanos > 0) or a dispatch state that can still reach a
    // worker (ACCEPTED, or SUBMISSION_IN_PROGRESS whose acceptance is
    // unknown). NOT_SUBMITTED/REJECTED slots can never produce a late
    // outcome and must not inflate the count workerObservedComplete
    // compares against
    private static boolean isWorkerBoundTaskSlot(
        TaskRun taskRun
    ) {
        try {
            return taskRun.getStartedAtNanos() > 0L
                || taskRun.getDispatchState() == TaskDispatchState.ACCEPTED
                || taskRun.getDispatchState() == TaskDispatchState.SUBMISSION_IN_PROGRESS;
        }
        catch (Exception e) {
            return false;
        }
    }

    // atomic admission reservation — a positive
    // EXECUTION_MODULE_MAX_WORKLOADS is a hard ceiling enforced by this
    // CAS loop so no interleaving can push inFlightRuns above it; <= 0
    // reserves unconditionally (unlimited). Returns true when the slot
    // was counted; every successful reservation is released exactly
    // once by the listener finalizer, forceFinalizeRun or the runWorkload
    // escape rollback
    private boolean tryReserveInFlightSlot(
        int maxWorkloads
    ) {
        try {
            while (true) {
                int current = this.inFlightRuns.get();

                if (maxWorkloads > 0 && current >= maxWorkloads)
                    return false;

                if (this.inFlightRuns.compareAndSet(current, current + 1))
                    return true;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reserving in-flight run slot.", e);
            return false;
        }
    }

    // compensating rollback for a runWorkload escape — releases exactly
    // what this call reserved/registered and nothing more. A run still
    // present in activeRuns goes through forceFinalizeRun: its
    // finalized CAS makes the rollback a no-op when a designed terminal
    // path (listener finalization or shutdown force-finalize) already
    // ran. A reserved but never-registered run is unwound quietly and
    // its reservation released exactly once. Consumer notifications
    // fire through the delegated forceFinalizeRun/discardUnadmittedRun
    // paths — exactly once via the shared finished-notification CAS
    // (D3/ki-09).
    private void rollbackEscapedRun(
        ActiveWorkloadRun activeRun,
        boolean slotReserved
    ) {
        try {
            if (activeRun == null)
                return;

            String runId = activeRun.getRun().getRunId();

            if (this.activeRuns.get(runId) == activeRun) {
                forceFinalizeRun(activeRun);
                return;
            }

            if (!slotReserved)
                return;

            // reserved but never reached activeRuns (escape between the
            // atomic reservation and registration) — discardUnadmittedRun
            // returns true only when THIS call claimed the finalized CAS,
            // so the slot release below can never double-count against a
            // finalizer that already owns the run
            if (!discardUnadmittedRun(activeRun, "dispatch-escape"))
                return;

            this.inFlightRuns.decrementAndGet();
            activeRun.getCompletionLatch().countDown();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rolling back escaped run.", e);
        }
    }

    // quiet unwind for a fully built run that was never admitted —
    // ceiling rejection or a post-reservation escape before
    // registration. Claims the finalized CAS first so no later path can
    // double-finalize, then emits the LOG-06 finish brackets, drives
    // lifecycle FAILED, notifies consumer listeners exactly once
    // (D3/ki-09 — same synthesized-result contract as
    // failRunBeforeDispatch) and releases shared data. Never touches
    // inFlightRuns/activeRuns — callers own counter symmetry. Returns
    // true when this call claimed the finalization (the unwind itself
    // is best-effort and always completes the claim), false when the
    // run was already finalized.
    private boolean discardUnadmittedRun(
        ActiveWorkloadRun activeRun,
        String reason
    ) {
        try {
            if (activeRun == null)
                return false;

            if (!activeRun.getFinalized().compareAndSet(false, true))
                return false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while claiming unadmitted run finalization.", e);
            return false;
        }

        try {
            WorkloadRun run = activeRun.getRun();

            LxCancellationTokenInt workloadToken = activeRun.getWorkloadToken();

            if (workloadToken != null)
                workloadToken.requestCancellation(reason, false);

            WorkloadRunResult result = aggregateWorkloadResult(run, WorkloadOutcome.FAILED, reason);

            ExecutionTaskLogSupport.emitWorkloadFinished(result);

            // D3/ki-09 — consumer listeners were already attached before
            // the admission CAS, so a ceiling-rejected or dispatch-escaped
            // run must still reach exactly one onWorkloadFinished(FAILED)
            // (same contract as failRunBeforeDispatch); the shared
            // tryClaimFinishedNotification CAS keeps it exactly-once
            notifyWorkloadFinishedListeners(run, result);

            driveLifecycleToTerminal(activeRun.getLifecycle(), ExecutionLifecycleState.FAILED, reason);
            recordWorkloadMetricsQuietly(result);
            completeWorkloadProgressQuietly(activeRun, result.getOutcome());
            finalizeStragglerTaskProgressQuietly(activeRun, reason);

            // D6/ki-12 — never-dispatched task lifecycles still sit at
            // READY; drive each bound controller to the same FAILED
            // terminal so TaskRun.getState() cannot report a live state
            // for a discarded run
            List<TaskRun> discardedTaskRuns = run.getTaskRuns();

            for (int i = 0; i < discardedTaskRuns.size(); i++) {
                TaskRun taskRun = discardedTaskRuns.get(i);

                if (taskRun == null)
                    continue;

                LifecycleControllerInt taskLifecycle = activeRun.fetchTaskLifecycle(taskRun.getTaskRunId());

                if (taskLifecycle != null)
                    driveLifecycleToTerminal(taskLifecycle, ExecutionLifecycleState.FAILED, reason);
            }

            releaseSharedDataQuietly(run);
            releaseSchedulerBookkeepingQuietly(run.getRunId());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while discarding unadmitted run.", e);
        }

        return true;
    }

    // aggregation mirror of TaskRunExecutionSupport.fireWorkloadFinished —
    // used only for runs that never reached the dispatch counter (pre-dispatch
    // failures and shutdown stragglers); forcedOutcome overrides the natural
    // aggregation when non-null
    private WorkloadRunResult aggregateWorkloadResult(
        WorkloadRun run,
        WorkloadOutcome forcedOutcome,
        String forcedErrorMessage
    ) {
        try {
            int totalTasks = 0;
            int completedTasks = 0;
            int failedTasks = 0;
            int cancelledTasks = 0;
            boolean sawAbandonedTask = false;
            long itemsProcessed = 0L;
            String errorMessage = null;

            List<TaskRun> taskRuns = run.getTaskRuns();

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);
                TaskRunOutcome outcome = taskRun.getOutcome();

                totalTasks++;
                itemsProcessed += taskRun.getItemsProcessed();

                if (outcome == null || outcome == TaskRunOutcome.FAILED) {
                    failedTasks++;

                    if (errorMessage == null)
                        errorMessage = taskRun.getErrorMessage();
                }
                else if (outcome == TaskRunOutcome.COMPLETED) {
                    completedTasks++;
                }
                else {
                    // b-04 — ABANDONED folds into the non-failed bucket
                    // (same convention as TERMINATED) but still marks
                    // the natural aggregation ABANDONED below
                    if (outcome == TaskRunOutcome.ABANDONED)
                        sawAbandonedTask = true;

                    cancelledTasks++;
                }
            }

            WorkloadOutcome outcome = forcedOutcome;

            if (outcome == null) {
                if (failedTasks > 0)
                    outcome = WorkloadOutcome.FAILED;
                else if (sawAbandonedTask)
                    outcome = WorkloadOutcome.ABANDONED;
                else if (cancelledTasks > 0)
                    outcome = WorkloadOutcome.CANCELLED;
                else
                    outcome = WorkloadOutcome.COMPLETED;
            }

            long finishedAtNanos = System.nanoTime();

            run.setOutcome(outcome);
            run.setFinishedAtNanos(finishedAtNanos);

            if (errorMessage == null)
                errorMessage = forcedErrorMessage;

            return new WorkloadRunResult(
                run.getRunId(),
                run.getWorkload() == null ? null : run.getWorkload().getWorkloadId(),
                outcome,
                finishedAtNanos - run.getStartedAtNanos(),
                totalTasks,
                completedTasks,
                failedTasks,
                cancelledTasks,
                itemsProcessed,
                errorMessage
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while aggregating workload result.", e);
            return new WorkloadRunResult(run.getRunId(), null, WorkloadOutcome.FAILED, 0L, 0, 0, 0, 0, 0L, "aggregation-failed");
        }
    }

    private void notifyWorkloadFinishedListeners(
        WorkloadRun run,
        WorkloadRunResult result
    ) {
        try {
            // exactly-once across ALL terminal paths — shares the
            // WorkloadRun claim with TaskRunExecutionSupport's
            // remaining-counter path so a synthesized manager result and
            // a late scheduler notification can never both reach
            // consumer listeners (EXE-11 review finding 1, EXE-13)
            if (run == null || !run.tryClaimFinishedNotification()) {
                if (run != null)
                    ProcessingResult.error(LogStatus.WARNING, "Duplicate workload finished notification suppressed for run [" + run.getRunId() + "].");

                return;
            }

            List<LxExecutionListenerInt> listeners = run.getListeners();

            for (int i = 0; i < listeners.size(); i++) {
                try {
                    listeners.get(i).onWorkloadFinished(result);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Execution listener threw on workload finished.", e);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while notifying workload finished listeners.", e);
        }
    }

    // TOOLS — ModuleManager quiet fetches (never requireModule on run paths)
    // ur-08a: the workload registry self-registers with the
    // registry-of-registries lazily on first use — the manager instance
    // may be created inside or after the core bootstrap window;
    // registration is idempotent and a no-op while the bootstrap manager
    // is not open (ur-07 pattern)
    private void ensureWorkloadRegistryRegistered() {
        try {
            ModuleManager.registerConsumerRegistryStore(this.workloadRegistry);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the workload registry store.", e);
        }
    }

    private ExecutionModule fetchExecutionModule() {
        try {
            ExecutionModule executionModule = ModuleManager.getExecutionModule();

            return executionModule == null ? new ExecutionModule() : executionModule;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching execution module, using defaults.", e);
            return new ExecutionModule();
        }
    }

    private ExecutionCancellationTokenModule fetchTokenModule() {
        try {
            ExecutionCancellationTokenModule tokenModule = ModuleManager.getModule(ExecutionCancellationTokenModule.class);

            if (tokenModule == null) {
                ModuleManager.initExecutionCancellationToken();
                tokenModule = ModuleManager.getModule(ExecutionCancellationTokenModule.class);
            }

            return tokenModule;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching cancellation token module.", e);
            return null;
        }
    }

    private ExecutionMetricsRegistryModule fetchMetricsRegistry() {
        try {
            LxExecutionMetricsInt metrics = ModuleManager.getExecutionMetrics();

            return metrics instanceof ExecutionMetricsRegistryModule ? (ExecutionMetricsRegistryModule) metrics : null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching execution metrics registry.", e);
            return null;
        }
    }

    private LxExecutionMetricsInt createWorkloadMetricsHandle(
        ExecutionMetricsRegistryModule metricsRegistry,
        String runId
    ) {
        try {
            if (metricsRegistry == null)
                return null;

            ProcessingResult<LxExecutionMetricsInt> handleResult = metricsRegistry.createWorkloadMetricsHandle(runId);

            if (!handleResult.getSuccess())
                return null;

            return handleResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating workload metrics handle.", e);
            return null;
        }
    }

    private LxExecutionMetricsInt createTaskMetricsHandle(
        ExecutionMetricsRegistryModule metricsRegistry,
        String runId,
        String taskRunId
    ) {
        try {
            if (metricsRegistry == null)
                return null;

            ProcessingResult<LxExecutionMetricsInt> handleResult = metricsRegistry.createTaskMetricsHandle(runId, taskRunId);

            if (!handleResult.getSuccess())
                return null;

            return handleResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating task metrics handle.", e);
            return null;
        }
    }

    private LxProgressSessionInt startWorkloadProgress(
        String runId,
        LxWorkloadInt workload,
        int taskCount
    ) {
        try {
            // ki-10/D4 shed guard: progress sessions are observability
            // work — skipped (null = no bar) once the runtime is degraded
            if (ModuleManager.isOutOfMemoryDetected())
                return null;

            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();

            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> progressResult = progressController.startStepProgress(
                "workload-" + runId,
                Math.max(1L, taskCount),
                "Workload [" + (workload == null ? runId : workload.getWorkloadName()) + "] run [" + runId + "];",
                null
            );

            if (!progressResult.getSuccess())
                return null;

            return progressResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting workload progress session.", e);
            return null;
        }
    }

    private LxProgressSessionInt startTaskProgress(
        String taskRunId,
        LxProgressSessionInt workloadProgress
    ) {
        try {
            if (ModuleManager.isOutOfMemoryDetected())
                return null;

            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();

            if (progressController == null)
                return null;

            // explicit parent = the workload progress session (§4.7 nested bars)
            ProcessingResult<LxProgressSessionInt> progressResult = progressController.startStepProgress(
                "task-" + taskRunId,
                1L,
                "Task run [" + taskRunId + "];",
                workloadProgress
            );

            if (!progressResult.getSuccess())
                return null;

            return progressResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting task progress session.", e);
            return null;
        }
    }

    private void ensureAppActivitySubscription() {
        try {
            if (this.appActivitySubscribed.get())
                return;

            LxAppActivityInt appActivity = ModuleManager.getAppActivity();

            if (appActivity == null)
                return;

            if (this.appActivitySubscribed.compareAndSet(false, true)) {
                ProcessingResult<String> subscribeResult = appActivity.subscribe(this);

                if (!subscribeResult.getSuccess()) {
                    this.appActivitySubscribed.set(false);
                }
                else {
                    // lifecycle-hardening b-03: retain the subscription id
                    // so stop() can remove this exact registration
                    this.appActivitySubscriptionId = subscribeResult.getData();
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while subscribing to app activity.", e);
        }
    }

    // §5.8 — best-effort JVM shutdown hook registered lazily on the
    // first runWorkload so an abrupt JVM exit still drains active runs
    // through requestGlobalShutdown (JVM hook ordering vs
    // FileLoggingController's hook is unspecified, hence "best-effort").
    // Mirrors FileLoggingControllerModule.ensureShutdownHook; the hook
    // thread is a daemon named "execution-shutdown-hook" per §5.9.
    // addShutdownHook throws IllegalStateException once the JVM is
    // already stopping down — the flag resets so a later run can retry,
    // and the orderly path remains ShutdownController.shutdown.
    private void ensureExecutionShutdownHook() {
        try {
            if (this.shutdownHookRegistered.get())
                return;

            if (!this.shutdownHookRegistered.compareAndSet(false, true))
                return;

            Thread shutdownHook = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        // 0 -> the configured EXECUTION_MODULE_SHUTDOWN_DRAIN_MS
                        ExecutionManagerModule.this.requestGlobalShutdown(0L);
                    }
                    catch (Exception e) {
                        // best-effort during JVM exit — never propagate
                    }
                }
            }, "execution-shutdown-hook");
            shutdownHook.setDaemon(true);

            Runtime.getRuntime().addShutdownHook(shutdownHook);

            // lifecycle-hardening b-03: retain the exact Thread instance —
            // removeShutdownHook only accepts the identical object
            this.executionShutdownHook = shutdownHook;
        }
        catch (Exception e) {
            this.shutdownHookRegistered.set(false);
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the execution shutdown hook.", e);
        }
    }

    // ki-11/D5 — opt-in abandon watchdog. Hard-killing a stuck task is
    // provably impossible (Thread.stop is forbidden, executor isolation
    // cannot kill a running thread, foreign LxCancellationTokenInt
    // implementations are untrackable), so the honest bound is ABANDON:
    // once a run has been cooperatively cancelled for longer than
    // EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS the daemon watchdog
    // escalates interruptThreads=true, waits a short grace, then reuses
    // forceFinalizeRun to declare the run terminal while the zombie worker
    // keeps running detached. Exactly-once is preserved by the shared
    // finalized/finished-notification/per-task-claim CAS guards — the
    // zombie's late completion emits nothing. Default 0 = disabled: no
    // watchdog thread is ever created and behavior is bit-identical.
    // ONE daemon thread per manager, created lazily on the first timed
    // cancellation, polling activeRuns every ABANDON_WATCH_POLL_MILLIS;
    // it allocates nothing on the hot path and exits on shutdown.
    // b-06 — cancel acknowledgement wiring: registers the once-only
    // observation hook on the concrete engine workload token at run
    // build. The callback fires OUTSIDE every token monitor (the token
    // guarantees it) on the FIRST engine observation point — checkpoint,
    // awaitCheckpoint or isCancellationRequested — that sees the cancel
    // flag on this token or any descendant. Observation propagates up
    // the token parent chain, so a task-token checkpoint acknowledges
    // the run-level workload token no matter which task observed it.
    // Foreign LxCancellationTokenInt implementations have no such hook:
    // their runs keep cancelAcknowledgedAtNanos == 0 forever, which is
    // exactly the "requested but never observed" signal. Lock order is
    // token-monitor-free -> transitionLock (the controller takes its own
    // short monitor and never calls back into the token), so no
    // lock-ordering cycle exists (T-0002)
    private void wireCancelObservation(
        ActiveWorkloadRun activeRun
    ) {
        try {
            if (activeRun == null)
                return;

            LxCancellationTokenInt workloadToken = activeRun.getWorkloadToken();

            if (!(workloadToken instanceof ExecutionCancellationToken))
                return;

            ((ExecutionCancellationToken) workloadToken).setOnFirstCancelObservation(() -> onCancelAcknowledged(activeRun));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while wiring the cancel-observation hook.", e);
        }
    }

    // b-06 — once-only acknowledgement side effects driven by the token
    // observation callback: stamp the run acknowledgement (first-write-
    // wins), then — guarded by tryRecordCancelAcknowledgement so a
    // cancel racing the first checkpoint can never double-drive it —
    // hop STOP_REQUESTED -> STOPPING ("cancel-acknowledged") and record
    // the observation on the lifecycle controller for fetchSnapshot.
    // The STOPPING transition is legal ONLY from STOP_REQUESTED; every
    // other state rejects the edge and the transition() error result is
    // the honest outcome (e.g. a consumer-cancelled token on a RUNNING
    // run whose lifecycle was never stop-requested, or an already
    // terminal run)
    private void onCancelAcknowledged(
        ActiveWorkloadRun activeRun
    ) {
        try {
            if (activeRun == null)
                return;

            ExecutionCancellationToken observedToken = activeRun.getWorkloadToken() instanceof ExecutionCancellationToken
                ? (ExecutionCancellationToken) activeRun.getWorkloadToken()
                : null;

            long acknowledgedAtNanos = observedToken != null ? observedToken.getCancelObservedAtNanos() : 0L;

            if (acknowledgedAtNanos <= 0L)
                acknowledgedAtNanos = System.nanoTime();

            activeRun.markCancellationAcknowledged(acknowledgedAtNanos);

            if (!activeRun.tryRecordCancelAcknowledgement())
                return;

            LifecycleControllerInt lifecycle = activeRun.getLifecycle();

            if (lifecycle == null)
                return;

            lifecycle.transition(ExecutionLifecycleState.STOPPING, "cancel-acknowledged");
            lifecycle.recordCancellationObservation(
                activeRun.getCancelRequestedAtNanos(),
                acknowledgedAtNanos,
                observedToken != null ? observedToken.getLastCheckpointLocation() : null
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the cancel acknowledgement.", e);
        }
    }

    // b-06 — foreign-token escalation degradation: interrupt escalation
    // (requestCancellation(..., true)) only reaches threads tracked on
    // ENGINE ExecutionCancellationToken instances — TaskRunExecutionSupport
    // resolves trackable tokens by concrete type, so a task carrying a
    // foreign LxCancellationTokenInt silently degrades to cooperative-
    // cancel-only. At abandon-escalation time this emits ONE WARNING per
    // run (guarded by ActiveWorkloadRun.tryMarkForeignTokenWarned) plus
    // one execution.cancellation.escalation.degraded counter on the
    // global metrics scope, so the degradation is loud and countable
    // instead of silent
    private void warnOnceOnDegradedEscalation(
        ActiveWorkloadRun activeRun
    ) {
        try {
            if (activeRun == null || activeRun.getRun() == null)
                return;

            List<TaskRun> taskRuns = activeRun.getRun().getTaskRuns();
            int foreignTokenCount = 0;
            int engineTokenCount = 0;
            String firstForeignTaskRunId = null;

            if (taskRuns != null) {
                for (int i = 0; i < taskRuns.size(); i++) {
                    TaskRun taskRun = taskRuns.get(i);

                    if (taskRun == null)
                        continue;

                    // classified by the SAME trackability rule the
                    // worker path uses (TaskRunExecutionSupport.
                    // resolveTrackableToken): null and foreign tokens
                    // are equally untrackable — neither can be
                    // interrupt-escalated
                    if (TaskRunExecutionSupport.resolveTrackableToken(taskRun) != null) {
                        engineTokenCount++;
                    }
                    else {
                        foreignTokenCount++;

                        if (firstForeignTaskRunId == null)
                            firstForeignTaskRunId = taskRun.getTaskRunId();
                    }
                }
            }

            if (foreignTokenCount == 0 || !activeRun.tryMarkForeignTokenWarned())
                return;

            ProcessingResult.error(LogStatus.WARNING, "Run [" + activeRun.getRun().getRunId() + "] cancel escalation degraded: [" + foreignTokenCount + "] of [" + (foreignTokenCount + engineTokenCount) + "] task token(s) are foreign or absent LxCancellationTokenInt implementations (first [" + firstForeignTaskRunId + "]); interrupt escalation cannot reach their workers — cooperative cancel only.");

            ExecutionMetricsRegistryModule metricsRegistry = fetchMetricsRegistry();

            if (metricsRegistry != null)
                metricsRegistry.incrementCounter(ExecutionMetricsRegistryModule.METRIC_CANCELLATION_ESCALATION_DEGRADED, 1L);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating cancel-escalation degradation.", e);
        }
    }

    private void markRunCancellationRequested(
        ActiveWorkloadRun activeRun,
        ExecutionModule executionModule
    ) {
        try {
            if (activeRun == null)
                return;

            activeRun.markCancellationRequested();

            // b-06 — record the REQUEST side on the lifecycle snapshot
            // immediately: acknowledgement may still be 0 ("requested,
            // never observed") and that distinction is the point. The
            // ack side arrives later through the token observation
            // callback (onCancelAcknowledged); the controller keeps the
            // stamps monotonic so call order cannot lose data
            LifecycleControllerInt lifecycle = activeRun.getLifecycle();

            if (lifecycle != null)
                lifecycle.recordCancellationObservation(activeRun.getCancelRequestedAtNanos(), 0L, null);

            ensureAbandonWatchdog(executionModule);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while marking run cancellation for the abandon watchdog.", e);
        }
    }

    private void ensureAbandonWatchdog(
        ExecutionModule executionModule
    ) {
        try {
            if (executionModule == null)
                return;

            long abandonTimeoutMillis = executionModule.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS;

            if (abandonTimeoutMillis <= 0L)
                return;

            if (this.shutdownInitiated.get())
                return;

            if (!this.abandonWatchdogRunning.compareAndSet(false, true))
                return;

            Thread watchdog = new Thread(new Runnable() {
                @Override
                public void run() {
                    abandonWatchdogLoop(abandonTimeoutMillis);
                }
            }, ABANDON_WATCHDOG_THREAD_NAME);
            watchdog.setDaemon(true);

            this.abandonWatchdogThread = watchdog;
            watchdog.start();

            // lifecycle-hardening b-03: a concurrent stop() may have
            // flipped the running flag between the CAS above and start();
            // never leave a live watchdog behind in that window
            if (!this.abandonWatchdogRunning.get())
                watchdog.interrupt();

            ProcessingResult.success(LogStatus.INFO, "Abandon watchdog started; timeout [" + abandonTimeoutMillis + "] ms.");
        }
        catch (Exception e) {
            this.abandonWatchdogRunning.set(false);
            this.abandonWatchdogThread = null;
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the abandon watchdog.", e);
        }
    }

    private void stopAbandonWatchdog() {
        try {
            // lifecycle-hardening b-03: the CAS makes the stop fully
            // idempotent — only the first caller (requestGlobalShutdown
            // drain or the teardown walk) flips the flag and interrupts;
            // a second call is a no-op. The watchdog loop's own finally
            // clears the flag/thread references on exit
            if (!this.abandonWatchdogRunning.compareAndSet(true, false))
                return;

            Thread watchdog = this.abandonWatchdogThread;

            if (watchdog != null)
                watchdog.interrupt();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the abandon watchdog.", e);
        }
    }

    private void abandonWatchdogLoop(
        long abandonTimeoutMillis
    ) {
        try {
            while (!this.shutdownInitiated.get()) {
                long nowNanos = System.nanoTime();

                for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                    try {
                        checkAbandonDeadline(activeRun, abandonTimeoutMillis, nowNanos);
                    }
                    catch (Exception e) {
                        ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the abandon deadline for run [" + (activeRun == null ? "null" : activeRun.getRun().getRunId()) + "].", e);
                    }
                }

                try {
                    Thread.sleep(ABANDON_WATCH_POLL_MILLIS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the abandon watchdog loop.", e);
        }
        finally {
            this.abandonWatchdogRunning.set(false);
            this.abandonWatchdogThread = null;
        }
    }

    // escalation order per run: cooperative cancel already requested ->
    // age past the opt-in timeout -> interruptThreads=true escalation once
    // -> short grace -> the SAME forceFinalizeRun used by shutdown
    private void checkAbandonDeadline(
        ActiveWorkloadRun activeRun,
        long abandonTimeoutMillis,
        long nowNanos
    ) {
        try {
            if (activeRun == null || activeRun.getFinalized().get())
                return;

            long cancelRequestedAtNanos = activeRun.getCancelRequestedAtNanos();

            if (cancelRequestedAtNanos <= 0L)
                return;

            long cancelAgeMillis = TimeUnit.NANOSECONDS.toMillis(nowNanos - cancelRequestedAtNanos);

            if (cancelAgeMillis <= abandonTimeoutMillis)
                return;

            long abandonInterruptAtNanos = activeRun.getAbandonInterruptAtNanos();

            if (abandonInterruptAtNanos <= 0L) {
                activeRun.markAbandonInterruptSent();

                LxCancellationTokenInt workloadToken = activeRun.getWorkloadToken();

                if (workloadToken != null)
                    workloadToken.requestCancellation(ABANDON_ESCALATION_REASON, true);

                // b-06 — escalation just fired; if any task token is a
                // foreign LxCancellationTokenInt the interrupt cannot
                // reach its worker — make the degradation loud exactly
                // once per run. NOTE: the watchdog deadline stays keyed
                // on cancelRequestedAtNanos, never on acknowledgement —
                // ack is observability, not a gate
                warnOnceOnDegradedEscalation(activeRun);

                ProcessingResult.success(LogStatus.MESSAGE, "Run [" + activeRun.getRun().getRunId() + "] ignored cancellation for [" + cancelAgeMillis + "] ms; interrupt escalation sent.");
                return;
            }

            long graceElapsedMillis = TimeUnit.NANOSECONDS.toMillis(nowNanos - abandonInterruptAtNanos);

            if (graceElapsedMillis < ABANDON_INTERRUPT_GRACE_MILLIS)
                return;

            ProcessingResult.error(LogStatus.WARNING, "Run [" + activeRun.getRun().getRunId() + "] stayed unresponsive [" + cancelAgeMillis + "] ms after cancellation; force-finalizing (abandon).");
            forceFinalizeRun(activeRun, ABANDON_FINALIZE_REASON);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the abandon deadline.", e);
        }
    }

    private ActiveWorkloadRun fetchActiveRun(
        String id
    ) {
        try {
            ActiveWorkloadRun direct = this.activeRuns.get(id);

            if (direct != null)
                return direct;

            // accept a workload id as an alias — resolves to its active run
            for (ActiveWorkloadRun activeRun : this.activeRuns.values()) {
                if (id.equals(activeRun.getWorkloadId()))
                    return activeRun;
            }

            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching active run.", e);
            return null;
        }
    }

    private ExecutionFailurePolicy resolveFailurePolicy(
        ExecutionModule executionModule
    ) {
        try {
            int ordinal = executionModule == null ? ExecutionFailurePolicy.FAIL_FAST.ordinal() : executionModule.EXECUTION_MODULE_FAILURE_POLICY;
            ExecutionFailurePolicy[] policies = ExecutionFailurePolicy.values();

            if (ordinal < 0 || ordinal >= policies.length)
                return ExecutionFailurePolicy.FAIL_FAST;

            return policies[ordinal];
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving failure policy, defaulting to FAIL_FAST.", e);
            return ExecutionFailurePolicy.FAIL_FAST;
        }
    }

    private void recordWorkloadMetricsQuietly(
        WorkloadRunResult result
    ) {
        try {
            ExecutionMetricsRegistryModule metricsRegistry = fetchMetricsRegistry();

            if (metricsRegistry == null || result == null)
                return;

            metricsRegistry.recordWorkloadCompletion(result);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording workload completion metrics.", e);
        }
    }

    private void releaseSharedDataQuietly(
        WorkloadRun run
    ) {
        try {
            if (this.cycleController != null)
                this.cycleController.releaseWorkloadData(run);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing shared workload data.", e);
        }
    }

    private void releaseSchedulerBookkeepingQuietly(
        String runId
    ) {
        try {
            if (this.scheduler != null)
                this.scheduler.releaseWorkload(runId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing scheduler bookkeeping.", e);
        }
    }

    private void unregisterPoolOwnerQuietly(
        String runId
    ) {
        try {
            if (this.workerPool instanceof ExecutionWorkerPoolModule)
                ((ExecutionWorkerPoolModule) this.workerPool).unregisterOwnerToken(runId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering pool owner token.", e);
        }
    }

    // b-05 — marks the run's pool owner abandoned for leaked-permit
    // accounting. Owner-id contract: built-in schedulers submit every
    // task with ownerId == workload run id (same key
    // unregisterPoolOwnerQuietly/registerOwnerToken use); a foreign
    // scheduler submitting under a different ownerId is outside this
    // tracking — documented limitation, same scope as the owner-token
    // registry itself
    private void notePoolOwnerAbandonedQuietly(
        String runId
    ) {
        try {
            if (this.workerPool instanceof ExecutionWorkerPoolModule)
                ((ExecutionWorkerPoolModule) this.workerPool).noteOwnerAbandoned(runId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while marking pool owner abandoned.", e);
        }
    }

    // closes the per-task progress sessions of task runs that never
    // reached a terminal listener event — completing only the workload
    // bar would leak one nested bar per unfinished task (EXE-13
    // progress-finalization audit). Task runs that already finished
    // had their session finalized by RunAggregationListener.
    private void finalizeStragglerTaskProgressQuietly(
        ActiveWorkloadRun activeRun,
        String reason
    ) {
        try {
            List<TaskRun> taskRuns = activeRun.getRun().getTaskRuns();

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun.getOutcome() != null)
                    continue;

                try {
                    LxProgressSessionInt taskProgress = activeRun.fetchTaskProgress(taskRun.getTaskRunId());

                    // LOG-06 — close the task log/perf bracket as
                    // INTERRUPTED so shutdown stragglers never leave an
                    // abandoned UNFINISHED marker or an open perf scope
                    long startedAtNanos = taskRun.getStartedAtNanos() > 0L ? taskRun.getStartedAtNanos() : taskRun.getCreatedAtNanos();
                    ExecutionTaskLogSupport.emitTaskFinished(taskRun, null, System.nanoTime() - startedAtNanos, taskRun.getItemsProcessed(), reason);

                    if (taskProgress != null)
                        taskProgress.completeInterrupted();
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing straggler task progress [" + taskRun.getTaskRunId() + "].", e);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing straggler task progress sessions.", e);
        }
    }

    private void completeWorkloadProgressQuietly(
        ActiveWorkloadRun activeRun,
        WorkloadOutcome outcome
    ) {
        try {
            LxProgressSessionInt workloadProgress = activeRun.getContext() == null ? null : activeRun.getContext().getWorkloadProgress();

            if (workloadProgress == null)
                return;

            if (outcome == WorkloadOutcome.COMPLETED)
                workloadProgress.complete();
            else if (outcome == WorkloadOutcome.FAILED)
                workloadProgress.completeFailed();
            else
                workloadProgress.completeInterrupted();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while completing workload progress session.", e);
        }
    }

    private boolean awaitLatch(
        CountDownLatch latch,
        long timeoutMillis
    ) {
        try {
            return latch.await(Math.max(0L, timeoutMillis), TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // lifecycle walker — drives a controller to a legal terminal state
    // along the allowed-transition table; best-effort, every hop is an
    // isolated transition call. Cancel-wins is deliberate (D6 review):
    // a run already at STOP_REQUESTED can never reach COMPLETED — the
    // table only allows STOPPING/FAILED from there — so a cancelled run
    // resolves to STOPPED even when its aggregated outcome is COMPLETED;
    // that is the same terminal fetchWorkloadStates always reported, and
    // the deleted volatile mirror was the track that could disagree
    private void driveLifecycleToTerminal(
        LifecycleControllerInt lifecycle,
        ExecutionLifecycleState desiredTerminal,
        String reason
    ) {
        try {
            if (lifecycle == null || lifecycle.isTerminal())
                return;

            // b-04 — ABANDONED is reachable by a DIRECT edge from every
            // pre-terminal state (REGISTERED/READY/RUNNING/STOP_REQUESTED/
            // STOPPING all allow it in the pinned transition table), so
            // the honest declaration never needs multi-hop walking: a
            // force-finalized run goes straight to ABANDONED from wherever
            // it stood, including never-dispatched REGISTERED/READY runs
            // escaped through rollbackEscapedRun
            if (desiredTerminal == ExecutionLifecycleState.ABANDONED) {
                lifecycle.transition(ExecutionLifecycleState.ABANDONED, reason);
                return;
            }

            for (int hop = 0; hop < MAX_LIFECYCLE_HOPS; hop++) {
                ExecutionLifecycleState current = lifecycle.getState();

                if (current == null || lifecycle.isTerminal())
                    return;

                ExecutionLifecycleState next;

                if (current == ExecutionLifecycleState.REGISTERED)
                    next = ExecutionLifecycleState.READY;
                else if (current == ExecutionLifecycleState.READY)
                    next = ExecutionLifecycleState.RUNNING;
                else if (current == ExecutionLifecycleState.RUNNING) {
                    if (desiredTerminal == ExecutionLifecycleState.COMPLETED || desiredTerminal == ExecutionLifecycleState.FAILED)
                        next = desiredTerminal;
                    else
                        next = ExecutionLifecycleState.STOP_REQUESTED;
                }
                else if (current == ExecutionLifecycleState.STOP_REQUESTED)
                    next = desiredTerminal == ExecutionLifecycleState.FAILED ? ExecutionLifecycleState.FAILED : ExecutionLifecycleState.STOPPING;
                else if (current == ExecutionLifecycleState.STOPPING)
                    next = desiredTerminal == ExecutionLifecycleState.FAILED ? ExecutionLifecycleState.FAILED : ExecutionLifecycleState.STOPPED;
                else
                    return;

                ProcessingResult<ExecutionLifecycleState> transitionResult = lifecycle.transition(next, reason);

                if (!transitionResult.getSuccess()) {
                    // defensive: try the desired terminal directly once —
                    // covers states the walker did not anticipate
                    lifecycle.transition(desiredTerminal, reason);
                    return;
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while driving lifecycle to terminal.", e);
        }
    }

    private static ExecutionLifecycleState toTaskTerminalState(
        TaskRunOutcome outcome
    ) {
        try {
            if (outcome == TaskRunOutcome.COMPLETED)
                return ExecutionLifecycleState.COMPLETED;

            if (outcome == TaskRunOutcome.FAILED)
                return ExecutionLifecycleState.FAILED;

            if (outcome == TaskRunOutcome.ABANDONED)
                return ExecutionLifecycleState.ABANDONED;

            return ExecutionLifecycleState.STOPPED;
        }
        catch (Exception e) {
            return ExecutionLifecycleState.FAILED;
        }
    }

    private static ExecutionLifecycleState toWorkloadTerminalState(
        WorkloadRunResult result
    ) {
        try {
            WorkloadOutcome outcome = result == null ? WorkloadOutcome.FAILED : result.getOutcome();

            if (outcome == WorkloadOutcome.COMPLETED)
                return ExecutionLifecycleState.COMPLETED;

            if (outcome == WorkloadOutcome.FAILED)
                return ExecutionLifecycleState.FAILED;

            if (outcome == WorkloadOutcome.ABANDONED)
                return ExecutionLifecycleState.ABANDONED;

            return ExecutionLifecycleState.STOPPED;
        }
        catch (Exception e) {
            return ExecutionLifecycleState.FAILED;
        }
    }

    // INNER — per-task preparation holder (profile or first build error)
    private static final class TaskPreparation {

        // VARIABLES
        private final String errorMessage;
        private final LxExecutionProfileInt profile;

        // CONSTRUCTORS
        private TaskPreparation(
            String errorMessage,
            LxExecutionProfileInt profile
        ) {
            this.errorMessage = errorMessage;
            this.profile = profile;
        }

        // GETTERS & SETTERS
        public String getErrorMessage() { return this.errorMessage; }
        public LxExecutionProfileInt getProfile() { return this.profile; }

        // OTHER
        public static TaskPreparation error(
            String errorMessage
        ) {
            return new TaskPreparation(errorMessage, null);
        }

        public static TaskPreparation success(
            LxExecutionProfileInt profile
        ) {
            return new TaskPreparation(null, profile);
        }
    }

    // INNER — per-run aggregation listener; registered on the WorkloadRun
    // before dispatch so every terminal event flows through here exactly
    // once (listener contract §4.6). All work is exception-isolated and the
    // completion latch counts down in a finally so runWorkloadSync can
    // never hang on a listener-internal failure.
    private final class RunAggregationListener implements LxExecutionListenerInt {

        // VARIABLES
        private final ActiveWorkloadRun activeRun;
        private final ExecutionMetricsRegistryModule metricsRegistry;
        private final ExecutionFailurePolicy failurePolicy;
        private final ExecutionModule executionModule;

        // CONSTRUCTORS
        public RunAggregationListener(
            ActiveWorkloadRun activeRun,
            ExecutionMetricsRegistryModule metricsRegistry,
            ExecutionFailurePolicy failurePolicy,
            ExecutionModule executionModule
        ) {
            this.activeRun = activeRun;
            this.metricsRegistry = metricsRegistry;
            this.failurePolicy = failurePolicy;
            this.executionModule = executionModule;
        }

        // LxExecutionListenerInt
        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            try {
                this.activeRun.getTerminalTaskCount().incrementAndGet();

                if (result == null)
                    return;

                TaskRun taskRun = this.activeRun.fetchTaskRun(result.getTaskRunId());

                // metrics — quiet registry path, null-safe
                if (this.metricsRegistry != null && taskRun != null)
                    this.metricsRegistry.recordTaskCompletion(taskRun, result.getOutcome(), result.getDurationNanos(), result.getItemsProcessed());

                // LOG-06 — per-task log/perf finish bracket + facade hooks;
                // this listener is the single terminal funnel so every
                // outcome (completed/failed/cancelled/pre-dispatch) emits
                // exactly once; quiet no-op when logging/perf are absent
                if (taskRun != null)
                    ExecutionTaskLogSupport.emitTaskFinished(taskRun, result.getOutcome(), result.getDurationNanos(), result.getItemsProcessed(), result.getErrorMessage());

                // task progress finalize + task lifecycle terminal transition
                LxProgressSessionInt taskProgress = this.activeRun.fetchTaskProgress(result.getTaskRunId());

                if (taskProgress != null) {
                    if (result.getOutcome() == TaskRunOutcome.COMPLETED)
                        taskProgress.complete();
                    else if (result.getOutcome() == TaskRunOutcome.FAILED)
                        taskProgress.completeFailed();
                    else
                        taskProgress.completeInterrupted();
                }

                LifecycleControllerInt taskLifecycle = this.activeRun.fetchTaskLifecycle(result.getTaskRunId());

                if (taskLifecycle != null)
                    driveLifecycleToTerminal(taskLifecycle, toTaskTerminalState(result.getOutcome()), "task-" + result.getOutcome().name().toLowerCase());

                // workload progress — one step per terminal task run
                LxProgressSessionInt workloadProgress = this.activeRun.getContext() == null ? null : this.activeRun.getContext().getWorkloadProgress();

                if (workloadProgress != null)
                    workloadProgress.advanceStep();

                // FAIL_FAST — first task failure cancels siblings through the
                // workload token (cooperative, interruptThreads=false); the
                // CANCELLATION_ENABLED master switch gates every local cancel
                if (this.failurePolicy == ExecutionFailurePolicy.FAIL_FAST
                    && result.getOutcome() == TaskRunOutcome.FAILED
                    && this.executionModule != null
                    && this.executionModule.EXECUTION_MODULE_CANCELLATION_ENABLED) {
                    this.activeRun.getWorkloadToken().requestCancellation("fail-fast: task [" + result.getTaskRunId() + "] failed.", false);
                    markRunCancellationRequested(this.activeRun, this.executionModule);
                }
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while aggregating task run finished event.", e);
            }
        }

        @Override
        public void onWorkloadFinished(
            WorkloadRunResult result
        ) {
            try {
                this.activeRun.setWorkloadResult(result);

                if (!this.activeRun.getFinalized().compareAndSet(false, true))
                    return;

                WorkloadRun run = this.activeRun.getRun();
                WorkloadOutcome outcome = result == null ? WorkloadOutcome.FAILED : result.getOutcome();

                driveLifecycleToTerminal(this.activeRun.getLifecycle(), toWorkloadTerminalState(result), "workload-" + outcome.name().toLowerCase());

                if (this.metricsRegistry != null && result != null)
                    this.metricsRegistry.recordWorkloadCompletion(result);

                ExecutionTaskLogSupport.emitWorkloadFinished(result);
                completeWorkloadProgressQuietly(this.activeRun, outcome);
                releaseSharedDataQuietly(run);
                releaseSchedulerBookkeepingQuietly(run.getRunId());
                unregisterPoolOwnerQuietly(run.getRunId());

                ExecutionManagerModule.this.activeRuns.remove(run.getRunId(), this.activeRun);
                ExecutionManagerModule.this.inFlightRuns.decrementAndGet();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing workload run.", e);
            }
            finally {
                // the latch MUST count down even on internal failure —
                // runWorkloadSync/awaitTermination depend on it
                this.activeRun.getCompletionLatch().countDown();
            }
        }
    }
}
