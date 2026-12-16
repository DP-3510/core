package io.github.dp3510.core.tools.debugging;
// java
import static org.junit.jupiter.api.Assertions.*;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own

import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ProcessingResultTest {

    @AfterEach
    public void tearDown() {
        if (ModuleManager.getDebuggingModule() == null)
            ModuleManager.addModule(DebuggingModule.class, new DebuggingModule());
    }

    @Test
    public void testResultConstructionWithoutDebuggingModuleDoesNotThrow() {
        ModuleManager.removeModule(DebuggingModule.class);

        ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.INFO, "probe message.", true);

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals("probe message.", result.getMessage());
    }

    @Test
    public void testCoreStatusExistsWithColoredPrefix() {
        assertNotNull(LogStatus.valueOf("CORE"));

        ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.CORE, "core milestone probe.");

        assertTrue(result.getLog().contains("[CORE]"));
    }

    @Test
    public void testErrorResultConstructionWithoutDebuggingModuleDoesNotThrow() {
        ModuleManager.removeModule(DebuggingModule.class);

        ProcessingResult<Boolean> result = ProcessingResult.error(LogStatus.ERROR, "probe error.");

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }
}
