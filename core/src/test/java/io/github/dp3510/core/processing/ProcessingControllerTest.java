package io.github.dp3510.core.processing;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.interfaces.Processing;
import io.github.dp3510.core.main.ModuleManager;
import org.junit.jupiter.api.Test;

public class ProcessingControllerTest {

    @Test
    public void testWaitForActivationStopsWhenInterrupted() throws InterruptedException {
        MainConfigurations originalConfigurations = ModuleManager.getMainConfigurations();
        MainConfigurations testConfigurations = new MainConfigurations(false, false, "test-app");
        ModuleManager.setMainConfigurations(testConfigurations);

        try {
            ProcessingController controller = new ProcessingController(new Processing() {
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
            ModuleManager.setMainConfigurations(originalConfigurations);
        }
    }
}
