package io.github.dp3510.core.tools.debugging;
// java
import static org.junit.jupiter.api.Assertions.*;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own

import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ProcessingResultTest {

    @AfterEach
    public void tearDown() {
        if (ModuleManager.getDebuggingConfigurations() == null)
            ModuleManager.addModule(DebuggingConfigurations.class, new DebuggingConfigurations());
    }

    @Test
    public void testResultConstructionWithoutDebuggingConfigurationsDoesNotThrow() {
        ModuleManager.removeModule(DebuggingConfigurations.class);

        ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.INFO, "probe message.", true);

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals("probe message.", result.getMessage());
    }

    @Test
    public void testErrorResultConstructionWithoutDebuggingConfigurationsDoesNotThrow() {
        ModuleManager.removeModule(DebuggingConfigurations.class);

        ProcessingResult<Boolean> result = ProcessingResult.error(LogStatus.ERROR, "probe error.");

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }
}
