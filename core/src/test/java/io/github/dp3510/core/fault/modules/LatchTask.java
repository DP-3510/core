package io.github.dp3510.core.fault.modules;
// java
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mat-09a fault-injection harness — LxTaskInt+LxTaskProcessorInt task
// that parks inside processTask until the test releases it (or the
// bounded await elapses), modeling an in-flight worker for shutdown-
// under-load and race legs. Extracted from the private mat-07 copy in
// TaskRunExecutionSupportTerminalOutcomeTest; the mat-07 file keeps its
// own copy untouched (optional extraction per mat-09-decomposition).
public class LatchTask implements LxTaskInt, LxTaskProcessorInt {

    // VARIABLES
    private final String TASK_ID;
    private final CountDownLatch ENTERED_LATCH;
    private final CountDownLatch RELEASE_LATCH;
    private final long MAX_WAIT_SECONDS;

    // CONSTRUCTORS
    public LatchTask(
        String taskId
    ) {
        this(taskId, 30L);
    }

    public LatchTask(
        String taskId,
        long maxWaitSeconds
    ) {
        this.TASK_ID = taskId;
        this.ENTERED_LATCH = new CountDownLatch(1);
        this.RELEASE_LATCH = new CountDownLatch(1);
        this.MAX_WAIT_SECONDS = maxWaitSeconds;
    }

    // LIFECYCLE
    public boolean awaitEntered(
        long timeout,
        TimeUnit unit
    ) throws InterruptedException {
        return this.ENTERED_LATCH.await(timeout, unit);
    }

    public void release(

    ) {
        this.RELEASE_LATCH.countDown();
    }

    // LxTaskInt
    @Override
    public String getTaskId() {
        return this.TASK_ID;
    }

    @Override
    public LxTaskConfigurationInt getConfiguration() {
        return null;
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(true);
    }

    // LxTaskProcessorInt
    @Override
    public ProcessingResult<Boolean> processTask(
        LxExecutionContextInt context
    ) {
        this.ENTERED_LATCH.countDown();

        try {
            this.RELEASE_LATCH.await(this.MAX_WAIT_SECONDS, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ProcessingResult.error(LogStatus.WARNING, "latch task interrupted.", e);
        }

        return ProcessingResult.success(true);
    }
}
