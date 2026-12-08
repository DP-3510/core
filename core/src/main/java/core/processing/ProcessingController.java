package core.processing;
// java
// mvn
// own
import core.interfaces.Processing;
import core.main.ModuleManager;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class ProcessingController {

    private Processing processingClass;

    public Processing getProcessingClass() { return this.processingClass; }
    public void setProcessingClass(Processing processingClass) { this.processingClass = processingClass; }

    public ProcessingController(Processing processing) {
        this.processingClass = processing;
    }

    public void waitForActivation() {
        if (this.processingClass == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot start the processing loop because variable [processingClass] is null.");
            return;
        }

        while (!Thread.currentThread().isInterrupted()) {

            if (!ModuleManager.getMainConfigurations().IS_APP_ACTIVE) {
                if (!sleep(100))
                    break;
                continue;
            }

            runServiceLoop();
        }
    }

    private void runServiceLoop() {
        while (ModuleManager.getMainConfigurations().IS_APP_ACTIVE && !Thread.currentThread().isInterrupted()) {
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
