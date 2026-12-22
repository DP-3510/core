package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.progress.LxProgressTaskInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

/**
 * Terminal progress command adapter (engine-04b / ruling R6): migrated
 * from the deleted {@code LxInterruptibleCommandInt} + void
 * {@code processing()} to {@link LxCommandInt} —
 * {@link #processing(TerminalCommandInvocation)} returns the truthful
 * {@link ProcessingResult}{@code <Boolean>} ({@code data=true} only on
 * clean task completion; interruption and task failure report error
 * results so {@code &&} chain gating sees them), and the former
 * {@code interrupt()} hook is now the {@link LxCommandInt#interrupt()}
 * override invoked unconditionally by the command controller.
 *
 * <p>{@link #fetchInteractiveInput()} is overridden to {@code true}
 * EXPLICITLY (the LxCommandInt default flipped to {@code false} in
 * 2.0.0 — audit S4): the adapter occupies the single interactive-input
 * slot exactly like its pre-rework self (it never read the removed
 * {@code LxNonInteractiveCommandInt} marker and never reads stdin),
 * which is also what keeps it reachable through {@code $ interrupt} —
 * {@code interruptActiveCommand} only targets slot-holding commands.
 * The adapter's own {@code processingStarted} guard still rejects
 * overlapping executions.
 *
 * @since 1.5.0
 */
public class TerminalProgressCommandAdapter implements LxCommandInt {

    // VARIABLES
    private final Object TASK_LOCK;
    private final String PROGRESS_NAME;
    private final long TOTAL_STEPS;
    private final boolean STEP_BASED;
    private final LxProgressControllerInt PROGRESS_CONTROLLER;
    private final LxProgressTaskInt TASK;

    private volatile boolean interruptionRequested;
    private volatile boolean taskFailed;
    private volatile boolean processingStarted;
    private volatile LxProgressSessionInt progress;
    private volatile Thread taskThread;

    // CONSTRUCTORS
    public TerminalProgressCommandAdapter(
        String progressName,
        LxProgressControllerInt progressController,
        LxProgressTaskInt task
    ) {
        this.TASK_LOCK = new Object();
        this.PROGRESS_NAME = progressName;
        this.TOTAL_STEPS = 0;
        this.STEP_BASED = false;
        this.PROGRESS_CONTROLLER = progressController;
        this.TASK = task;

        this.interruptionRequested = false;
        this.taskFailed = false;
        this.processingStarted = false;
        this.progress = null;
        this.taskThread = null;
    }

    public TerminalProgressCommandAdapter(
        String progressName,
        long totalSteps,
        LxProgressControllerInt progressController,
        LxProgressTaskInt task
    ) {
        this.TASK_LOCK = new Object();
        this.PROGRESS_NAME = progressName;
        this.TOTAL_STEPS = totalSteps;
        this.STEP_BASED = true;
        this.PROGRESS_CONTROLLER = progressController;
        this.TASK = task;

        this.interruptionRequested = false;
        this.taskFailed = false;
        this.processingStarted = false;
        this.progress = null;
        this.taskThread = null;
    }

    // VALIDATORS
    private boolean validateInputArgs() {
        try {
            if (this.PROGRESS_NAME == null || this.PROGRESS_NAME.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressName] is null or empty.");
                return false;
            }

            if (containsUnsafeControlCharacters(this.PROGRESS_NAME)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressName] contains control characters.");
                return false;
            }

            if (this.PROGRESS_CONTROLLER == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressController] is null.");
                return false;
            }

            if (this.TASK == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [task] is null.");
                return false;
            }

            if (this.STEP_BASED && this.TOTAL_STEPS < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [totalSteps] has an invalid value [" + this.TOTAL_STEPS + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress command adapter input arguments.", e);
            return false;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        String progressName = this.PROGRESS_NAME;
        try {
            if (!validateInputArgs()) {
                ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
                return ProcessingResult.error(LogStatus.ERROR,
                    "Wrong input args for terminal progress command [" + progressName + "].", false);
            }

            boolean alreadyRunning = false;
            synchronized (TASK_LOCK) {
                if (this.processingStarted)
                    alreadyRunning = true;
                else
                    this.processingStarted = true;
            }

            if (alreadyRunning) {
                ProcessingResult.error(LogStatus.WARNING, "Terminal progress command [" + progressName + "] is already running.");
                return ProcessingResult.error(LogStatus.WARNING,
                    "Terminal progress command [" + progressName + "] is already running.", false);
            }

            LxProgressSessionInt progressToUse = null;
            boolean joinWasInterrupted = false;
            // snapshots of the volatile run flags taken inside the
            // finalizer BEFORE they are reset — they decide the
            // truthful ProcessingResult returned below
            boolean interruptedOutcome = false;
            boolean failedOutcome = false;

            try {
                ProcessingResult<LxProgressSessionInt> progressStartResult;
                if (this.STEP_BASED)
                    progressStartResult = PROGRESS_CONTROLLER.startStepProgress(this.PROGRESS_NAME, this.TOTAL_STEPS);
                else
                    progressStartResult = PROGRESS_CONTROLLER.startProgress(this.PROGRESS_NAME);

                if (!progressStartResult.getSuccess() || progressStartResult.getData() == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to start terminal progress.");
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot proceed, failed to start terminal progress [" + progressName + "].", false);
                }

                progressToUse = progressStartResult.getData();
                this.progress = progressToUse;

                if (this.interruptionRequested)
                    progressToUse.markInterrupted();

                final LxProgressSessionInt taskProgress = progressToUse;
                final LxProgressTaskInt taskToExecute = this.TASK;
                Runnable taskRunnable = new Runnable() {
                    @Override
                    public void run() {
                        try {
                            ProcessingResult<Boolean> taskResult = taskToExecute.processing(taskProgress);
                            if (taskResult == null || !taskResult.getSuccess())
                                taskFailed = true;
                        }
                        catch (Throwable t) {
                            // an abrupt worker termination, including Errors, must never
                            // be mistaken for a successful task completion
                            taskFailed = true;
                            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal progress task [" + PROGRESS_NAME + "].", t);
                        }
                    }
                };

                Thread worker = new Thread(taskRunnable);
                worker.setName("terminal-progress-task-" + normalizeThreadName(this.PROGRESS_NAME));
                // daemon: the adapter joins the worker itself, so the task
                // thread must never pin JVM exit while it is still running
                worker.setDaemon(true);
                this.taskThread = worker;

                try {
                    worker.start();

                    if (this.interruptionRequested)
                        worker.interrupt();

                    while (true) {
                        try {
                            worker.join();
                            break;
                        }
                        catch (InterruptedException e) {
                            joinWasInterrupted = true;
                            this.interruptionRequested = true;
                            progressToUse.markInterrupted();
                            worker.interrupt();
                        }
                    }
                }
                catch (Exception e) {
                    this.taskFailed = true;
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while waiting for terminal progress task [" + this.PROGRESS_NAME + "].", e);
                }
            }
            catch (Exception e) {
                this.taskFailed = true;
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal progress command adapter.", e);
            }
            finally {
                // finalization is guaranteed even when the worker or the join path fails
                // abruptly; interruption always dominates failure and completion
                if (progressToUse != null) {
                    TerminalProgressState latestState = null;
                    try {
                        latestState = progressToUse.fetchState();
                    }
                    catch (Exception e) {
                        ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching terminal progress state [" + this.PROGRESS_NAME + "].", e);
                    }

                    boolean finalizeAsInterrupted = this.interruptionRequested || joinWasInterrupted || (latestState != null && latestState.getInterrupted());
                    finalizeProgress(progressToUse, finalizeAsInterrupted, this.taskFailed);

                    interruptedOutcome = finalizeAsInterrupted;
                }
                else {
                    // no session was ever started — interruption flags
                    // still decide the truthful outcome below
                    interruptedOutcome = this.interruptionRequested || joinWasInterrupted;
                }

                // snapshot BEFORE the per-run reset below so the
                // returned ProcessingResult reports the truthful
                // outcome (interrupted ⇒ &&-failure, task failure ⇒
                // &&-failure, clean completion ⇒ data=true)
                failedOutcome = this.taskFailed;

                // per-run state is reset so the same adapter can run repeated commands,
                // while a concurrent overlapping execution is still rejected above
                this.interruptionRequested = false;
                this.taskFailed = false;
                this.progress = null;
                this.taskThread = null;
                this.processingStarted = false;
            }

            if (joinWasInterrupted)
                Thread.currentThread().interrupt();

            if (interruptedOutcome)
                return ProcessingResult.error(LogStatus.WARNING,
                    "Terminal progress command [" + progressName + "] was interrupted.", false);

            if (failedOutcome)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal progress command [" + progressName + "] task failed.", false);

            return ProcessingResult.success(LogStatus.INFO,
                "Terminal progress command [" + progressName + "] completed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing terminal progress command adapter [" + progressName + "].", e);
        }
    }

    // occupies the single interactive-input slot WITHOUT reading stdin:
    // required so interruptActiveCommand can target it via $ interrupt
    // (explicit override — the LxCommandInt default is false since 2.0.0)
    @Override
    public boolean fetchInteractiveInput() {
        return true;
    }

    @Override
    public ProcessingResult<Boolean> interrupt() {
        try {
            this.interruptionRequested = true;

            LxProgressSessionInt progressSnapshot = this.progress;
            Thread taskThreadSnapshot = this.taskThread;

            if (progressSnapshot != null)
                progressSnapshot.markInterrupted();

            if (taskThreadSnapshot != null)
                taskThreadSnapshot.interrupt();

            return ProcessingResult.success(LogStatus.INFO, "Interruption was requested for terminal progress command [" + this.PROGRESS_NAME + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting terminal progress command.", e);
        }
    }

    // TOOLS
    private static boolean containsUnsafeControlCharacters(
        String text
    ) {
        if (text == null)
            return false;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);
            if (currentChar < 32 || currentChar == 127)
                return true;
        }

        return false;
    }

    private boolean finalizeProgress(
        LxProgressSessionInt progressToFinalize,
        boolean finalizeAsInterrupted,
        boolean finalizeAsFailed
    ) {
        try {
            if (progressToFinalize == null)
                return false;

            if (finalizeAsInterrupted)
                progressToFinalize.completeInterrupted();
            else if (finalizeAsFailed)
                progressToFinalize.completeFailed();
            else
                progressToFinalize.complete();

            TerminalProgressState finalState = progressToFinalize.fetchState();
            return finalState != null && finalState.isFinal();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing terminal progress command [" + this.PROGRESS_NAME + "].", e);
            return false;
        }
    }

    private String normalizeThreadName(
        String commandName
    ) {
        if (commandName == null)
            return "unknown";

        String normalized = commandName.trim().replaceAll("[^a-zA-Z0-9._-]", "-");
        if (normalized.isEmpty())
            return "unknown";

        return normalized;
    }
}
