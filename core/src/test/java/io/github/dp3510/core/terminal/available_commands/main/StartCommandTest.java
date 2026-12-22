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
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class StartCommandTest {

    private final LxAppActivityInt originalAppActivity = ModuleManager.getModule(LxAppActivityInt.class);
    private final MainModule originalMainModule = ModuleManager.getModule(MainModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.getModuleRegistry().storeModule(LxAppActivityInt.class, this.originalAppActivity);
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, this.originalMainModule);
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

    private void installMainModule(
        boolean appActive
    ) {
        MainModule mainModule = new MainModule();
        mainModule.IS_APP_ACTIVE = appActive;
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, mainModule);
    }

    // TESTS
    @Test
    public void testProcessingDelegatesToAppActivityAndPrintsActiveSection() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.activationResult = ProcessingResult.success(LogStatus.INFO, "The app was activated.", true);
        installAppActivity(appActivity);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StartCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(appActivity.activationCalled);
        assertTrue(output.contains("Business activity"));
        assertTrue(output.contains("APPLICATION"));
        assertTrue(output.contains("ACTIVE"));
    }

    @Test
    public void testProcessingFallsBackToMainModuleFlagWhenAppActivityFails() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.activationResult = ProcessingResult.error(LogStatus.ERROR, "The app activity request failed.");
        installAppActivity(appActivity);

        MainModule mainModule = new MainModule();
        mainModule.IS_APP_ACTIVE = false;
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, mainModule);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StartCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // fallback path: the direct flag write is what the watchdog propagates
        assertTrue(mainModule.IS_APP_ACTIVE);
        assertTrue(output.contains("APPLICATION"));
        assertTrue(output.contains("ACTIVE"));
    }

    @Test
    public void testProcessingReportsErrorWhenActivationIsUnavailable() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.activationResult = ProcessingResult.error(LogStatus.ERROR, "The app activity request failed.");
        installAppActivity(appActivity);

        // no MAIN_MODULE registered: both the app-activity path and the
        // direct-flag fallback fail, so the command must not print the
        // activity section and must not throw
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StartCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(appActivity.activationCalled);
        assertFalse(output.contains("APPLICATION"));
    }

    @Test
    public void testProcessingDoesNotPropagateAppActivityException() {
        RecordingAppActivity appActivity = new RecordingAppActivity();
        appActivity.activationException = new RuntimeException("Injected app-activity failure.");
        installAppActivity(appActivity);

        // an exception inside requestActivation aborts before the fallback,
        // so the flag must stay untouched even with a MAIN_MODULE present
        MainModule mainModule = new MainModule();
        mainModule.IS_APP_ACTIVE = false;
        ModuleManager.getModuleRegistry().storeModule(MainModule.class, mainModule);

        runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new StartCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(appActivity.activationCalled);
        assertFalse(mainModule.IS_APP_ACTIVE);
    }

    @Test
    public void testCommandContractDeclaresMainDocs() {
        StartCommand command = new StartCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("sets business activity of application to true.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Main", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    // INTERNAL TYPES
    private static class RecordingAppActivity implements LxAppActivityInt {

        public boolean activationCalled = false;
        public ProcessingResult<Boolean> activationResult = ProcessingResult.error(LogStatus.ERROR, "No result configured.");
        public RuntimeException activationException = null;

        @Override
        public boolean isAppActive() {
            return false;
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
            return ProcessingResult.success(LogStatus.INFO, "Deactivation recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> requestActivation() {
            this.activationCalled = true;

            if (this.activationException != null)
                throw this.activationException;

            return this.activationResult;
        }
    }
}
