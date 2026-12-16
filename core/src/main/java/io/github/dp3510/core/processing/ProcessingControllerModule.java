package io.github.dp3510.core.processing;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxProcessingInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ProcessingControllerModule implements LxExecutableInt {

    private LxProcessingInt processingClass;

    public LxProcessingInt getProcessingClass() { return this.processingClass; }
    public void setProcessingClass(LxProcessingInt processingClass) { this.processingClass = processingClass; }

    public ProcessingControllerModule(LxProcessingInt processing) {
        this.processingClass = processing;
    }

    public ProcessingResult<Boolean> execute() {
        try {
            if (this.processingClass == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot start the processing loop because variable [processingClass] is null.");

            waitForActivation();

            return ProcessingResult.success(LogStatus.INFO, "The processing loop was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the processing loop.", e);
        }
    }

    public void waitForActivation() {
        if (this.processingClass == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot start the processing loop because variable [processingClass] is null.");
            return;
        }

        while (!Thread.currentThread().isInterrupted()) {

            if (!ModuleManager.getMainModule().IS_APP_ACTIVE) {
                if (!sleep(100))
                    break;
                continue;
            }

            runServiceLoop();
        }
    }

    private void runServiceLoop() {
        while (ModuleManager.getMainModule().IS_APP_ACTIVE && !Thread.currentThread().isInterrupted()) {
            executeDomainLogic();

            if (!sleep(500))
                break;
        }
    }

    private void executeDomainLogic() {
        try {
            this.processingClass.processing();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing domain processing logic.", e);
        }
    }

    private static boolean sleep(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
