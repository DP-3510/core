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
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.zeta_app.commands.FakeZetaAppCommand;

// hermetic coverage of "$ mod-list" (ModuleListCommand): the loaded
// core-modules summary lists typed built-ins AND keyed additional
// modules with colored status markers, plus the registered builder
// keys. The registry snapshot is the honest source — an absent
// registry reports empty, never fabricates rows.
public class ModuleListCommandTest {

    private static final String TEST_ADDITIONAL_MODULE_KEY =
        "test-mod-list-additional";
    private static final String TEST_FOREIGN_MODULE_KEY =
        "test-mod-list-foreign-layer";
    private static final String TEST_UNRESOLVABLE_MODULE_KEY =
        "test-mod-list-unresolvable";

    private ProcessingResult<Boolean> lastResult;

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

    private String runCommand() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new ModuleListCommand()
                    .processing(TerminalCommandInvocation.EMPTY);
            }
        });

        return output;
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        ModuleListCommand command = new ModuleListCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Lists every loaded core module with its kind and status.",
            command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsSummaryAndColoredTables() {
        String output = runCommand();

        assertNotNull(this.lastResult);
        assertTrue(this.lastResult.getSuccess());
        assertEquals(Boolean.TRUE, this.lastResult.getData());

        // summary section + both tables (titles carry the command's
        // layer style since s09 — assert the styled header form)
        String commandLayer =
            LayerOutput.resolveCommand(new ModuleListCommand());
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Core modules")));
        assertTrue(output.contains("MODULE_REGISTRY_ENTRIES"));
        assertTrue(output.contains("TYPED_MODULES"));
        assertTrue(output.contains("KEYED_MODULES"));
        assertTrue(output.contains("FIXED_ROOT_MODULES"));
        assertTrue(output.contains("REGISTERED_BUILDERS"));
        assertTrue(output.contains("Loaded modules"));
        assertTrue(output.contains("Module builders"));

        // colored status markers (ANSI-wrapped [ACTIVE] on every
        // loaded-module row; [LOADED] marks builder rows and only
        // appears when the builder registry is non-empty)
        assertTrue(output.contains("[ACTIVE]"));
        // ANSI color escapes are present — the markers are styled
        assertTrue(output.contains("\u001B[32m"));

        // seeded typed built-ins appear (the registry seeds
        // DebuggingModule et al.)
        assertTrue(output.contains("DebuggingModule"));
        assertTrue(output.contains("typed"));
    }

    @Test
    public void testProcessingListsKeyedAdditionalModule() {
        ModuleManager.addAdditionalModule(TEST_ADDITIONAL_MODULE_KEY,
            "test-module-value");

        String output = runCommand();

        assertNotNull(this.lastResult);
        assertTrue(this.lastResult.getSuccess());
        assertTrue(output.contains(TEST_ADDITIONAL_MODULE_KEY));
        assertTrue(output.contains("keyed"));
    }

    @Test
    public void testProcessingListsSeededTypedModule() {
        // the seeded registry always carries a DebuggingModule typed
        // entry — a built-in module row must appear with its kind
        assertNotNull(ModuleManager.getModule(DebuggingModule.class));

        String output = runCommand();

        assertTrue(this.lastResult.getSuccess());
        assertTrue(output.contains("DebuggingModule"));
    }

    // ==================== layer-colored output (s09) ====================

    @Test
    public void testSectionAndTableTitlesCarryCommandLayerStyle() {
        String output = runCommand();

        assertTrue(this.lastResult.getSuccess());

        // every title resolves through LayerOutput.resolveCommand(this)
        // — the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so the
        // assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer =
            LayerOutput.resolveCommand(new ModuleListCommand());
        assertEquals("core", commandLayer);

        assertTrue(output.contains(LayerOutput.applyStyle(commandLayer, "Core modules")));
        assertTrue(output.contains(LayerOutput.applyStyle(commandLayer, "Loaded modules")));
        assertTrue(output.contains(LayerOutput.applyStyle(commandLayer, "Module builders")));
    }

    @Test
    public void testLoadedModuleRowsCarryOwnerPackageLayerStyles() {
        // a core-typed built-in resolves "core"; a keyed module whose
        // value lives in a foreign dp3510 package resolves its own
        // kebab layer id; a non-dp3510 value resolves "app" -> unclaimed
        ModuleManager.addAdditionalModule(TEST_FOREIGN_MODULE_KEY,
            new FakeZetaAppCommand());
        ModuleManager.addAdditionalModule(TEST_UNRESOLVABLE_MODULE_KEY,
            "plain-string-value");

        String output = runCommand();

        assertTrue(this.lastResult.getSuccess());

        // core row: the TYPE cell carries the core style on the
        // simple class name (the MODULE cell carries the styled FQN)
        assertTrue(output.contains(
            LayerOutput.applyStyle("core", "DebuggingModule")));

        // foreign-package row: every identity cell resolves "zeta-app"
        // (io.github.dp3510.zeta_app.* -> kebab id) — MODULE key cell
        // and TYPE simple-name cell are both styled
        assertTrue(output.contains(
            LayerOutput.applyStyle("zeta-app", TEST_FOREIGN_MODULE_KEY)));
        assertTrue(output.contains(
            LayerOutput.applyStyle("zeta-app", "FakeZetaAppCommand")));

        // unresolvable row: java.lang.String -> "app" -> unclaimed style
        assertTrue(output.contains(
            LayerOutput.applyStyle("app", TEST_UNRESOLVABLE_MODULE_KEY)));

        // distinct layer ids resolve distinct styles (when styling is
        // enabled — palette collisions are possible but not for these ids)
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

        String output = runCommand();

        assertTrue(this.lastResult.getSuccess());

        // OutputStatus.ACTIVE is green ([32m) — the STATUS semantic is
        // untouched by the layer styling on the identity cells
        assertTrue(output.contains("\u001B[32m[ACTIVE]"));
        // the foreign row's identity cells carry the zeta-app style —
        // NOT the status green, NOT double-wrapped on the STATUS cell
        assertTrue(output.contains(
            LayerOutput.applyStyle("zeta-app", TEST_FOREIGN_MODULE_KEY)));
    }
}
