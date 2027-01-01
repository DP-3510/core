package io.github.dp3510.core.terminal.tools;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// s07 (layer-colored-output): every hand-rolled "=== name ===" header in
// CommandDocsFormatterModule now renders through Output.formatSectionHeader
// — the shared decorated-title path — styled by the DOCUMENTED command's
// resolved layer id (declared fetchCommandLayer() wins, else generic
// package inference via LayerOutput.resolveCommand). An unresolvable
// command/terminal yields the null-layerId plain-title opt-out.
public class CommandDocsFormatterModuleTest {

    private final CommandDocsFormatterModule formatter = new CommandDocsFormatterModule();
    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();
    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @BeforeEach
    public void installDeterministicStyling() {
        // pin the styling trio so the assertions never depend on leaked
        // module state — same fixture shape OutputTest uses
        installStylingModule(stylingModule(true, "core=cyan", "gray"));
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);

        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    // SUPPORT
    private static TerminalConfigurationsModule stylingModule(
        boolean stylingEnabled,
        String layerStyles,
        String unclaimedStyle
    ) {
        return new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            stylingEnabled, layerStyles, unclaimedStyle);
    }

    private static void installStylingModule(
        TerminalConfigurationsModule module
    ) {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class, module);
    }

    // a command living in this test package resolves to "core" by
    // generic package inference — the same rule $ help grouping uses
    private static LxCommandInt coreCommand() {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
            }
        };
    }

    // declared-layer variant: fetchCommandLayer() must win over the
    // package-inferred "core" for docs styling (api-contract §1)
    private static LxCommandInt declaredLayerCommand(
        String layerId
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
            }

            @Override
            public String fetchCommandLayer() {
                return layerId;
            }
        };
    }

    private static TerminalCommandDocs sampleDocs() {
        ArrayList<TerminalCommandArgSpec> args = new ArrayList<>();
        args.add(new TerminalCommandArgSpec(
            "target", null, false, false, false,
            "the target operand.", "example-target"));

        ArrayList<String> examples = new ArrayList<>();
        examples.add("$ sample-cmd target");

        ArrayList<String> notes = new ArrayList<>();
        notes.add("a sample note.");

        return TerminalCommandDocs.of(
            "Main", "does a sample thing.", null, args, examples, notes);
    }

    private static TerminalCommandDocs noArgsDocs() {
        return TerminalCommandDocs.of(
            "Main", "does a sample thing.", null, null, null, null);
    }

    // TESTS
    @Test
    public void testCommandDocsHeadersAreStyledByDocumentedCommandLayer() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);
        terminal.placeCommand("$ sample-cmd", coreCommand());

        String rendered = this.formatter.formatCommandDocs("sample-cmd", sampleDocs());

        // every section header goes through formatSectionHeader with the
        // documented command's resolved layer ("core" -> cyan via the
        // pinned "core=cyan" CSV)
        String coreSgr = LayerOutput.fetchStyleSgr("core");
        assertFalse(coreSgr.isEmpty(), "core layer resolved no style.");

        assertTrue(rendered.contains(coreSgr + "sample-cmd" + AnsiText.RESET),
            "The command-name header is not styled by the documented command's layer.");
        assertTrue(rendered.contains(coreSgr + "Arguments" + AnsiText.RESET),
            "The Arguments table title is not layer-styled.");
        assertTrue(rendered.contains(coreSgr + "Examples" + AnsiText.RESET),
            "The Examples section header is not layer-styled.");
        assertTrue(rendered.contains(coreSgr + "Notes" + AnsiText.RESET),
            "The Notes section header is not layer-styled.");

        // body content is untouched — only the titles are decorated
        assertTrue(rendered.contains("Usage: $ sample-cmd"));
        assertTrue(rendered.contains("does a sample thing."));
        assertTrue(rendered.contains("- $ sample-cmd target"));
        assertTrue(rendered.contains("- a sample note."));
    }

    @Test
    public void testDeclaredCommandLayerWinsDocsStyling() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);
        terminal.placeCommand("$ declared-cmd", declaredLayerCommand("zeta-app"));

        String rendered = this.formatter.formatCommandDocs("declared-cmd", sampleDocs());

        // the declared id (not the package-inferred "core") owns the
        // style — auto-palette for an unconfigured non-special id
        String zetaSgr = LayerOutput.fetchStyleSgr("zeta-app");
        assertFalse(zetaSgr.isEmpty(), "zeta-app layer resolved no style.");
        assertTrue(rendered.contains(zetaSgr + "declared-cmd" + AnsiText.RESET),
            "A declared fetchCommandLayer() must win docs styling over package inference.");
        assertFalse(rendered.contains(LayerOutput.fetchStyleSgr("core") + "declared-cmd"),
            "The package-inferred core style must not leak onto a declared layer.");
    }

    @Test
    public void testUnregisteredCommandRendersPlainHeaders() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        String rendered = this.formatter.formatCommandDocs("ghost-cmd", sampleDocs());

        // no registry entry -> no honest layer -> the null-layerId
        // plain-title opt-out: zero SGR bytes anywhere in the render
        assertFalse(rendered.contains("\u001B"),
            "An unresolvable command must render plain docs, got: " + rendered);
        assertTrue(rendered.contains("=== ghost-cmd ==="));
        assertTrue(rendered.contains("=== Arguments ==="));
        assertTrue(rendered.contains("=== Examples ==="));
        assertTrue(rendered.contains("=== Notes ==="));
    }

    @Test
    public void testNullDocsAndAbsentTerminalRenderPlain() {
        // no terminal latched at all -> layer unresolvable -> plain
        String noDocs = this.formatter.formatCommandDocs("ghost-cmd", null);
        assertTrue(noDocs.contains("No documentation is declared for command [ghost-cmd]."));
        assertFalse(noDocs.contains("\u001B"));

        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        String nullDocs = this.formatter.formatCommandDocs("ghost-cmd", null);
        assertTrue(nullDocs.contains("No documentation is declared for command [ghost-cmd]."));
        assertFalse(nullDocs.contains("\u001B"));
    }

    @Test
    public void testArgsSummaryStyledByCommandLayerAndPlainFallback() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);
        terminal.placeCommand("$ sample-cmd", coreCommand());

        String styled = this.formatter.formatArgsSummary("sample-cmd", sampleDocs());
        String coreSgr = LayerOutput.fetchStyleSgr("core");
        assertTrue(styled.contains(coreSgr + "sample-cmd" + AnsiText.RESET),
            "The args-summary header is not styled by the documented command's layer.");
        assertTrue(styled.contains(coreSgr + "Arguments" + AnsiText.RESET),
            "The args-summary Arguments table title is not layer-styled.");
        assertFalse(styled.contains("Examples"),
            "The compact summary must not render the Examples section.");

        // unregistered name -> plain fallback, same as formatCommandDocs
        String plain = this.formatter.formatArgsSummary("ghost-cmd", noArgsDocs());
        assertTrue(plain.contains("This command declares no arguments."));
        assertFalse(plain.contains("\u001B"));
    }

    @Test
    public void testStylingDisabledRendersPlainStyledCommandDocs() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);
        terminal.placeCommand("$ sample-cmd", coreCommand());

        installStylingModule(stylingModule(false, "core=cyan", "gray"));

        String rendered = this.formatter.formatCommandDocs("sample-cmd", sampleDocs());
        assertFalse(rendered.contains("\u001B"),
            "TERMINAL_OUTPUT_STYLING_ENABLED=false must render plain docs.");
        assertTrue(rendered.contains("=== sample-cmd ==="));
        assertTrue(rendered.contains("=== Arguments ==="));
    }
}
