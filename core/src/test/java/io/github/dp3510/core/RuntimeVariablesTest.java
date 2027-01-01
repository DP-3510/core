package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class RuntimeVariablesTest {

    @AfterEach
    public void resetVariables() {
        ModuleManager.setVariables(VariablesModule.system());
    }

    @Test
    public void testRuntimeVariableCanBeEdited() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>()).with("TEST_RUNTIME_VAR", "before");
        ModuleManager.setVariables(variables);

        assertTrue(ModuleManager.existsVariable("TEST_RUNTIME_VAR"));
        assertFalse(ModuleManager.existsVariable("MISSING_RUNTIME_VAR"));

        ProcessingResult<LxVariablesInt> updateResult = ModuleManager.setVariable("TEST_RUNTIME_VAR", "after");

        assertTrue(updateResult.getSuccess());
        assertEquals("after", ModuleManager.getVariables().get("TEST_RUNTIME_VAR"));
    }

    @Test
    public void testSetVariableMarksKeyAsOverridden() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        ProcessingResult<LxVariablesInt> updateResult = ModuleManager.setVariable("TEST_OVERRIDDEN_VAR", "value");

        assertTrue(updateResult.getSuccess());
        assertTrue(ModuleManager.getVariables().isOverridden("TEST_OVERRIDDEN_VAR"));
        assertFalse(ModuleManager.getVariables().isOverridden("OTHER_VAR"));
    }

    @Test
    public void testModulesRebuildUsesRuntimeVariables() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .with("MAIN_MODULE_CORE_AUTO_START", "false")
            .with("MAIN_MODULE_IS_APP_ACTIVE", "true")
            .with("MAIN_MODULE_APP_NAME", "runtime-variables-test");
        ModuleManager.setVariables(variables);

        ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildBasicModulesWithResult();

        assertTrue(buildResult.getSuccess());
        assertEquals("runtime-variables-test", ModuleManager.getMainModule().APP_NAME);
        assertTrue(ModuleManager.getMainModule().IS_APP_ACTIVE);
    }
}
