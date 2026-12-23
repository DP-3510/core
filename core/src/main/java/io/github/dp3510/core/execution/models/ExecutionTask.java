package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// engine-internal runnable unit submitted to the worker pool — carries an
// owner id (permit scope) and an opaque Runnable driving one unit of work;
// outcomes flow back via LxExecutionListenerInt callbacks + metrics/lifecycle,
// never through the pool thread return value
public final class ExecutionTask implements Runnable {

    // VARIABLES
    private final String ownerId;
    private final String description;
    private final Runnable runnable;
    // adaptive-policy-targets s3 — optional per-task scheduling-priority
    // hint on the Thread scale 1..10; <=0 = unspecified -> the pool
    // resolves the effective level from the adaptive WORKER_PRIORITY
    // directive (or the default lane when absent). Stamped into the
    // worker queue at enqueue; a forward seam for L2 per-task priority —
    // no producer sets it this initiative
    private final int priorityHint;

    // CONSTRUCTORS
    public ExecutionTask(
        String ownerId,
        String description,
        Runnable runnable
    ) {
        this(ownerId, description, runnable, 0);
    }

    public ExecutionTask(
        String ownerId,
        String description,
        Runnable runnable,
        int priorityHint
    ) {
        this.ownerId = ownerId;
        this.description = description;
        this.runnable = runnable;
        this.priorityHint = priorityHint;
    }

    // GETTERS & SETTERS
    public String getOwnerId() { return this.ownerId; }
    public String getDescription() { return this.description; }
    public Runnable getRunnable() { return this.runnable; }
    public int getPriorityHint() { return this.priorityHint; }

    // RUNNABLE
    @Override
    public void run() {
        this.runnable.run();
    }
}
