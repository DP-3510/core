package io.github.dp3510.core.builders.env.modules;
// java
import java.util.HashMap;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class DebuggingModuleBuilderTest {

    @Test
    public void testDebuggingModuleUsesDefaults() {
        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().CORE_OUT_PUT);
        assertTrue(result.getData().CORE_EVENT_OUT_PUT);
        assertFalse(result.getData().INFO_OUT_PUT);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testDebuggingModuleUsesExplicitCoreEventOutPut() {
        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_CORE_OUT_PUT", "false");
        values.put("DEBUGGING_MODULE_CORE_EVENT_OUT_PUT", "false");
        values.put("DEBUGGING_MODULE_INFO_OUT_PUT", "true");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CORE_OUT_PUT);
        assertFalse(result.getData().CORE_EVENT_OUT_PUT);
        assertTrue(result.getData().INFO_OUT_PUT);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testInvalidBooleanFailsBuild() {
        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_CORE_EVENT_OUT_PUT", "not-a-boolean");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }
}
