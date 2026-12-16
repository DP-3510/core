package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;

public class EnvVarInspectCommandTest {

    private static final String TEST_VARIABLE_NAME = "TEST_INSPECT_CMD_VAR";
    private static final String TEST_VARIABLE_VALUE = "inspect-cmd-value";

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();
    private final Scanner originalScanner = ModuleManager.getScanner();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setEnvironment(this.originalEnvironment);
        ModuleManager.setScanner(this.originalScanner);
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

    private void installScannerInput(
        String input
    ) {
        ModuleManager.setScanner(new Scanner(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))));
    }

    private void installTestEnvironment() {
        Map<String, String> environmentValues = new HashMap<>();
        environmentValues.put(TEST_VARIABLE_NAME, TEST_VARIABLE_VALUE);
        ModuleManager.setEnvironment(EnvironmentModule.of(environmentValues));
    }

    // TESTS
    @Test
    public void testInspectEnvVarCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ env-var") instanceof EnvVarInspectCommand);
    }

    @Test
    public void testProcessingTerminatesOnQuitInput() {
        installScannerInput("quit\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvVarInspectCommand().processing();
            }
        });

        assertTrue(output.contains("Environment variable inspector"));
        assertTrue(output.contains("Enter the environment variable name:"));
        assertTrue(output.contains("Terminated."));
    }

    @Test
    public void testProcessingPrintsVariableDetail() {
        installTestEnvironment();
        installScannerInput(TEST_VARIABLE_NAME + "\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvVarInspectCommand().processing();
            }
        });

        assertTrue(output.contains("=== Environment variable"));
        assertTrue(output.contains(TEST_VARIABLE_NAME));
        assertTrue(output.contains(TEST_VARIABLE_VALUE));
        assertTrue(output.contains("SENSITIVE"));
    }

    @Test
    public void testProcessingReportsMissingVariable() {
        installTestEnvironment();
        installScannerInput("NO_SUCH_INSPECT_CMD_VAR_XYZ\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvVarInspectCommand().processing();
            }
        });

        assertTrue(output.contains("MISSING"));
    }

    @Test
    public void testProcessingHandlesMissingScanner() {
        ModuleManager.setScanner(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvVarInspectCommand().processing();
            }
        });

        // the command prints its intro and aborts through the error result
        // instead of throwing or hanging
        assertTrue(output.contains("Environment variable inspector"));
    }
}
