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
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.zeta_app.commands.FakeZetaAppCommand;

public class AdditionalModulesStatsCommandTest {

    private static final String TEST_ADDITIONAL_MODULE_KEY = "test-additional-modules-stats";
    private static final String TEST_FOREIGN_MODULE_KEY = "test-additional-modules-foreign";
    private static final String TEST_UNRESOLVABLE_MODULE_KEY = "test-additional-modules-plain";

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_MODULE_KEY);
        ModuleManager.removeAdditionalModule(TEST_FOREIGN_MODULE_KEY);
        ModuleManager.removeAdditionalModule(TEST_UNRESOLVABLE_MODULE_KEY);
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

    // TESTS
    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        AdditionalModulesStatsCommand command = new AdditionalModulesStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("shows all keys in the additional modules map.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testModulesStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ mod-stats") instanceof AdditionalModulesStatsCommand);
        assertNull(terminal.fetchCommand("$ add-modules-stats"));
    }

    @Test
    public void testProcessingPrintsAdditionalModulesSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // section title carries the command layer style since s09
        assertTrue(output.contains("=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new AdditionalModulesStatsCommand()),
            "Additional modules")));
        assertTrue(output.contains("TOTAL_ELEMENTS"));
        assertTrue(output.contains("TOTAL_TYPED_ELEMENTS"));
        assertTrue(output.contains("Additional module keys"));
        assertTrue(output.contains("Typed module classes"));
    }

    @Test
    public void testProcessingListsRegisteredAdditionalModule() {
        ModuleManager.addAdditionalModule(TEST_ADDITIONAL_MODULE_KEY, "test-module-value");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new AdditionalModulesStatsCommand()),
            "Additional modules")));
        assertTrue(output.contains(TEST_ADDITIONAL_MODULE_KEY));
    }

    // ==================== layer-colored output (s09) ====================

    @Test
    public void testSectionAndTableTitlesCarryCommandLayerStyle() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand()
                    .processing(TerminalCommandInvocation.EMPTY);
            }
        });

        String commandLayer =
            LayerOutput.resolveCommand(new AdditionalModulesStatsCommand());
        assertEquals("core", commandLayer);

        // section title + both table titles go through the layer
        // overloads — applyStyle computes the effective SGR so the
        // assertions stay honest under any TERMINAL_OUTPUT_* config
        assertTrue(output.contains(
            LayerOutput.applyStyle(commandLayer, "Additional modules")));
        assertTrue(output.contains(
            LayerOutput.applyStyle(commandLayer, "Additional module keys")));
        assertTrue(output.contains(
            LayerOutput.applyStyle(commandLayer, "Typed module classes")));
    }

    @Test
    public void testModuleRowsCarryPackageDerivedLayerStyles() {
        // keyed rows resolve the stored INSTANCE's class package:
        // FakeZetaAppCommand -> "zeta-app"; a plain String -> "app"
        // -> unclaimed. Typed rows resolve the Class package: the
        // seeded DebuggingModule -> "core".
        ModuleManager.addAdditionalModule(TEST_FOREIGN_MODULE_KEY,
            new FakeZetaAppCommand());
        ModuleManager.addAdditionalModule(TEST_UNRESOLVABLE_MODULE_KEY,
            "plain-string-value");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand()
                    .processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // NAME cells are the styled row identities; the FQN of a typed
        // core module carries the core style
        assertTrue(output.contains(
            LayerOutput.applyStyle("zeta-app", TEST_FOREIGN_MODULE_KEY)));
        assertTrue(output.contains(
            LayerOutput.applyStyle("app", TEST_UNRESOLVABLE_MODULE_KEY)));
        assertTrue(output.contains(
            LayerOutput.applyStyle("core", DebuggingModule.class.getName())));

        // distinct layer ids resolve distinct styles when enabled
        if (LayerOutput.isStylingEnabled()) {
            assertNotEquals(LayerOutput.fetchStyleSgr("core"),
                LayerOutput.fetchStyleSgr("zeta-app"));
            assertNotEquals(LayerOutput.fetchStyleSgr("core"),
                LayerOutput.fetchStyleSgr("app"));
        }
    }

    @Test
    public void testStatusCellKeepsOutputStatusColorSeparateFromLayerStyle() {
        ModuleManager.addAdditionalModule(TEST_FOREIGN_MODULE_KEY,
            new FakeZetaAppCommand());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand()
                    .processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // OutputStatus.LOADED is green ([32m) — the STATUS semantic is
        // untouched; the layer style lives on the NAME cell only
        assertTrue(output.contains("\u001B[32m[LOADED]"));
        assertTrue(output.contains(
            LayerOutput.applyStyle("zeta-app", TEST_FOREIGN_MODULE_KEY)));
    }
}
