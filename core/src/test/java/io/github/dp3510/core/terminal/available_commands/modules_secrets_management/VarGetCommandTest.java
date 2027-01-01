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
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class VarGetCommandTest {

    private static final String TEST_VARIABLE_NAME = "TEST_INSPECT_CMD_VAR";
    private static final String TEST_VARIABLE_VALUE = "inspect-cmd-value";

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();
    private final Scanner originalScanner = ModuleManager.getScanner();

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVariables(this.originalVariables);
        ModuleManager.setScanner(this.originalScanner);
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class,
                this.originalTerminalConfigurations);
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

    private void installTestVariables() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put(TEST_VARIABLE_NAME, TEST_VARIABLE_VALUE);
        ModuleManager.setVariables(VariablesModule.of(variablesValues));
    }

    // pins TERMINAL_OUTPUT_STYLING_ENABLED=false so the plain
    // "=== Variable ===" header assertion stays deterministic —
    // layer styling itself is covered by the dedicated s08 test
    private void installPlainOutputStyling() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
    }

    // TESTS
    @Test
    public void testInspectVarCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ var-get") instanceof VarGetCommand);
    }

    @Test
    public void testProcessingTerminatesOnQuitInput() {
        installScannerInput("quit\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarGetCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Variable inspector"));
        assertTrue(output.contains("Enter the variable name:"));
        assertTrue(output.contains("Terminated."));
    }

    @Test
    public void testProcessingPrintsVariableDetail() {
        installPlainOutputStyling();
        installTestVariables();
        installScannerInput(TEST_VARIABLE_NAME + "\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarGetCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Variable"));
        assertTrue(output.contains(TEST_VARIABLE_NAME));
        assertTrue(output.contains(TEST_VARIABLE_VALUE));
        assertTrue(output.contains("SENSITIVE"));
    }

    @Test
    public void testProcessingReportsMissingVariable() {
        installTestVariables();
        installScannerInput("NO_SUCH_INSPECT_CMD_VAR_XYZ\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarGetCommand().processing(TerminalCommandInvocation.EMPTY);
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
                new VarGetCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command prints its intro and aborts through the error result
        // instead of throwing or hanging
        assertTrue(output.contains("Variable inspector"));
    }

    @Test
    public void testProcessingWithNameArgumentInspectsDirectly() {
        installPlainOutputStyling();
        installTestVariables();
        // no scanner input installed: the supplied name arg must bypass
        // the interactive prompt loop entirely
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-arg",
            "var",
            arguments,
            true,
            "$ var-get " + TEST_VARIABLE_NAME
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarGetCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("=== Variable"));
        assertTrue(output.contains(TEST_VARIABLE_NAME));
        assertTrue(output.contains(TEST_VARIABLE_VALUE));
        // the arg-driven path does not print the interactive intro/prompt
        assertFalse(output.contains("Enter the variable name:"));
    }

    @Test
    public void testProcessingWithNameArgumentReportsMissingVariable() {
        installTestVariables();
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", "NO_SUCH_INSPECT_CMD_VAR_XYZ");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-arg-missing",
            "var",
            arguments,
            true,
            "$ var-get NO_SUCH_INSPECT_CMD_VAR_XYZ"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarGetCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("MISSING"));
        assertFalse(output.contains("Enter the variable name:"));
    }

    // layer-colored-output s08: the detail section is printed by
    // VariableInspectorTool, which resolves its OWN package layer
    // ("core" -> cyan under the default style map) — the styled title
    // must appear on both the arg-driven and prompt-driven paths
    @Test
    public void testDetailSectionTitleCarriesCoreLayerStyle() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());
        installTestVariables();
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-arg-layer",
            "var",
            arguments,
            true,
            "$ var-get " + TEST_VARIABLE_NAME
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarGetCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("\u001B[36mVariable"), output);
        assertTrue(output.contains(TEST_VARIABLE_VALUE), output);
    }

    @Test
    public void testCommandContractDeclaresInteractiveDocsAndNameArg() {
        VarGetCommand command = new VarGetCommand();

        // var keeps the interactive prompt fallback for bare invocations
        assertTrue(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Variables & configuration", docs.fetchGroup());
        assertEquals("inspects one variable in detail.", docs.fetchShortDescription());

        assertEquals(1, docs.fetchArgs().size());
        TerminalCommandArgSpec nameArg = docs.fetchArgs().get(0);
        assertEquals("name", nameArg.fetchName());
        assertTrue(nameArg.fetchPositional());
        assertFalse(nameArg.fetchRequired());
        assertFalse(nameArg.fetchSensitive());
    }
}
