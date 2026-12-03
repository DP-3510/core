package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class CoreBootstrapTest {

    @AfterEach
    public void resetLogOutput() {
        LogOutput.resetSink();
    }

    @Test
    public void testCoreBootstrapReturnsResultAndLifecycleStatus() {
        Map<String, String> values = new HashMap<>();
        values.put("CORE_AUTO_START", "false");
        values.put("IS_APP_ACTIVE", "true");
        values.put("APP_NAME", "bootstrap-test");

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("test-version")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState());
        assertEquals("test-version", ModuleManager.getAppVersion());
    }

    @Test
    public void testEnvironmentOverlay() {
        Environment base = Environment.of(new HashMap<String, String>());
        Environment overridden = base.with("CORE_AUTO_START", "false").with("APP_NAME", "overlay-test");

        assertEquals("false", overridden.get("CORE_AUTO_START"));
        assertEquals("overlay-test", overridden.get("APP_NAME"));
        assertNull(base.get("CORE_AUTO_START"));
    }

    @Test
    public void testLogOutputSinkCapturesErrorEntries() {
        ModuleManager.setDebuggingConfigurations(new DebuggingConfigurations(
            0,
            true,
            true,
            true,
            true,
            true,
            true
        ));

        final StringBuilder captured = new StringBuilder();
        final boolean[] errorStream = new boolean[1];

        LogOutput.setSink(new LogOutput.Sink() {
            @Override
            public void print(
                String output,
                boolean isErrorStream
            ) {
                captured.append(output);
                errorStream[0] = isErrorStream;
            }
        });

        ProcessingResult.error("captured error.");

        assertTrue(captured.toString().contains("captured error."));
        assertTrue(errorStream[0]);
    }
}
