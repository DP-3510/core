package io.github.dp3510.core.execution;
// java
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.models.AbandonedRunAuditInt;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.TaskDispatchState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;

// shared dispatch machinery for the built-in task schedulers and execution
// strategy modules (sections/04 §4.6): runs one TaskRun to a terminal state,
// builds the immutable TaskRunResult snapshot, notifies the WorkloadRun
// listeners exactly once per task run and — when the last task run of the
// run finishes — aggregates the WorkloadRunResult and fires
// onWorkloadFinished exactly once. All listener calls are isolated
// per-listener (a throwing listener is logged via ProcessingResult.error and
// never propagated into the worker thread or masks the run outcome)
public final class TaskRunExecutionSupport {

    // CONSTRUCTORS
    private TaskRunExecutionSupport(

    ) {
    }

    // OTHER
    // runs one task run end-to-end on the calling (worker) thread and reports
    // completion through the workload listeners; never throws — the whole
    // body is exception-isolated so the pool thread always survives and the
    // remaining-task counter is decremented exactly once (finally)
    public static void runTaskRunAndNotify(
        TaskRun taskRun,
        AtomicInteger remainingTaskRuns
    ) {
        ExecutionCancellationToken trackedToken = null;

        try {
            if (taskRun == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [taskRun] is null.");
                return;
            }

            // slot already reached a terminal outcome through a
            // manager-side failure path (e.g. failAllTaskRuns after a
            // scheduleWorkload error) — consume the counter exactly once
            // via the finally block without re-executing or re-notifying
            if (taskRun.getOutcome() != null)
                return;

            // worker start is proof of acceptance (D-EXE-1): a slot that
            // reached a worker without a prior dispatcher mark is
            // retro-marked ACCEPTED so dispatch reconciliation can never
            // mistake a live slot for an undispatched one. CAS-style
            // mark — allocates nothing, logs nothing
            taskRun.tryMarkExecutionStarted();

            // interrupt escalation wiring (D19 ENABLE): register this
            // worker thread on the concrete task cancellation token —
            // trackCurrentThread also registers on every ancestor, so a
            // workload/global requestCancellation(..., true) or the
            // shutdown escalation phase reaches this thread; the
            // LxCancellationTokenInt contract deliberately hides tracking,
            // so the concrete engine type is resolved here
            trackedToken = resolveTrackableToken(taskRun);
            if (trackedToken != null)
                trackedToken.trackCurrentThread();

            TaskRunResult result = executeTaskRun(taskRun);

            // exactly-once consumer notification — a concurrent
            // failTaskRunDispatch may have claimed this slot while the
            // task was in flight
            if (taskRun.tryClaimTerminalNotification())
                notifyTaskRunFinished(taskRun.getWorkloadRun(), result);
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("running task run", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running task run.", t);
        }
        finally {
            if (trackedToken != null)
                trackedToken.untrackCurrentThread();

            completeTaskRunSlot(taskRun == null ? null : taskRun.getWorkloadRun(), remainingTaskRuns);
        }
    }

    // decrements the remaining-task counter exactly once per scheduled slot
    // and fires the workload-finished notification when the last slot
    // completes; used directly for slots that carry no TaskRun (null entries
    // rejected upstream still consume a counter slot so the workload
    // completion event cannot be lost)
    public static void completeTaskRunSlot(
        WorkloadRun run,
        AtomicInteger remainingTaskRuns
    ) {
        try {
            if (remainingTaskRuns != null && remainingTaskRuns.decrementAndGet() == 0)
                fireWorkloadFinished(run);
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("completing task run slot", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while completing task run slot.", t);
        }
    }

    // terminates a task run whose dispatch was rejected by the worker pool
    // (or otherwise never reached a worker): synthesizes a FAILED
    // TaskRunResult, notifies onTaskRunFinished and consumes the counter
    // slot — every scheduled slot must reach a terminal notification exactly
    // once or the workload-finished latch can never complete. A null
    // taskRun carries no ids for a snapshot, so only the counter slot is
    // consumed
    public static void failTaskRunDispatch(
        TaskRun taskRun,
        AtomicInteger remainingTaskRuns
    ) {
        failTaskRunDispatch(taskRun, remainingTaskRuns, "Worker pool rejected the task run dispatch.");
    }

    // same contract with a caller-supplied reason — used by the execution
    // manager for slots that never reached the pool at all (pre-dispatch
    // validation/resolution/schedule failures) so the recorded error names
    // the actual cause instead of the pool-rejection default
    public static void failTaskRunDispatch(
        TaskRun taskRun,
        AtomicInteger remainingTaskRuns,
        String errorMessage
    ) {
        WorkloadRun run = null;

        try {
            if (taskRun == null)
                return;

            run = taskRun.getWorkloadRun();

            String dispatchError = (errorMessage == null || errorMessage.isEmpty())
                ? "Worker pool rejected the task run dispatch."
                : errorMessage;

            long finishedAtNanos = System.nanoTime();
            long startedAtNanos = taskRun.getStartedAtNanos() > 0L ? taskRun.getStartedAtNanos() : taskRun.getCreatedAtNanos();

            // first terminal writer wins — a worker already executing
            // this slot keeps its recorded outcome; the counter slot is
            // still consumed by the finally block, but the real outcome
            // and its single notification are kept (D1)
            if (!taskRun.trySetTerminalOutcome(
                TaskRunOutcome.FAILED,
                finishedAtNanos,
                dispatchError
            )) {
                ProcessingResult.success(LogStatus.INFO, "Terminal outcome already claimed for task run [" + taskRun.getTaskRunId() + "]; keeping recorded outcome [" + taskRun.getOutcome() + "].");
                return;
            }

            LxTaskInt task = taskRun.getTask();

            TaskRunResult result = new TaskRunResult(
                run == null ? null : run.getRunId(),
                run == null || run.getWorkload() == null ? null : run.getWorkload().getWorkloadId(),
                taskRun.getTaskRunId(),
                task == null ? null : task.getTaskId(),
                taskRun.getTaskIndex(),
                taskRun.getOutcome(),
                Math.max(0L, taskRun.getFinishedAtNanos() - startedAtNanos),
                taskRun.getItemsProcessed(),
                taskRun.getErrorMessage(),
                taskRun.getErrorMessage()
            );

            if (taskRun.tryClaimTerminalNotification())
                notifyTaskRunFinished(run, result);
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("failing rejected task run dispatch", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while failing rejected task run dispatch.", t);
        }
        finally {
            completeTaskRunSlot(run, remainingTaskRuns);
        }
    }

    // dispatch-error reconciliation (AUD-001, D-EXE-4): invoked by a
    // dispatcher/strategy catch path before returning an error so every
    // slot that provably never reached a worker is failed exactly once
    // through the SHARED run pending counter — replacing the old
    // per-dispatcher remainingTaskRuns counters that let a manager-side
    // fail-all finalize a run while accepted workers were still live.
    // Per slot:
    // - null -> consume the counter slot directly (never through
    //   failTaskRunDispatch, whose null-taskRun path would decrement
    //   with run == null and could consume the last slot without firing)
    // - outcome != null -> already accounted, skip
    // - dispatchState == ACCEPTED -> live/accepted, skip — this is the
    //   AUD-001 fix: an accepted slot is never synthesized FAILED here
    // - otherwise (NOT_SUBMITTED, SUBMISSION_IN_PROGRESS, REJECTED with
    //   no outcome) -> mark REJECTED then failTaskRunDispatch; under the
    //   WorkerPoolInt.submit atomic accept-or-reject contract a
    //   non-accepted slot at reconciliation time is proven undispatched
    public static void reconcileUndispatchedTaskRuns(
        WorkloadRun run,
        List<TaskRun> taskRuns,
        AtomicInteger pendingTaskCount,
        String reason
    ) {
        try {
            if (taskRuns == null)
                return;

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null) {
                    completeTaskRunSlot(run, pendingTaskCount);
                    continue;
                }

                if (taskRun.getOutcome() != null)
                    continue;

                if (taskRun.getDispatchState() == TaskDispatchState.ACCEPTED)
                    continue;

                taskRun.tryMarkDispatchRejected();
                failTaskRunDispatch(taskRun, pendingTaskCount, reason);
            }
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("reconciling undispatched task runs", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reconciling undispatched task runs.", t);
        }
    }

    // narrow manager-side pass (AUD-001, D-EXE-4): synthesizes FAILED
    // only for slots explicitly marked REJECTED with no terminal outcome
    // yet (a foreign conforming scheduler may mark rejected without
    // synthesizing), plus null-slot counter accounting. It NEVER touches
    // NOT_SUBMITTED, SUBMISSION_IN_PROGRESS or ACCEPTED slots — those are
    // either ambiguous (acceptance unknown, left for real terminal events
    // or explicit force-finalization) or live accepted work that must not
    // be falsified
    public static void failDispatchRejectedTaskRuns(
        WorkloadRun run,
        List<TaskRun> taskRuns,
        AtomicInteger pendingTaskCount,
        String reason
    ) {
        try {
            if (taskRuns == null)
                return;

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null) {
                    completeTaskRunSlot(run, pendingTaskCount);
                    continue;
                }

                if (taskRun.getOutcome() != null)
                    continue;

                if (taskRun.getDispatchState() != TaskDispatchState.REJECTED)
                    continue;

                failTaskRunDispatch(taskRun, pendingTaskCount, reason);
            }
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("failing dispatch-rejected task runs", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while failing dispatch-rejected task runs.", t);
        }
    }

    // executes the task run to a terminal state and builds the result
    // snapshot; outcome mapping — processor success + no cancellation ->
    // COMPLETED, cancellation requested (self check before start, token
    // check after finish, or cancelled process result) -> CANCELLED,
    // processor failure/exception/missing processor role -> FAILED
    private static TaskRunResult executeTaskRun(
        TaskRun taskRun
    ) {
        try {
            long startedAtNanos = System.nanoTime();

            taskRun.setStartedAtNanos(startedAtNanos);

            // lifecycle RUNNING lives on the bound controller only (D6) —
            // best-effort: READY -> RUNNING is always legal, unbound
            // instances (tests) simply skip
            LifecycleControllerInt taskLifecycle = taskRun.getLifecycle();

            if (taskLifecycle != null)
                taskLifecycle.transition(ExecutionLifecycleState.RUNNING, "task-running");

            TaskRunOutcome outcome = TaskRunOutcome.FAILED;
            String errorMessage = null;
            String failureResultSummary = null;

            LxTaskInt task = taskRun.getTask();
            LxExecutionContextInt context = taskRun.getContext();
            LxCancellationTokenInt token = taskRun.getCancellationToken();

            if (token != null)
                token.checkpoint("before-task-run");

            if (isCancelled(token)) {
                outcome = TaskRunOutcome.CANCELLED;
                errorMessage = "Task run was cancelled before start.";
            }
            else if (task == null) {
                errorMessage = "Task is null.";
            }
            else if (!(task instanceof LxTaskProcessorInt)) {
                errorMessage = "Task [" + task.getTaskId() + "] does not implement LxTaskProcessorInt.";
            }
            else if (context == null) {
                errorMessage = "Task run [" + taskRun.getTaskRunId() + "] has no execution context.";
            }
            else {
                ProcessingResult<Boolean> processResult = ((LxTaskProcessorInt) task).processTask(context);

                if (!processResult.getSuccess()) {
                    errorMessage = processResult.getMessage();
                    failureResultSummary = processResult.getMessage();

                    if (isCancelled(token))
                        outcome = TaskRunOutcome.CANCELLED;
                }
                else if (isCancelled(token)) {
                    outcome = TaskRunOutcome.CANCELLED;
                    errorMessage = "Task run was cancelled during execution.";
                }
                else {
                    outcome = TaskRunOutcome.COMPLETED;
                }
            }

            if (token != null)
                token.checkpoint("after-task-run");

            long finishedAtNanos = System.nanoTime();

            // first terminal writer wins — a racing manager-side failure
            // path (failTaskRunDispatch / shutdown force-finalize) may
            // have claimed the slot while the task was in flight; on a
            // lost claim the snapshot must report the RECORDED outcome,
            // not the locally computed one (D1)
            boolean outcomeClaimed = taskRun.trySetTerminalOutcome(
                outcome,
                finishedAtNanos,
                errorMessage
            );

            if (!outcomeClaimed) {
                ProcessingResult.success(LogStatus.INFO, "Terminal outcome already claimed for task run [" + taskRun.getTaskRunId() + "]; keeping recorded outcome [" + taskRun.getOutcome() + "].");

                // b-05 — zombie late outcome: this worker produced a
                // real outcome but lost the first-wins claim (typically
                // to a force-finalize ABANDONED stamp). Deliver the
                // observation to the run's abandoned-run audit sink —
                // audit only, never a listener re-fire
                reportLateOutcomeObservation(taskRun, outcome, finishedAtNanos);
            }

            return new TaskRunResult(
                taskRun.getWorkloadRun() == null ? null : taskRun.getWorkloadRun().getRunId(),
                taskRun.getWorkloadRun() == null || taskRun.getWorkloadRun().getWorkload() == null ? null : taskRun.getWorkloadRun().getWorkload().getWorkloadId(),
                taskRun.getTaskRunId(),
                task == null ? null : task.getTaskId(),
                taskRun.getTaskIndex(),
                taskRun.getOutcome(),
                Math.max(0L, taskRun.getFinishedAtNanos() - startedAtNanos),
                taskRun.getItemsProcessed(),
                taskRun.getErrorMessage(),
                outcomeClaimed ? failureResultSummary : taskRun.getErrorMessage()
            );
        }
        catch (OutOfMemoryError oom) {
            // ki-10/D4: bounded emergency report, then the same FAILED
            // terminal-claim finalization as any other throwable so the
            // slot still reaches exactly one terminal outcome
            RuntimeDegradedModeModule.reportOutOfMemory("executing task run [" + taskRun.getTaskRunId() + "]", oom);
            return finalizeFailedTaskRun(taskRun, oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing task run [" + taskRun.getTaskRunId() + "].", t);
            return finalizeFailedTaskRun(taskRun, t);
        }
    }

    // shared FAILED terminal-claim finalization for the throwable and
    // OutOfMemoryError exits of executeTaskRun — first-wins outcome claim
    // plus the recorded-outcome snapshot; performs no logging itself so
    // the OOM path does not allocate a second report
    private static TaskRunResult finalizeFailedTaskRun(
        TaskRun taskRun,
        Throwable t
    ) {
        boolean outcomeClaimed = false;

        try {
            // same first-wins claim as the normal path — a racing
            // terminal writer keeps its recorded outcome (D1)
            outcomeClaimed = taskRun.trySetTerminalOutcome(
                TaskRunOutcome.FAILED,
                System.nanoTime(),
                "Exception while executing task run."
            );
        }
        catch (Exception inner) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing failed task run.", inner);
        }

        if (!outcomeClaimed) {
            ProcessingResult.success(LogStatus.INFO, "Terminal outcome already claimed for task run [" + taskRun.getTaskRunId() + "]; keeping recorded outcome [" + taskRun.getOutcome() + "].");

            // b-05 — same zombie late-outcome audit as the normal path:
            // the throwable exit still produced an observed FAILED
            // outcome that lost the claim
            reportLateOutcomeObservation(taskRun, TaskRunOutcome.FAILED, System.nanoTime());
        }

        TaskRunOutcome recordedOutcome = taskRun.getOutcome();
        long recordedFinishedAtNanos = taskRun.getFinishedAtNanos();
        long recordedStartedAtNanos = taskRun.getStartedAtNanos();
        String recordedErrorMessage = taskRun.getErrorMessage();

        return new TaskRunResult(
            taskRun.getWorkloadRun() == null ? null : taskRun.getWorkloadRun().getRunId(),
            taskRun.getWorkloadRun() == null || taskRun.getWorkloadRun().getWorkload() == null ? null : taskRun.getWorkloadRun().getWorkload().getWorkloadId(),
            taskRun.getTaskRunId(),
            taskRun.getTask() == null ? null : taskRun.getTask().getTaskId(),
            taskRun.getTaskIndex(),
            recordedOutcome == null ? TaskRunOutcome.FAILED : recordedOutcome,
            recordedFinishedAtNanos > recordedStartedAtNanos ? recordedFinishedAtNanos - recordedStartedAtNanos : 0L,
            taskRun.getItemsProcessed(),
            recordedErrorMessage == null ? "Exception while executing task run." : recordedErrorMessage,
            outcomeClaimed ? t.getClass().getSimpleName() : recordedErrorMessage
        );
    }

    // b-05 — delivers one zombie-observed late task outcome to the
    // workload run's abandoned-run audit sink (installed by
    // ExecutionManagerModule.forceFinalizeRun). Null-safe on every hop:
    // runs that were never force-finalized carry no sink and the
    // observation is simply not audited — the INFO log above already
    // recorded the lost claim. The sink itself owns the bounded-
    // registry lookup and its WARNING-on-miss policy; this method never
    // throws into the worker thread and never fires listener events
    private static void reportLateOutcomeObservation(
        TaskRun taskRun,
        TaskRunOutcome observedOutcome,
        long observedAtNanos
    ) {
        try {
            if (taskRun == null)
                return;

            WorkloadRun run = taskRun.getWorkloadRun();
            AbandonedRunAuditInt audit = run == null ? null : run.getAbandonedRunAudit();

            if (audit == null)
                return;

            LxTaskInt task = taskRun.getTask();

            audit.recordLateOutcome(new AbandonedRunRecord.LateTaskOutcome(
                taskRun.getTaskRunId(),
                task == null ? null : task.getTaskId(),
                taskRun.getOutcome(),
                observedOutcome,
                observedAtNanos,
                taskRun.getItemsProcessed()
            ));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reporting abandoned-run late outcome.", e);
        }
    }

    // fires onTaskRunFinished on every registered listener; per-listener
    // try/catch — a throwing listener is logged and never propagated
    private static void notifyTaskRunFinished(
        WorkloadRun run,
        TaskRunResult result
    ) {
        try {
            if (run == null)
                return;

            List<LxExecutionListenerInt> listeners = run.getListeners();

            for (int i = 0; i < listeners.size(); i++) {
                try {
                    listeners.get(i).onTaskRunFinished(result);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Execution listener threw on task run finished.", e);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while notifying task run finished.", e);
        }
    }

    // fires onWorkloadFinished exactly once — reached only when the
    // remaining-task counter hits zero; aggregates terminal task outcomes
    // into the WorkloadRunResult (FAILED dominates, then ABANDONED, then
    // CANCELLED; ABANDONED and TERMINATED task outcomes fold into the
    // cancelledTasks count because WorkloadRunResult carries no
    // abandonedTasks/terminatedTasks field — same convention as
    // TERMINATED before b-04)
    private static void fireWorkloadFinished(
        WorkloadRun run
    ) {
        try {
            if (run == null)
                return;

            // exactly-once consumer notification across every terminal
            // path — a manager-side synthesized result or a shutdown
            // force-finalize may have claimed the slot already; the
            // remaining-counter reaching zero a second time (e.g. stragglers
            // draining after a scheduleWorkload error) must not re-notify
            if (!run.tryClaimFinishedNotification()) {
                ProcessingResult.error(LogStatus.WARNING, "Duplicate workload finished notification suppressed for run [" + run.getRunId() + "].");
                return;
            }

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
                else if (outcome == TaskRunOutcome.ABANDONED) {
                    // b-04 — an abandoned slot is a declaration, not an
                    // observation: it folds into the non-failed bucket
                    // like TERMINATED, but still marks the workload
                    // outcome ABANDONED below when nothing truly failed
                    cancelledTasks++;
                    sawAbandonedTask = true;
                }
                else {
                    cancelledTasks++;
                }
            }

            WorkloadOutcome outcome;

            // b-04 — forceFinalizeRun records run.outcome=ABANDONED via
            // aggregateWorkloadResult BEFORE it stamps the per-slot
            // outcomes; a straggler drain that wins the finished-
            // notification CAS inside that window must report the
            // recorded declaration, not a recomputed FAILED
            if (run.getOutcome() == WorkloadOutcome.ABANDONED)
                outcome = WorkloadOutcome.ABANDONED;
            else if (failedTasks > 0)
                outcome = WorkloadOutcome.FAILED;
            else if (sawAbandonedTask)
                outcome = WorkloadOutcome.ABANDONED;
            else if (cancelledTasks > 0)
                outcome = WorkloadOutcome.CANCELLED;
            else
                outcome = WorkloadOutcome.COMPLETED;

            long finishedAtNanos = System.nanoTime();

            run.setOutcome(outcome);
            run.setFinishedAtNanos(finishedAtNanos);

            WorkloadRunResult result = new WorkloadRunResult(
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
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while firing workload finished.", e);
        }
    }

    // TOOLS
    // resolves the concrete engine token for worker-thread tracking — the
    // consumer contract LxCancellationTokenInt deliberately hides
    // track/untrack, so only engine-created ExecutionCancellationToken
    // instances are trackable; foreign token implementations simply stay
    // untracked (cooperative cancellation only). b-06: package-visible so
    // ExecutionManagerModule's abandon-escalation degradation check
    // classifies task tokens by the SAME trackability rule the worker
    // path uses — a token this returns null for is exactly a token
    // interrupt escalation cannot reach
    static ExecutionCancellationToken resolveTrackableToken(
        TaskRun taskRun
    ) {
        try {
            LxCancellationTokenInt token = taskRun == null ? null : taskRun.getCancellationToken();

            return token instanceof ExecutionCancellationToken ? (ExecutionCancellationToken) token : null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving trackable cancellation token.", e);
            return null;
        }
    }

    private static boolean isCancelled(
        LxCancellationTokenInt token
    ) {
        try {
            return token != null && token.isCancellationRequested();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking cancellation.", e);
            return false;
        }
    }
}
