package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityListenerInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class StopCommandTest {

    private static final String EXPECTED_DEACTIVATION_REASON = "$ stop command";

    private final LxAppActivityInt originalAppActivity = ModuleManager.getModule(LxAppActivityInt.class);
    private final MainModule originalMainModule = ModuleManager.getModule(MainModule.class);
    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.getModuleRegistry().storeModule(LxAppActivityInt.class, this.originalAppActivity);
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, this.originalMainModule);
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private void installAppActivity(
        RecordingAppActivity appActivity
    ) {
        ModuleManager.getModuleRegistry().storeModule(LxAppActivityInt.class, appActivity);
    }

    private void installConfigurationsModule(
        TerminalConfigurationsModule module
    ) {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class, module);
    }

    // TESTS
    @Test
    public void testProcessingDelegatesToAppActivityAndPrintsInactiveSection() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.deactivationResult = ProcessingResult.success(LogStatus.INFO, "The app was deactivated.", true);
        installAppActivity(appActivity);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StopCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(appActivity.deactivationCalled);
        assertEquals(EXPECTED_DEACTIVATION_REASON, appActivity.deactivationReason);
        assertTrue(output.contains("Business activity"));
        assertTrue(output.contains("APPLICATION"));
        assertTrue(output.contains("INACTIVE"));
    }

    @Test
    public void testProcessingFallsBackToMainModuleFlagWhenAppActivityFails() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.deactivationResult = ProcessingResult.error(LogStatus.ERROR, "The app activity request failed.");
        installAppActivity(appActivity);

        MainModule mainModule = new MainModule();
        mainModule.IS_APP_ACTIVE = true;
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, mainModule);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StopCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // fallback path: the direct flag write is what the watchdog propagates
        assertFalse(mainModule.IS_APP_ACTIVE);
        assertTrue(output.contains("APPLICATION"));
        assertTrue(output.contains("INACTIVE"));
    }

    @Test
    public void testProcessingReportsErrorWhenDeactivationIsUnavailable() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.deactivationResult = ProcessingResult.error(LogStatus.ERROR, "The app activity request failed.");
        installAppActivity(appActivity);

        // no MAIN_MODULE registered: both the app-activity path and the
        // direct-flag fallback fail, so the command must not print the
        // activity section and must not throw
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StopCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(appActivity.deactivationCalled);
        assertFalse(output.contains("APPLICATION"));
    }

    @Test
    public void testProcessingDoesNotPropagateAppActivityException() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.deactivationException = new RuntimeException("Injected app-activity failure.");
        installAppActivity(appActivity);

        // an exception inside requestDeactivation aborts before the fallback,
        // so the flag must stay untouched even with a MAIN_MODULE present
        MainModule mainModule = new MainModule();
        mainModule.IS_APP_ACTIVE = true;
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, mainModule);

        runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StopCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(appActivity.deactivationCalled);
        assertTrue(mainModule.IS_APP_ACTIVE);
    }

    @Test
    public void testCommandContractDeclaresMainDocs() {
        StopCommand command = new StopCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("sets business activity of application to false.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Main", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    // TESTS — layer-colored-output s12: the "Business activity" section
    // title goes through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionTitleCarriesCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installConfigurationsModule(new TerminalConfigurationsModule());

        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.deactivationResult = ProcessingResult.success(LogStatus.INFO, "The app was deactivated.", true);
        installAppActivity(appActivity);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StopCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"
        String commandLayer = LayerOutput.resolveCommand(new StopCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Business activity")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installConfigurationsModule(new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            false, "core=cyan", "gray"));

        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.deactivationResult = ProcessingResult.success(LogStatus.INFO, "The app was deactivated.", true);
        installAppActivity(appActivity);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StopCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Business activity"), output);
        assertFalse(output.contains("\u001B[36mBusiness activity"), output);
    }

    // INTERNAL TYPES
    private static class RecordingAppActivity implements LxAppActivityInt {

        public boolean deactivationCalled = false;
        public String deactivationReason = null;
        public ProcessingResult<Boolean> deactivationResult = ProcessingResult.error(LogStatus.ERROR, "No result configured.");
        public RuntimeException deactivationException = null;

        @Override
        public boolean isAppActive() {
            return true;
        }

        @Override
        public ProcessingResult<String> subscribe(
            LxAppActivityListenerInt listener
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Subscription recorded.", "test-subscription");
        }

        @Override
        public ProcessingResult<Boolean> unsubscribe(
            String subscriptionId
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Unsubscription recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> requestDeactivation(
            String reason
        ) {
            this.deactivationCalled = true;
            this.deactivationReason = reason;

            if (this.deactivationException != null)
                throw this.deactivationException;

            return this.deactivationResult;
        }

        @Override
        public ProcessingResult<Boolean> requestActivation() {
            return ProcessingResult.success(LogStatus.INFO, "Activation recorded.", true);
        }
    }
}
