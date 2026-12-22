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
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;

public class EditEnvironmentVariableCommandTest {

    private static final String TEST_VARIABLE_NAME = "TEST_EDIT_ENV_VAR";
    private static final String TEST_VARIABLE_VALUE = "test-edit-env-value";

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
    public void testEditEnvCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ env") instanceof EnvListCommand);
        assertTrue(terminal.fetchCommand("$ env-var") instanceof EnvVarInspectCommand);
        assertTrue(terminal.fetchCommand("$ env-edit") instanceof EditEnvironmentVariableCommand);
        assertNull(terminal.fetchCommand("$ edit-env-var"));
        assertNull(terminal.fetchCommand("$ edit-env"));
    }

    @Test
    public void testProcessingTerminatesOnQuitInput() {
        installScannerInput("quit\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EditEnvironmentVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Environment variable editor"));
        assertTrue(output.contains("Enter the environment variable name:"));
        assertTrue(output.contains("Terminated."));
    }

    @Test
    public void testProcessingReportsMissingEnvironmentVariable() {
        installTestEnvironment();
        installScannerInput("NO_SUCH_ENV_VARIABLE_XYZ\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EditEnvironmentVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Environment variable [NO_SUCH_ENV_VARIABLE_XYZ] does not exist."));
    }

    @Test
    public void testProcessingUpdatesEnvironmentVariable() {
        installTestEnvironment();
        installScannerInput(TEST_VARIABLE_NAME + "\nupdated-test-value\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EditEnvironmentVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Current value:"));
        assertTrue(output.contains(TEST_VARIABLE_VALUE));
        assertTrue(output.contains("Environment variable [" + TEST_VARIABLE_NAME + "] was updated."));
        assertTrue(output.contains("Use [$ rb-modules] to rebuild modules."));
        assertTrue(output.contains("=== Environment variable"));
        assertTrue(output.contains("SENSITIVE"));
        assertTrue(output.contains("updated-test-value"));
        assertEquals("updated-test-value", ModuleManager.getEnvironment().get(TEST_VARIABLE_NAME));
    }

    @Test
    public void testProcessingHandlesMissingScanner() {
        ModuleManager.setScanner(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EditEnvironmentVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command prints its intro and aborts through the error result
        // instead of throwing or hanging
        assertTrue(output.contains("Environment variable editor"));
    }

    @Test
    public void testProcessingWithNameAndValueArgumentsUpdatesDirectly() {
        installTestEnvironment();
        // no scanner input installed: both supplied args must bypass the
        // interactive prompt loop entirely
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        arguments.put("value", "arg-supplied-edit-value");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-env-edit-args",
            "env-edit",
            arguments,
            true,
            "$ env-edit " + TEST_VARIABLE_NAME + " arg-supplied-edit-value"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EditEnvironmentVariableCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("Environment variable [" + TEST_VARIABLE_NAME + "] was updated."));
        assertFalse(output.contains("Enter the environment variable name:"));
        assertFalse(output.contains("Enter the new environment variable value:"));
        assertEquals("arg-supplied-edit-value",
            ModuleManager.getEnvironment().get(TEST_VARIABLE_NAME));
    }

    @Test
    public void testProcessingWithNameArgumentOnlyPromptsForValue() {
        installTestEnvironment();
        installScannerInput("prompted-edit-value\n");

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-env-edit-name-only",
            "env-edit",
            arguments,
            true,
            "$ env-edit " + TEST_VARIABLE_NAME
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EditEnvironmentVariableCommand().processing(invocation);
            }
        });

        // the name prompt is skipped but the missing value is still asked
        assertFalse(output.contains("Enter the environment variable name:"));
        assertTrue(output.contains("Enter the new environment variable value:"));
        assertTrue(output.contains("Environment variable [" + TEST_VARIABLE_NAME + "] was updated."));
        assertEquals("prompted-edit-value",
            ModuleManager.getEnvironment().get(TEST_VARIABLE_NAME));
    }

    @Test
    public void testCommandContractDeclaresInteractiveDocsAndSensitiveValueArg() {
        EditEnvironmentVariableCommand command = new EditEnvironmentVariableCommand();

        // env-edit keeps the interactive prompt fallback for missing args
        assertTrue(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules & secrets management", docs.fetchGroup());
        assertEquals("edits a runtime environment variable value.", docs.fetchShortDescription());

        assertEquals(2, docs.fetchArgs().size());

        TerminalCommandArgSpec nameArg = docs.fetchArgs().get(0);
        assertEquals("name", nameArg.fetchName());
        assertTrue(nameArg.fetchPositional());
        assertFalse(nameArg.fetchRequired());
        assertFalse(nameArg.fetchSensitive());

        TerminalCommandArgSpec valueArg = docs.fetchArgs().get(1);
        assertEquals("value", valueArg.fetchName());
        assertTrue(valueArg.fetchPositional());
        assertFalse(valueArg.fetchRequired());
        // cmd-04-owned masking contract: the value arg MUST be declared
        // sensitive so approval rendering, --help examples,
        // --change-args echoes and session maskedSegment all mask it
        assertTrue(valueArg.fetchSensitive());
        // the declared example must never show a real secret value
        assertEquals("***", valueArg.fetchExample());
    }
}
