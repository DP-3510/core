package core.processing;
// java
// mvn
// own
import core.interfaces.Processing;
import core.main.ModuleManager;

public class ProcessingController {

    private Processing processingClass;
    
    public Processing getProcessingClass() { return this.processingClass; }
    public void setProcessingClass(Processing processingClass) { this.processingClass = processingClass; }

    public ProcessingController(Processing processing) {
        this.processingClass = processing;
    }

    public void waitForActivation() {
        
        while (true) {
        
            if (!ModuleManager.getMainConfigurations().IS_APP_ACTIVE) {
                sleep(100);
                continue;
            }
        
            runServiceLoop();
        }
    }

    private void runServiceLoop() {
        while (ModuleManager.getMainConfigurations().IS_APP_ACTIVE) {
            executeDomainLogic();
            sleep(500);
        }
    }

    private void executeDomainLogic() {
        this.processingClass.processing();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }    
}
