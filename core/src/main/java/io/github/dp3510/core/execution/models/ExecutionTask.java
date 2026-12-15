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

    // CONSTRUCTORS
    public ExecutionTask(
        String ownerId,
        String description,
        Runnable runnable
    ) {
        this.ownerId = ownerId;
        this.description = description;
        this.runnable = runnable;
    }

    // GETTERS & SETTERS
    public String getOwnerId() { return this.ownerId; }
    public String getDescription() { return this.description; }
    public Runnable getRunnable() { return this.runnable; }

    // RUNNABLE
    @Override
    public void run() {
        this.runnable.run();
    }
}
