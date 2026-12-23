package io.github.dp3510.core.core;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable outcome of a {@link BootstrapTransactionModule#rollback}
 * pass (lifecycle-hardening a-03): which bootstrap step failed, the
 * ORIGINAL step failure preserved verbatim (message, log status and the
 * stack-trace text a {@code ProcessingResult} carries — it has no
 * {@code Throwable} payload), every compensation/rollback-step failure
 * collected as a structured {@link CompensationFailure} instead of
 * masking the original failure, and the aggregate counters.
 *
 * <p>Ordering invariants this report documents (see
 * {@link BootstrapTransactionModule} javadoc): rollback runs while the
 * core lifecycle is still pre-terminal (the a-02 mutation gate would
 * deny the undo mutations under FAILED/SHUTTING_DOWN/TERMINATED), the
 * {@code FAILED} mark lands only AFTER the rollback completes, and under
 * a concurrent SHUTTING_DOWN the compensations are best-effort — their
 * gate denials are reported here as {@link CompensationFailure} entries
 * while the lifecycle correctly stays on the SHUTTING_DOWN -> TERMINATED
 * trajectory (pinned C-9 semantics).
 *
 * <p>The report never carries secret material: secret-key rollback
 * reports key NAMES only through step messages, and values are
 * {@code char[]} by contract and are never interpolated.
 *
 * @since 2.0.0
 */
public final class BootstrapRollbackReport {

    // VARIABLES
    private final String FAILED_STEP;
    private final String ORIGINAL_MESSAGE;
    private final LogStatus ORIGINAL_LOG_STATUS;
    private final String ORIGINAL_STACK_TRACE;
    private final List<CompensationFailure> COMPENSATION_FAILURES;
    private final List<String> NOTES;
    private final int COMPENSATIONS_RUN;
    private final int COMPENSATIONS_FAILED;

    // CONSTRUCTORS
    public BootstrapRollbackReport(
        String failedStep,
        String originalMessage,
        LogStatus originalLogStatus,
        String originalStackTrace,
        List<CompensationFailure> compensationFailures,
        List<String> notes,
        int compensationsRun,
        int compensationsFailed
    ) {
        this.FAILED_STEP = failedStep;
        this.ORIGINAL_MESSAGE = originalMessage;
        this.ORIGINAL_LOG_STATUS = originalLogStatus;
        this.ORIGINAL_STACK_TRACE = originalStackTrace;
        this.COMPENSATION_FAILURES = compensationFailures == null
            ? Collections.emptyList()
            : Collections.unmodifiableList(new ArrayList<>(compensationFailures));
        this.NOTES = notes == null
            ? Collections.emptyList()
            : Collections.unmodifiableList(new ArrayList<>(notes));
        this.COMPENSATIONS_RUN = compensationsRun;
        this.COMPENSATIONS_FAILED = compensationsFailed;
    }

    // GETTERS & SETTERS
    public String getFailedStep() { return this.FAILED_STEP; }
    public String getOriginalMessage() { return this.ORIGINAL_MESSAGE; }
    public LogStatus getOriginalLogStatus() { return this.ORIGINAL_LOG_STATUS; }
    public String getOriginalStackTrace() { return this.ORIGINAL_STACK_TRACE; }
    public List<CompensationFailure> getCompensationFailures() { return this.COMPENSATION_FAILURES; }
    public List<String> getNotes() { return this.NOTES; }
    public int getCompensationsRun() { return this.COMPENSATIONS_RUN; }
    public int getCompensationsFailed() { return this.COMPENSATIONS_FAILED; }

    // TOOLS
    // one-line audit summary carried as the BOOTSTRAP_ROLLBACK event
    // detail: counts plus the first failure so consumers can classify
    // without parsing the failure list
    public String summary() {
        StringBuilder summary = new StringBuilder();
        summary.append(this.COMPENSATIONS_RUN)
            .append(" rollback step(s) run, ")
            .append(this.COMPENSATIONS_FAILED)
            .append(" failed");

        if (!this.COMPENSATION_FAILURES.isEmpty()) {
            CompensationFailure first = this.COMPENSATION_FAILURES.get(0);
            summary.append("; first failure [")
                .append(first.getStepName())
                .append("]: ")
                .append(first.getMessage());
        }

        if (!this.NOTES.isEmpty())
            summary.append("; notes: ").append(String.join(" | ", this.NOTES));

        return summary.toString();
    }

    @Override
    public String toString() {
        return "BootstrapRollbackReport{failedStep=" + this.FAILED_STEP
            + ", compensationsRun=" + this.COMPENSATIONS_RUN
            + ", compensationsFailed=" + this.COMPENSATIONS_FAILED
            + ", compensationFailures=" + this.COMPENSATION_FAILURES
            + ", notes=" + this.NOTES + "}";
    }

    // INTERNAL TYPES
    // one failed rollback step: the recorded compensation name (or the
    // built-in restore step name), its message and the severity it
    // reported — immutable, secret-free
    public static final class CompensationFailure {

        private final String STEP_NAME;
        private final String MESSAGE;
        private final LogStatus SEVERITY;

        public CompensationFailure(
            String stepName,
            String message,
            LogStatus severity
        ) {
            this.STEP_NAME = stepName;
            this.MESSAGE = message;
            this.SEVERITY = severity;
        }

        public String getStepName() { return this.STEP_NAME; }
        public String getMessage() { return this.MESSAGE; }
        public LogStatus getSeverity() { return this.SEVERITY; }

        @Override
        public String toString() {
            return "[" + this.STEP_NAME + "] " + this.SEVERITY + ": " + this.MESSAGE;
        }

    }

}
