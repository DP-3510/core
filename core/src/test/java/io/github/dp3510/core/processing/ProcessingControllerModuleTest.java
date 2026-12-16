package io.github.dp3510.core.processing;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.interfaces.lifecycle.Processing;
import io.github.dp3510.core.core.ModuleManager;
import org.junit.jupiter.api.Test;

public class ProcessingControllerModuleTest {

    @Test
    public void testWaitForActivationStopsWhenInterrupted() throws InterruptedException {
        MainModule originalModule = ModuleManager.getMainModule();
        MainModule testModule = new MainModule(false, false, "test-app");
        ModuleManager.setMainModule(testModule);

        try {
            ProcessingControllerModule controller = new ProcessingControllerModule(new Processing() {
                @Override
                public void processing() {

                }
            });

            Thread thread = new Thread(controller::waitForActivation);
            thread.start();
            Thread.sleep(50);
            thread.interrupt();
            thread.join(1000);

            assertFalse(thread.isAlive());
        }
        finally {
            ModuleManager.setMainModule(originalModule);
        }
    }
}
