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
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.TerminalModule;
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

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    private String captureListingOutput(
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

        // fixture commands in foreign packages resolve to the
        // infra-plane-integration-sdk layer (known L1 position) and an
        // alphabetically-trailing L2 app layer
        terminal.placeCommand("$ fake-infra-command", new FakeInfraSdkCommand());
        terminal.placeCommand("$ fake-zeta-command", new FakeZetaAppCommand());

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        // CORE section first, then IPI-SDK, then the trailing app layer
        int coreIndex = commandText.indexOf("=== CORE / ");
        int ipiIndex = commandText.indexOf("=== IPI-SDK / ");
        int zetaIndex = commandText.indexOf("=== zeta-app / ");

        assertTrue(coreIndex >= 0, "Help output misses the CORE layer section.");
        assertTrue(ipiIndex > coreIndex,
            "IPI-SDK layer must be listed after CORE.");
        assertTrue(zetaIndex > ipiIndex,
            "Unknown app layers must be listed after the known SDK layers.");

        // the foreign-layer commands appear under their own layer tables
        String ipiTable = extractSection(commandText, "IPI-SDK / Status");
        assertNotNull(ipiTable, "Help output misses the IPI-SDK layer section.");
        assertTrue(ipiTable.contains("[$ fake-infra-command]"));

        String zetaTable = extractSection(commandText, "zeta-app / Application");
        assertNotNull(zetaTable, "Help output misses the zeta-app layer section.");
        assertTrue(zetaTable.contains("[$ fake-zeta-command]"));

        // and each appears exactly once in the whole listing
        assertEquals(1, countOccurrences(commandText, "[$ fake-infra-command]"));
        assertEquals(1, countOccurrences(commandText, "[$ fake-zeta-command]"));
    }

    @Test
    public void testResolveCommandLayerMapsPackagesToLayers() {
        assertEquals("core",
            HelpCommand.resolveCommandLayer("io.github.dp3510.core.terminal.available_commands.main"));
        assertEquals("infra-plane-integration-sdk",
            HelpCommand.resolveCommandLayer("io.github.dp3510.infra_plane_integration_sdk.commands.status"));
        assertEquals("gpu-sdk",
            HelpCommand.resolveCommandLayer("io.github.dp3510.gpu.sdk.commands.status"));
        assertEquals("ui-sdk",
            HelpCommand.resolveCommandLayer("io.github.dp3510.ui.dock.commands"));
        assertEquals("ui-sdk",
            HelpCommand.resolveCommandLayer("io.github.dp3510.ui"));
        // the ui_* APP packages use underscores and must never resolve
        // to ui-sdk — they surface as their own app artifact label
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
