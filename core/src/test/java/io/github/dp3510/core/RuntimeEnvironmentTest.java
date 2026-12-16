package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class RuntimeEnvironmentTest {

    @AfterEach
    public void resetEnvironment() {
        ModuleManager.setEnvironment(EnvironmentModule.system());
    }

    @Test
    public void testRuntimeEnvironmentVariableCanBeEdited() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>()).with("TEST_RUNTIME_ENV", "before");
        ModuleManager.setEnvironment(environment);

        assertTrue(ModuleManager.existEnvironmentVariable("TEST_RUNTIME_ENV"));
        assertFalse(ModuleManager.existEnvironmentVariable("MISSING_RUNTIME_ENV"));

        ProcessingResult<LxEnvironmentInt> updateResult = ModuleManager.setEnvironmentVariable("TEST_RUNTIME_ENV", "after");

        assertTrue(updateResult.getSuccess());
        assertEquals("after", ModuleManager.getEnvironment().get("TEST_RUNTIME_ENV"));
    }

    @Test
    public void testSetEnvironmentVariableMarksKeyAsOverridden() {
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        ProcessingResult<LxEnvironmentInt> updateResult = ModuleManager.setEnvironmentVariable("TEST_OVERRIDDEN_ENV", "value");

        assertTrue(updateResult.getSuccess());
        assertTrue(ModuleManager.getEnvironment().isOverridden("TEST_OVERRIDDEN_ENV"));
        assertFalse(ModuleManager.getEnvironment().isOverridden("OTHER_ENV"));
    }

    @Test
    public void testModulesRebuildUsesRuntimeEnvironment() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>())
            .with("MAIN_MODULE_CORE_AUTO_START", "false")
            .with("MAIN_MODULE_IS_APP_ACTIVE", "true")
            .with("MAIN_MODULE_APP_NAME", "runtime-environment-test");
        ModuleManager.setEnvironment(environment);

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModulesWithResult();

        assertTrue(buildResult.getSuccess());
        assertEquals("runtime-environment-test", ModuleManager.getMainModule().APP_NAME);
        assertTrue(ModuleManager.getMainModule().IS_APP_ACTIVE);
    }
}
