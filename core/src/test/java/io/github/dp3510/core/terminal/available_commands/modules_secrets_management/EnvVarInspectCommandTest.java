package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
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
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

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
                new EnvVarInspectCommand().processing(TerminalCommandInvocation.EMPTY);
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
                new EnvVarInspectCommand().processing(TerminalCommandInvocation.EMPTY);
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
                new EnvVarInspectCommand().processing(TerminalCommandInvocation.EMPTY);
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
                new EnvVarInspectCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command prints its intro and aborts through the error result
        // instead of throwing or hanging
        assertTrue(output.contains("Environment variable inspector"));
    }

    @Test
    public void testProcessingWithNameArgumentInspectsDirectly() {
        installTestEnvironment();
        // no scanner input installed: the supplied name arg must bypass
        // the interactive prompt loop entirely
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-env-var-arg",
            "env-var",
            arguments,
            true,
            "$ env-var " + TEST_VARIABLE_NAME
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvVarInspectCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("=== Environment variable"));
        assertTrue(output.contains(TEST_VARIABLE_NAME));
        assertTrue(output.contains(TEST_VARIABLE_VALUE));
        // the arg-driven path does not print the interactive intro/prompt
        assertFalse(output.contains("Enter the environment variable name:"));
    }

    @Test
    public void testProcessingWithNameArgumentReportsMissingVariable() {
        installTestEnvironment();
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", "NO_SUCH_INSPECT_CMD_VAR_XYZ");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-env-var-arg-missing",
            "env-var",
            arguments,
            true,
            "$ env-var NO_SUCH_INSPECT_CMD_VAR_XYZ"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvVarInspectCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("MISSING"));
        assertFalse(output.contains("Enter the environment variable name:"));
    }

    @Test
    public void testCommandContractDeclaresInteractiveDocsAndNameArg() {
        EnvVarInspectCommand command = new EnvVarInspectCommand();

        // env-var keeps the interactive prompt fallback for bare invocations
        assertTrue(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules & secrets management", docs.fetchGroup());
        assertEquals("inspects one environment variable in detail.", docs.fetchShortDescription());

        assertEquals(1, docs.fetchArgs().size());
        TerminalCommandArgSpec nameArg = docs.fetchArgs().get(0);
        assertEquals("name", nameArg.fetchName());
        assertTrue(nameArg.fetchPositional());
        assertFalse(nameArg.fetchRequired());
        assertFalse(nameArg.fetchSensitive());
    }
}
