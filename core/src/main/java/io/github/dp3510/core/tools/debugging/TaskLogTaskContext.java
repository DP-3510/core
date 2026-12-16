package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;

// value object the execution engine fills when a task run starts; the task-log
// controller stores it only to render marker lines (taskId/seq) — the progress
// handle is carried opaquely for engine-side use and is never touched here
public class TaskLogTaskContext {

    // VARIABLES
    private final String taskId;
    private final String taskSlug;
    private final String workloadId;
    private final int seq;
    private final long startedAtNanos;
    private final LxProgressSessionInt progress;

    // CONSTRUCTORS
    public TaskLogTaskContext(
        String taskId,
        String taskSlug,
        String workloadId,
        int seq,
        long startedAtNanos,
        LxProgressSessionInt progress
    ) {
        this.taskId = taskId;
        this.taskSlug = taskSlug;
        this.workloadId = workloadId;
        this.seq = seq;
        this.startedAtNanos = startedAtNanos;
        this.progress = progress;
    }

    // GETTERS & SETTERS
    public String getTaskId() { return this.taskId; }
    public String getTaskSlug() { return this.taskSlug; }
    public String getWorkloadId() { return this.workloadId; }
    public int getSeq() { return this.seq; }
    public long getStartedAtNanos() { return this.startedAtNanos; }
    public LxProgressSessionInt getProgress() { return this.progress; }
}
