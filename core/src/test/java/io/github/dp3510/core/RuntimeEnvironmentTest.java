package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.ModuleBuilderController;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class RuntimeEnvironmentTest {

    @AfterEach
    public void resetEnvironment() {
        ModuleManager.setEnvironment(Environment.system());
    }

    @Test
    public void testRuntimeEnvironmentVariableCanBeEdited() {
        Environment environment = Environment.of(new HashMap<String, String>()).with("TEST_RUNTIME_ENV", "before");
        ModuleManager.setEnvironment(environment);

        assertTrue(ModuleManager.existEnvironmentVariable("TEST_RUNTIME_ENV"));
        assertFalse(ModuleManager.existEnvironmentVariable("MISSING_RUNTIME_ENV"));

        ProcessingResult<Environment> updateResult = ModuleManager.setEnvironmentVariable("TEST_RUNTIME_ENV", "after");

        assertTrue(updateResult.getSuccess());
        assertEquals("after", ModuleManager.getEnvironment().get("TEST_RUNTIME_ENV"));
    }

    @Test
    public void testSetEnvironmentVariableMarksKeyAsOverridden() {
        ModuleManager.setEnvironment(Environment.of(new HashMap<String, String>()));

        ProcessingResult<Environment> updateResult = ModuleManager.setEnvironmentVariable("TEST_OVERRIDDEN_ENV", "value");

        assertTrue(updateResult.getSuccess());
        assertTrue(ModuleManager.getEnvironment().isOverridden("TEST_OVERRIDDEN_ENV"));
        assertFalse(ModuleManager.getEnvironment().isOverridden("OTHER_ENV"));
    }

    @Test
    public void testConfigurationRebuildUsesRuntimeEnvironment() {
        Environment environment = Environment.of(new HashMap<String, String>())
            .with("CORE_AUTO_START", "false")
            .with("IS_APP_ACTIVE", "true")
            .with("APP_NAME", "runtime-environment-test");
        ModuleManager.setEnvironment(environment);

        ProcessingResult<Boolean> buildResult = new ModuleBuilderController().buildBasicConfigModulesWithResult();

        assertTrue(buildResult.getSuccess());
        assertEquals("runtime-environment-test", ModuleManager.getMainConfigurations().APP_NAME);
        assertTrue(ModuleManager.getMainConfigurations().IS_APP_ACTIVE);
    }
}
