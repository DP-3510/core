package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
public class CoreBootstrapModuleTest {

    // the bootstrap writes BASIC_STARTED/STARTED/FAILED into the shared
    // lifecycle status — capture and restore it so later classes see the
    // state they found (audit F45 transition validation makes dirty
    // lifecycle state observable)
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    @AfterEach
    public void resetLogOutput() {
        LogOutputModule.getInstance().resetSink();

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
        else
            ModuleManager.removeModule(CoreLifecycleStatus.class);
    }

    @Test
    public void testCoreBootstrapReturnsResultAndLifecycleStatus() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "bootstrap-test");

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("test-version")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState());
        assertEquals("test-version", ModuleManager.getAppVersion());
    }

    @Test
    public void testEnvironmentOverlay() {
        LxEnvironmentInt base = EnvironmentModule.of(new HashMap<String, String>());
        LxEnvironmentInt overridden = base.with("MAIN_MODULE_CORE_AUTO_START", "false").with("MAIN_MODULE_APP_NAME", "overlay-test");

        assertEquals("false", overridden.get("MAIN_MODULE_CORE_AUTO_START"));
        assertEquals("overlay-test", overridden.get("MAIN_MODULE_APP_NAME"));
        assertNull(base.get("MAIN_MODULE_CORE_AUTO_START"));
    }

    @Test
    public void testLogOutputSinkCapturesErrorEntries() {
        ModuleManager.setDebuggingModule(new DebuggingModule(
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

        LogOutputModule.getInstance().setSink(new LxLogSinkInt() {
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
