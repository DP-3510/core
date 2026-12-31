package io.github.dp3510.core.terminal.available_commands.status;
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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class VariablesStatsCommandTest {

    private final VariablesConfigurationsModule originalVariablesConfigurations =
        ModuleManager.getModule(VariablesConfigurationsModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(VariablesConfigurationsModule.class, this.originalVariablesConfigurations);
    }

    // SUPPORT
    private <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);
        ModuleManager.addModule(type, module);
    }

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

    private void uninstallStatsModules() {
        ModuleManager.removeModule(VariablesConfigurationsModule.class);
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresStatusDocs() {
        VariablesStatsCommand command = new VariablesStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Prints every effective VARIABLES_* configuration value.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveVariablesKnob() {
        uninstallStatsModules();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the section prints even with the module absent — the
        // absent-module-defaults pattern falls back to hardcoded values
        assertTrue(output.contains("Variables configuration"));
        assertTrue(output.contains("[INACTIVE]"));

        // all VARIABLES_* knobs owned by VariablesConfigurationsModule
        assertTrue(output.contains("VARIABLES_CONFIGURATIONS_MODULE"));
        assertTrue(output.contains("VARIABLES_CONFIGURATIONS_ARE_SET"));
        assertTrue(output.contains("VARIABLES_MAX_FILE_PARSERS"));
        assertTrue(output.contains("VARIABLES_MAX_DOTCONF_SPECS"));
        assertTrue(output.contains("VARIABLES_MAX_SCAN_DEPTH"));
        assertTrue(output.contains("VARIABLES_PRECEDENCE_ORDER"));
        assertTrue(output.contains("args,file,env"));

        // absent-module defaults reproduce the legacy constants
        assertTrue(output.contains("32"));
        assertTrue(output.contains("8"));
        assertTrue(output.contains("2"));
    }

    @Test
    public void testProcessingReportsActiveModuleAndConfiguredValues() {
        uninstallStatsModules();
        installModule(VariablesConfigurationsModule.class,
            new VariablesConfigurationsModule(64, 16, 4, "file,args,env"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the latched module reports ACTIVE and its configured values
        // win over the absent-module defaults
        assertTrue(output.contains("[ACTIVE]"));
        assertTrue(output.contains("64"));
        assertTrue(output.contains("16"));
        assertTrue(output.contains("4"));
        assertTrue(output.contains("file,args,env"));
    }
}
