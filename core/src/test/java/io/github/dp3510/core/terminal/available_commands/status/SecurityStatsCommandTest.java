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
import io.github.dp3510.core.modules.SecurityModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class SecurityStatsCommandTest {

    private final SecurityModule originalSecurityModule =
        ModuleManager.getModule(SecurityModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(SecurityModule.class, this.originalSecurityModule);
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

    private void uninstallStatsModule() {
        ModuleManager.removeModule(SecurityModule.class);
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

    // TESTS
    @Test
    public void testCommandContractDeclaresStatusDocs() {
        SecurityStatsCommand command = new SecurityStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Prints every effective SECURITY_* configuration value.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveSecurityKnobWithAbsentModule() {
        uninstallStatsModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new SecurityStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the section prints even with the module absent — the
        // absent-module-defaults pattern falls back to hardcoded values
        assertTrue(output.contains("Security"));
        assertTrue(output.contains("[INACTIVE]"));

        // all SECURITY_* knobs owned by SecurityModule
        assertTrue(output.contains("SECURITY_MODULE"));
        assertTrue(output.contains("SECURITY_MODULE_ARE_SET"));
        assertTrue(output.contains("SECURITY_TOKEN_SECRET_LENGTH_CHARS"));
        assertTrue(output.contains("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS"));

        // every knob row prints; the two secret/token-named knobs have
        // their VALUES redacted by Output.isSensitiveName — only the row
        // keys and the non-sensitive ARE_SET flag are visible
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("32"));
        assertFalse(output.contains("16"));
    }

    @Test
    public void testProcessingPrintsInstalledModuleValues() {
        uninstallStatsModule();
        ModuleManager.addModule(SecurityModule.class, new SecurityModule(48, 7));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new SecurityStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        assertTrue(output.contains("[ACTIVE]"));
        // the env-resolved (ARE_SET) module reports true; the secret/token
        // knob values stay redacted even for an installed module
        assertTrue(output.contains("true"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("48"));
        assertFalse(output.contains("7"));
    }
}
