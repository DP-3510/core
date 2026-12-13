package io.github.dp3510.core.tools.progress;
// java
// mvn
// own

public final class TerminalProgressState {

    // VARIABLES
    private final String PROGRESS_ID;
    private final String PROGRESS_NAME;
    private final TerminalProgressMode MODE;
    private final int percent;
    private final long completedSteps;
    private final long skippedSteps;
    private final long totalSteps;
    private final TerminalProgressStatus STATUS;
    private final boolean interrupted;
    private final long updateSequence;
    private final long startedAtNanos;
    private final String progressDescription;

    // CONSTRUCTORS
    public TerminalProgressState(
        String progressId,
        String progressName,
        TerminalProgressMode mode,
        int percent,
        long completedSteps,
        long skippedSteps,
        long totalSteps,
        TerminalProgressStatus status,
        boolean interrupted,
        long updateSequence,
        long startedAtNanos,
        String progressDescription
    ) {
        this.PROGRESS_ID = progressId;
        this.PROGRESS_NAME = progressName;
        this.MODE = mode;
        this.percent = percent;
        this.completedSteps = completedSteps;
        this.skippedSteps = skippedSteps;
        this.totalSteps = totalSteps;
        this.STATUS = status;
        this.interrupted = interrupted;
        this.updateSequence = updateSequence;
        this.startedAtNanos = startedAtNanos;
        this.progressDescription = progressDescription;
    }

    // GETTERS
    public String getProgressId() { return this.PROGRESS_ID; }
    public String getProgressName() { return this.PROGRESS_NAME; }
    public TerminalProgressMode getMode() { return this.MODE; }
    public int getPercent() { return this.percent; }
    public long getCompletedSteps() { return this.completedSteps; }
    public long getSkippedSteps() { return this.skippedSteps; }
    public long getTotalSteps() { return this.totalSteps; }
    public TerminalProgressStatus getStatus() { return this.STATUS; }
    public boolean getInterrupted() { return this.interrupted; }
    public long getUpdateSequence() { return this.updateSequence; }
    public long getStartedAtNanos() { return this.startedAtNanos; }
    public String getProgressDescription() { return this.progressDescription; }
    public boolean isFinal() { return this.STATUS != TerminalProgressStatus.RUNNING; }
}
