package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.LayerDescriptorRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// fixtures in foreign packages resolve to non-core layers
import io.github.dp3510.infra_plane_integration_sdk.commands.FakeInfraSdkCommand;
import io.github.dp3510.zeta_app.commands.FakeZetaAppCommand;

public class HelpCommandTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @BeforeEach
    public void latchLayerDescriptorRegistry() {
        // mirror the production bootstrap seed (CoreStarterModule.
        // seedLayerDescriptorRegistry — package-private, so the test
        // latches the same {core,"CORE","cyan"} descriptor directly):
        // $ help display names and ordering read the latched
        // LayerDescriptorRegistry. Resolve-first, never re-latch — a
        // fresh registry per test keeps the registration-order tests
        // deterministic.
        if (ModuleManager.existAdditionalModules(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY);

        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();
        registry.register(new LayerDescriptorRegistry.Descriptor("core", "CORE", "cyan"));
        ModuleManager.addAdditionalModule(
            LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY, registry);
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);

        // the keyed "layer-output" registry is test-local state too
        if (ModuleManager.existAdditionalModules(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY);
    }

    // SUPPORT
    // s07: per-layer table titles are now layer-STYLED through the
    // Output layer overloads — the grouping/display assertions below
    // verify the PLAIN text, so the capture strips SGR sequences; the
    // styled-title test uses captureListingOutputRaw for the bytes
    private String captureListingOutput(
        TerminalCommandInvocation invocation
    ) {
        return stripAnsi(captureListingOutputRaw(invocation));
    }

    private String captureListingOutputRaw(
        TerminalCommandInvocation invocation
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            new HelpCommand().processing(invocation);
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private static String stripAnsi(
        String text
    ) {
        return text == null ? null : text.replaceAll("\\u001B\\[[0-9;]*m", "");
    }

    private TerminalCommandInvocation invocationWithArgs(
        Map<String, String> arguments
    ) {
        return new TerminalCommandInvocation(
            "test-invocation",
            "help",
            arguments,
            true,
            "$ help"
        );
    }

    private static LxCommandInt fakeCommand(
        String group,
        String shortDescription
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
            }

            @Override
            public TerminalCommandDocs fetchCommandDocs() {
                return TerminalCommandDocs.of(
                    group,
                    shortDescription,
                    null, null, null, null);
            }
        };
    }

    // a command whose class package resolves to a non-core layer but
    // whose DECLARED fetchCommandLayer() must win for $ help grouping —
    // the same declared-id precedence styling uses (api-contract §1/§7)
    private static LxCommandInt declaredLayerCommand(
        String layerId,
        String group,
        String shortDescription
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

            @Override
            public TerminalCommandDocs fetchCommandDocs() {
                return TerminalCommandDocs.of(
                    group,
                    shortDescription,
                    null, null, null, null);
            }
        };
    }

    // TESTS
    @Test
    public void testHelpListsEveryRegisteredCommand() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        // a test-registered upper-layer command must appear automatically
        // (registry-driven listing, spec §4)
        terminal.placeCommand("$ fake-app-command", fakeCommand(
            "Application",
            "fake upper-layer command for the help listing test."));

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        assertNotNull(commandText);
        String[] registeredCommands = {
            "help", "clear", "gc", "start", "stop", "interrupt", "terminate",
            "all-stats", "main-stats", "rtm-stats", "dbg-stats", "ntw-stats",
            "vlt-stats", "cli-stats", "sec-stats", "prf-stats",
            "mod-stats", "log-sessions", "log-audit", "exe-stats", "exe-status",
            "term-stats", "tok-stats", "root-stats", "filelog-stats",
            "res-stats", "var", "var-get", "var-set", "var-sync",
            "rb-tools", "rb-modules", "ld-ntw-sec", "rm-sec",
            "log-retention", "fake-app-command"
        };

        for (int i = 0; i < registeredCommands.length; i++) {
            assertTrue(commandText.contains("[$ " + registeredCommands[i] + "]"),
                "Help text misses command [" + registeredCommands[i] + "].");
        }

        // the CORE layer comes first and its commands are grouped into
        // category tables under "CORE / <category>" headers
        assertTrue(commandText.contains("=== CORE / Main "));
        assertTrue(commandText.contains("=== CORE / Statistics "));
        assertTrue(commandText.contains("=== CORE / Variables & configuration "));
        assertTrue(commandText.contains("=== CORE / Modules "));
        assertTrue(commandText.contains("=== CORE / Secrets "));
        assertTrue(commandText.contains("=== CORE / Logging "));
        assertTrue(commandText.contains("=== CORE / Status "));
        assertTrue(commandText.contains("=== CORE / Application "));
        assertTrue(commandText.contains("fake upper-layer command for the help listing test."));
    }

    @Test
    public void testCoreCategoriesSplitVarsModulesSecretsAndLogging() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        // vars interaction: the unified var-* surface (var/var-get/
        // var-set/var-sync) — file-backed vars use the same commands
        String varsTable = extractSection(commandText, "CORE / Variables & configuration");
        assertNotNull(varsTable);
        for (String name : new String[] {"var", "var-get", "var-set", "var-sync"}) {
            assertTrue(varsTable.contains("[$ " + name + "]"),
                "Variables & configuration table misses [" + name + "].");
        }

        // modules interaction: the rebuild commands
        String modulesTable = extractSection(commandText, "CORE / Modules");
        assertNotNull(modulesTable);
        assertTrue(modulesTable.contains("[$ rb-modules]"));
        assertTrue(modulesTable.contains("[$ rb-tools]"));

        // secrets management
        String secretsTable = extractSection(commandText, "CORE / Secrets");
        assertNotNull(secretsTable);
        assertTrue(secretsTable.contains("[$ ld-ntw-sec]"));
        assertTrue(secretsTable.contains("[$ rm-sec]"));

        // logging commands live under Logging, not Status
        String loggingTable = extractSection(commandText, "CORE / Logging");
        assertNotNull(loggingTable);
        assertTrue(loggingTable.contains("[$ log-sessions]"));
        assertTrue(loggingTable.contains("[$ log-audit]"));
        assertTrue(loggingTable.contains("[$ log-retention]"));

        // vars/config/modules commands must not leak into other tables
        assertFalse(varsTable.contains("[$ rb-modules]"));
        String statusTable = extractSection(commandText, "CORE / Status");
        assertNotNull(statusTable);
        assertTrue(statusTable.contains("[$ exe-status]"));
        assertFalse(statusTable.contains("[$ log-sessions]"));
    }

    @Test
    public void testStatsCommandsAreConsolidatedIntoLayerStatisticsTable() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        // an upper-layer-style stats command whose docs declare a
        // NON-stats group must still land in its layer's Statistics
        // table — the *-stats name rule is universal across layers
        terminal.placeCommand("$ fake-layer-stats", fakeCommand(
            "Application",
            "fake stats command declaring a non-stats group."));

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        String statisticsTable = extractSection(commandText, "CORE / Statistics");
        assertNotNull(statisticsTable, "Help output misses the CORE / Statistics table.");

        // every built-in *-stats command is consolidated here; the layer
        // is the section itself now, so no per-row Layer column exists
        String[] statsCommands = {
            "all-stats", "main-stats", "rtm-stats", "dbg-stats", "ntw-stats",
            "vlt-stats", "cli-stats", "sec-stats", "prf-stats", "mod-stats",
            "exe-stats", "term-stats", "tok-stats", "root-stats",
            "filelog-stats", "res-stats", "fake-layer-stats"
        };

        for (int i = 0; i < statsCommands.length; i++) {
            assertTrue(statisticsTable.contains("[$ " + statsCommands[i] + "]"),
                "Statistics table misses command [" + statsCommands[i] + "].");
        }

        assertFalse(statisticsTable.contains("Layer"),
            "The layer-grouped listing must not carry a per-row Layer column.");

        // the fake command's declared "Application" group must NOT list
        // it a second time — exactly one listing row overall
        int occurrences = 0;
        int index = 0;
        while ((index = commandText.indexOf("[$ fake-layer-stats]", index)) >= 0) {
            occurrences++;
            index += "[$ fake-layer-stats]".length();
        }
        assertEquals(1, occurrences,
            "The stats command must be listed exactly once, inside Statistics.");
    }

    @Test
    public void testLayersAreGroupedInDependencyOrder() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        // fixture commands in foreign packages resolve through GENERIC
        // package inference to their first dp3510 namespace segment —
        // an alphabetically-trailing L2 app layer. Neither layer has a
        // registered descriptor here, so the RAW layer id is the
        // display name (the accepted generic-id fallback, api-contract
        // §7).
        terminal.placeCommand("$ fake-infra-command", new FakeInfraSdkCommand());
        terminal.placeCommand("$ fake-zeta-command", new FakeZetaAppCommand());

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        // CORE section first (descriptor display name "CORE"), then the
        // remaining layers alphabetically — no consumer names are
        // hardcoded, so the raw inferred ids head their own sections
        int coreIndex = commandText.indexOf("=== CORE / ");
        int infraIndex = commandText.indexOf("=== infra-plane-integration-sdk / ");
        int zetaIndex = commandText.indexOf("=== zeta-app / ");

        assertTrue(coreIndex >= 0, "Help output misses the CORE layer section.");
        assertTrue(infraIndex > coreIndex,
            "The infra-plane-integration-sdk layer must be listed after CORE.");
        assertTrue(zetaIndex > infraIndex,
            "Alphabetically-trailing app layers must be listed after earlier layers.");

        // the foreign-layer commands appear under their own layer tables
        String infraTable = extractSection(commandText, "infra-plane-integration-sdk / Status");
        assertNotNull(infraTable, "Help output misses the infra-plane-integration-sdk layer section.");
        assertTrue(infraTable.contains("[$ fake-infra-command]"));

        String zetaTable = extractSection(commandText, "zeta-app / Application");
        assertNotNull(zetaTable, "Help output misses the zeta-app layer section.");
        assertTrue(zetaTable.contains("[$ fake-zeta-command]"));

        // and each appears exactly once in the whole listing
        assertEquals(1, countOccurrences(commandText, "[$ fake-infra-command]"));
        assertEquals(1, countOccurrences(commandText, "[$ fake-zeta-command]"));
    }

    @Test
    public void testDescriptorDisplayNamesAndRegistrationOrder() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        terminal.placeCommand("$ fake-infra-command", new FakeInfraSdkCommand());
        terminal.placeCommand("$ fake-zeta-command", new FakeZetaAppCommand());

        // descriptors registered in NON-alphabetical order — zeta-app
        // first, infra-plane-integration-sdk second. Registration order
        // must beat alphabetical ("infra..." < "zeta..."), and each
        // section header must use the declared displayName.
        LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();
        assertNotNull(registry, "The @BeforeEach core-descriptor latch must be visible.");
        registry.register(new LayerDescriptorRegistry.Descriptor("zeta-app", "ZETA APP", null));
        registry.register(new LayerDescriptorRegistry.Descriptor(
            "infra-plane-integration-sdk", "INFRA LAYER", null));

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        int coreIndex = commandText.indexOf("=== CORE / ");
        int zetaIndex = commandText.indexOf("=== ZETA APP / ");
        int infraIndex = commandText.indexOf("=== INFRA LAYER / ");

        assertTrue(coreIndex >= 0, "Help output misses the CORE layer section.");
        assertTrue(zetaIndex > coreIndex,
            "Descriptor-registered layers must follow CORE in registration order.");
        assertTrue(infraIndex > zetaIndex,
            "Registration order must beat alphabetical ordering.");

        String zetaTable = extractSection(commandText, "ZETA APP / Application");
        assertNotNull(zetaTable, "Help output misses the ZETA APP display-name section.");
        assertTrue(zetaTable.contains("[$ fake-zeta-command]"));

        String infraTable = extractSection(commandText, "INFRA LAYER / Status");
        assertNotNull(infraTable, "Help output misses the INFRA LAYER display-name section.");
        assertTrue(infraTable.contains("[$ fake-infra-command]"));
    }

    @Test
    public void testDeclaredFetchCommandLayerWinsGrouping() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        // the anonymous command's package resolves to "core" by generic
        // inference, but its DECLARED layer id must win for grouping —
        // the same declared-id precedence LayerOutput.resolveCommand
        // applies for styling (rev-4.1 F1)
        terminal.placeCommand("$ fake-declared-command", declaredLayerCommand(
            "declared-x",
            "Application",
            "fake command declaring a non-inferred layer id."));

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        String declaredTable = extractSection(commandText, "declared-x / Application");
        assertNotNull(declaredTable,
            "A declared fetchCommandLayer() must produce its own layer section.");
        assertTrue(declaredTable.contains("[$ fake-declared-command]"));

        // it must NOT leak into the package-inferred CORE layer — the
        // CORE / Application table may legitimately be absent (no core
        // command declares that group here), so guard the contains-check;
        // exactly one listing row overall is the hard assertion
        String coreAppTable = extractSection(commandText, "CORE / Application");
        if (coreAppTable != null)
            assertFalse(coreAppTable.contains("[$ fake-declared-command]"),
                "The declared layer id must beat package inference for grouping.");
        assertEquals(1, countOccurrences(commandText, "[$ fake-declared-command]"));
    }

    @Test
    public void testAppAndUnknownLayersAlwaysSortLast() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        terminal.placeCommand("$ fake-infra-command", new FakeInfraSdkCommand());
        terminal.placeCommand("$ fake-app-layer-command", declaredLayerCommand(
            "app", "Application", "fake command declaring the app bucket."));
        terminal.placeCommand("$ fake-unknown-layer-command", declaredLayerCommand(
            "unknown", "Application", "fake command declaring the unknown bucket."));

        // even with descriptors registered for the catch-all buckets —
        // registered BEFORE the other layer's descriptor — they stay
        // forced last (rev-4.1 F5); the descriptor displayName still
        // applies to their section headers
        LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();
        assertNotNull(registry);
        registry.register(new LayerDescriptorRegistry.Descriptor("app", "APP BUCKET", null));
        registry.register(new LayerDescriptorRegistry.Descriptor("unknown", "UNKNOWN BUCKET", null));
        registry.register(new LayerDescriptorRegistry.Descriptor(
            "infra-plane-integration-sdk", "INFRA LAYER", null));

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        int coreIndex = commandText.indexOf("=== CORE / ");
        int infraIndex = commandText.indexOf("=== INFRA LAYER / ");
        int appIndex = commandText.indexOf("=== APP BUCKET / ");
        int unknownIndex = commandText.indexOf("=== UNKNOWN BUCKET / ");

        assertTrue(coreIndex >= 0 && infraIndex > coreIndex,
            "CORE then descriptor-registered layers must precede the catch-alls.");
        assertTrue(appIndex > infraIndex,
            "The app bucket must be forced last even with a registered descriptor.");
        assertTrue(unknownIndex > appIndex,
            "The unknown bucket must sort after app.");

        String appTable = extractSection(commandText, "APP BUCKET / Application");
        assertNotNull(appTable);
        assertTrue(appTable.contains("[$ fake-app-layer-command]"));

        String unknownTable = extractSection(commandText, "UNKNOWN BUCKET / Application");
        assertNotNull(unknownTable);
        assertTrue(unknownTable.contains("[$ fake-unknown-layer-command]"));
    }

    @Test
    public void testResolveCommandLayerMapsPackagesToLayers() {
        // GENERIC package inference only (LayerOutput.resolvePackageName)
        // — no consumer layer names are special-cased: the first
        // io.github.dp3510.<seg> namespace segment IS the layer id
        assertEquals("core",
            HelpCommand.resolveCommandLayer("io.github.dp3510.core.terminal.available_commands.main"));
        assertEquals("infra-plane-integration-sdk",
            HelpCommand.resolveCommandLayer("io.github.dp3510.infra_plane_integration_sdk.commands.status"));
        assertEquals("gpu",
            HelpCommand.resolveCommandLayer("io.github.dp3510.gpu.sdk.commands.status"));
        assertEquals("gpu",
            HelpCommand.resolveCommandLayer("io.github.dp3510.gpu"));
        assertEquals("ui",
            HelpCommand.resolveCommandLayer("io.github.dp3510.ui.dock.commands"));
        assertEquals("ui",
            HelpCommand.resolveCommandLayer("io.github.dp3510.ui"));
        // the ui_* APP packages use underscores and resolve to their own
        // kebab app label — never collapsed into a shared SDK id
        assertEquals("ui-component-lab",
            HelpCommand.resolveCommandLayer("io.github.dp3510.ui_component_lab"));
        assertEquals("ui-designer",
            HelpCommand.resolveCommandLayer("io.github.dp3510.ui_designer.additional_modules.commands"));
        assertEquals("feature-engine",
            HelpCommand.resolveCommandLayer("io.github.dp3510.feature_engine.additional_modules.setters"));
        // consumer code outside the dp3510 namespace is an application
        assertEquals("app",
            HelpCommand.resolveCommandLayer("com.example.consumer.commands"));
        assertEquals("unknown",
            HelpCommand.resolveCommandLayer(null));
        assertEquals("unknown",
            HelpCommand.resolveCommandLayer(""));
    }

    @Test
    public void testUnknownDeclaredGroupStillGetsItsOwnTable() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        terminal.placeCommand("$ fake-custom-command", fakeCommand(
            "Custom Gadget Section",
            "fake command with an undeclared-by-core group."));

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        String customTable = extractSection(commandText, "CORE / Custom Gadget Section");
        assertNotNull(customTable,
            "A command declaring an unknown group must still get its own table — never dropped.");
        assertTrue(customTable.contains("[$ fake-custom-command]"));
    }

    // extracts one "=== <name>" table body up to the next table
    // header; returns null when the table is absent
    private String extractSection(
        String commandText,
        String tableName
    ) {
        String marker = "=== " + tableName + " ";
        int start = commandText.indexOf(marker);
        if (start < 0)
            return null;

        int end = commandText.indexOf("\n=== ", start + marker.length());
        return end < 0
            ? commandText.substring(start)
            : commandText.substring(start, end);
    }

    private int countOccurrences(
        String text,
        String needle
    ) {
        int occurrences = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            occurrences++;
            index += needle.length();
        }
        return occurrences;
    }

    @Test
    public void testHelpWithCommandArgumentRendersFullDocs() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("command", "var-get");

        String commandText = captureListingOutput(invocationWithArgs(arguments));

        // rendered through the shared CommandDocsFormatterModule —
        // same output shape as the "--help" meta flag
        assertTrue(commandText.contains("=== var-get ==="));
        assertTrue(commandText.contains("Usage: $ var-get"));
        assertTrue(commandText.contains("inspects one variable in detail."));
    }

    @Test
    public void testHelpWithUnknownCommandReportsError() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("command", "no-such-command");

        ProcessingResult<Boolean> result =
            new HelpCommand().processing(invocationWithArgs(arguments));

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    public void testFetchCommandDocsDeclaresMainGroupAndCommandArg() {
        TerminalCommandDocs docs = new HelpCommand().fetchCommandDocs();

        assertNotNull(docs);
        assertEquals("Main", docs.fetchGroup());
        assertEquals("outputs all available commands.", docs.fetchShortDescription());
        assertEquals(1, docs.fetchArgs().size());

        TerminalCommandArgSpec arg = docs.fetchArgs().get(0);
        assertEquals("command", arg.fetchName());
        assertTrue(arg.fetchPositional());
        assertFalse(arg.fetchRequired());
    }

    // s07: the per-layer "<LAYER> / <category>" table titles go through
    // the Output layer overloads — styled by the SAME generic grouping
    // layer id (declared-id precedence already applied at grouping
    // time), while grouping/order/display text stays byte-identical
    @Test
    public void testLayerTableTitlesAreStyledByGroupingLayer() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        terminal.placeCommand("$ fake-zeta-command", new FakeZetaAppCommand());

        String rawText = captureListingOutputRaw(TerminalCommandInvocation.EMPTY);

        // core titles take the resolved "core" style (default CSV
        // "core=cyan" — resolved through LayerOutput, not hardcoded)
        String coreSgr = LayerOutput.fetchStyleSgr("core");
        assertFalse(coreSgr.isEmpty(), "core layer resolved no style.");
        assertTrue(rawText.contains(coreSgr + "CORE / Main" + AnsiText.RESET),
            "The CORE / Main table title is not styled by the core layer id.");

        // a foreign layer's title takes ITS OWN resolved style — the
        // same generic id the group used (auto-palette for "zeta-app")
        String zetaSgr = LayerOutput.fetchStyleSgr("zeta-app");
        assertFalse(zetaSgr.isEmpty(), "zeta-app layer resolved no style.");
        assertTrue(rawText.contains(zetaSgr + "zeta-app / Application" + AnsiText.RESET),
            "The zeta-app table title is not styled by its grouping layer id.");

        // the umbrella "=== Commands ===" header is NOT a layer title —
        // it stays plain (no decorated-title path, no ruler)
        assertTrue(rawText.contains("\n=== Commands ===\n\n"),
            "The Commands umbrella header must remain the plain hand-rolled form.");
    }

    @Test
    public void testAllMainCommandsExplicitlyDisableInteractiveInput() {
        LxCommandInt[] commands = {
            new HelpCommand(),
            new ClearCommand(),
            new GcCommand(),
            new StartCommand(),
            new StopCommand(),
            new InterruptCommand(null),
            new TerminateCommand()
        };

        for (int i = 0; i < commands.length; i++) {
            assertFalse(commands[i].fetchInteractiveInput(),
                commands[i].getClass().getSimpleName()
                    + " must explicitly override fetchInteractiveInput() to false.");
        }
    }
}
