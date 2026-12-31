package io.github.dp3510.core.setters;
// java
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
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
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.available_commands.main.ClearCommand;
import io.github.dp3510.core.terminal.available_commands.main.GcCommand;
import io.github.dp3510.core.terminal.available_commands.main.HelpCommand;
import io.github.dp3510.core.terminal.available_commands.main.InterruptCommand;
import io.github.dp3510.core.terminal.available_commands.main.StartCommand;
import io.github.dp3510.core.terminal.available_commands.main.StopCommand;
import io.github.dp3510.core.terminal.available_commands.main.TerminateCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.BuildModulesCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.SetVariableCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.VarSyncCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.VarListCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.VarGetCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.LoadNetworkSecretsCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.RebuildToolsCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.RemoveSecretsCommand;
import io.github.dp3510.core.terminal.available_commands.status.AdditionalModulesStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.AllSecretsStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.AllStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.ClientsStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.DebuggingStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.FileLoggingStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.ExecutionStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.ExecutionStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.LogRetentionCommand;
import io.github.dp3510.core.terminal.available_commands.status.LogsAuditCommand;
import io.github.dp3510.core.terminal.available_commands.status.LogSessionsCommand;
import io.github.dp3510.core.terminal.available_commands.status.MainStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.NetworkStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.PerfStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.RootProtectionStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.SecurityStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.RuntimeResilienceStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.RuntimeStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.ModuleListCommand;
import io.github.dp3510.core.terminal.available_commands.status.VariablesStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.VaultStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.TerminalStatsCommand;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CommandSetterModuleTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    private void uninstallTerminal() {
        TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    private void assertCommandPlaced(
        RecordingTerminal terminal,
        String commandName,
        Class<? extends LxCommandInt> expectedType
    ) {
        LxCommandInt placedCommand = terminal.fetchPlacedCommand(commandName);

        assertNotNull(placedCommand, "Command [" + commandName + "] was not placed.");
        assertTrue(expectedType.isInstance(placedCommand),
            "Command [" + commandName + "] has type [" + placedCommand.getClass().getName() + "] instead of [" + expectedType.getName() + "].");
    }

    // TESTS
    @Test
    public void testExecuteWithoutTerminalReturnsError() {
        uninstallTerminal();

        ProcessingResult<Boolean> result = new CommandSetterModule().execute();

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    public void testSetBuildInCommandsRejectsNullTerminal() {
        ProcessingResult<Boolean> result = new CommandSetterModule().setBuildInCommands(null);

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    public void testSetBuildInCommandsPlacesEveryBuiltInCommand() {
        RecordingTerminal terminal = new RecordingTerminal();

        ProcessingResult<Boolean> result = new CommandSetterModule().setBuildInCommands(terminal);

        assertNotNull(result);
        assertTrue(result.getSuccess());
        // 28 built-ins + config-01's "$ term-stats" + the sec-wave
        // stats commands ($ tok-stats/$ root-stats/$ filelog-stats)
        // + lifecycle-hardening c-01's "$ res-stats"
        // + core-log-retention's "$ log-retention"
        // + variables-config standardization's "$ var-stats" +
        //   "$ mod-list" = 36
        // + the unified var surface's "$ var-sync" = 37
        assertEquals(37, terminal.placedCommands.size());

        // main
        assertCommandPlaced(terminal, "$ help", HelpCommand.class);
        assertCommandPlaced(terminal, "$ clear", ClearCommand.class);
        assertCommandPlaced(terminal, "$ gc", GcCommand.class);
        assertCommandPlaced(terminal, "$ start", StartCommand.class);
        assertCommandPlaced(terminal, "$ stop", StopCommand.class);
        assertCommandPlaced(terminal, "$ interrupt", InterruptCommand.class);
        assertCommandPlaced(terminal, "$ terminate", TerminateCommand.class);

        // status — all
        assertCommandPlaced(terminal, "$ all-stats", AllStatusCommand.class);

        // status — main
        assertCommandPlaced(terminal, "$ main-stats", MainStatusCommand.class);

        // status — runtime
        assertCommandPlaced(terminal, "$ rtm-stats", RuntimeStatusCommand.class);

        // status — debugging
        assertCommandPlaced(terminal, "$ dbg-stats", DebuggingStatusCommand.class);

        // status — network
        assertCommandPlaced(terminal, "$ ntw-stats", NetworkStatusCommand.class);

        // status — vault
        assertCommandPlaced(terminal, "$ vlt-stats", VaultStatusCommand.class);

        // status — clients
        assertCommandPlaced(terminal, "$ cli-stats", ClientsStatusCommand.class);

        // status — secrets
        assertCommandPlaced(terminal, "$ sec-stats", AllSecretsStatusCommand.class);

        // status — performance
        assertCommandPlaced(terminal, "$ prf-stats", PerfStatsCommand.class);

        // status — modules
        assertCommandPlaced(terminal, "$ mod-stats", AdditionalModulesStatsCommand.class);
        assertCommandPlaced(terminal, "$ mod-list", ModuleListCommand.class);

        // status — logs audit
        assertCommandPlaced(terminal, "$ log-sessions", LogSessionsCommand.class);
        assertCommandPlaced(terminal, "$ log-audit", LogsAuditCommand.class);

        // status — execution
        assertCommandPlaced(terminal, "$ exe-stats", ExecutionStatsCommand.class);
        assertCommandPlaced(terminal, "$ exe-status", ExecutionStatusCommand.class);

        // status — terminal configuration (config-01's 29th registration)
        assertCommandPlaced(terminal, "$ term-stats", TerminalStatsCommand.class);

        // status — variables/.conf machinery configuration
        // (variables-config standardization)
        assertCommandPlaced(terminal, "$ var-stats", VariablesStatsCommand.class);

        // status — security/root-protection/file-logging (sec wave)
        assertCommandPlaced(terminal, "$ tok-stats", SecurityStatsCommand.class);
        assertCommandPlaced(terminal, "$ root-stats", RootProtectionStatsCommand.class);
        assertCommandPlaced(terminal, "$ filelog-stats", FileLoggingStatsCommand.class);
        assertCommandPlaced(terminal, "$ log-retention", LogRetentionCommand.class);

        // status — runtime resilience (lifecycle-hardening c-01)
        assertCommandPlaced(terminal, "$ res-stats", RuntimeResilienceStatsCommand.class);

        // modules & secrets management
        assertCommandPlaced(terminal, "$ var", VarListCommand.class);
        assertCommandPlaced(terminal, "$ var-get", VarGetCommand.class);
        assertCommandPlaced(terminal, "$ var-set", SetVariableCommand.class);
        // unified var surface — $ var-sync persists the RAM register
        // into the file layers through the writer seam
        assertCommandPlaced(terminal, "$ var-sync", VarSyncCommand.class);
        assertCommandPlaced(terminal, "$ rb-tools", RebuildToolsCommand.class);
        assertCommandPlaced(terminal, "$ rb-modules", BuildModulesCommand.class);
        assertCommandPlaced(terminal, "$ ld-ntw-sec", LoadNetworkSecretsCommand.class);
        assertCommandPlaced(terminal, "$ rm-sec", RemoveSecretsCommand.class);
    }

    @Test
    public void testSetBuildInCommandsDeclaresDocsAndInteractiveFlags() {
        RecordingTerminal terminal = new RecordingTerminal();

        new CommandSetterModule().setBuildInCommands(terminal);

        assertEquals(37, terminal.placedCommands.size());

        // every built-in must declare docs metadata and an explicit
        // fetchInteractiveInput() flag (the LxCommandInt default is false
        // since 2.0.0 — interactive commands must opt in explicitly, and
        // a missing override would silently keep a picker command off the
        // interactive-input slot)
        for (Map.Entry<String, LxCommandInt> entry : terminal.placedCommands.entrySet()) {
            LxCommandInt command = entry.getValue();
            String commandName = entry.getKey();

            TerminalCommandDocs docs = command.fetchCommandDocs();
            assertNotNull(docs, "Command [" + commandName + "] returned null docs.");
            assertNotNull(docs.fetchGroup(), "Command [" + commandName + "] docs have a null group.");
            assertNotNull(docs.fetchShortDescription(), "Command [" + commandName + "] docs have a null short description.");

            // interactive input survives ONLY for the three hybrid
            // pickers: log-audit, var, var-set (builtin-commands.md §3)
            boolean expectedInteractive =
                command instanceof LogsAuditCommand
                || command instanceof VarGetCommand
                || command instanceof SetVariableCommand;

            assertEquals(expectedInteractive, command.fetchInteractiveInput(),
                "Command [" + commandName + "] has an unexpected fetchInteractiveInput() flag.");
        }

        // config-01's term-stats is explicitly non-interactive
        LxCommandInt termStats = terminal.fetchPlacedCommand("$ term-stats");
        assertNotNull(termStats);
        assertFalse(termStats.fetchInteractiveInput());
    }

    @Test
    public void testSetBuildInCommandsBindsInterruptCommandToTheTerminal() {
        RecordingTerminal terminal = new RecordingTerminal();

        new CommandSetterModule().setBuildInCommands(terminal);

        InterruptCommand interruptCommand = (InterruptCommand) terminal.fetchPlacedCommand("$ interrupt");
        assertNotNull(interruptCommand);

        // the placed InterruptCommand must hold the terminal it was bound to:
        // invoking processing() must reach interruptActiveCommand on THIS
        // terminal instance, not on a globally resolved one
        interruptCommand.processing(TerminalCommandInvocation.EMPTY);

        assertEquals(1, terminal.interruptCalls);
    }

    @Test
    public void testExecuteWithSeededTerminalIsIdempotent() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        LxCommandInt helpBefore = terminal.fetchCommand("$ help");
        assertNotNull(helpBefore);

        CommandSetterModule setterModule = new CommandSetterModule();

        ProcessingResult<Boolean> firstResult = setterModule.execute();
        ProcessingResult<Boolean> secondResult = setterModule.execute();

        assertNotNull(firstResult);
        assertTrue(firstResult.getSuccess());
        assertNotNull(secondResult);
        assertTrue(secondResult.getSuccess());

        // placeCommand keeps existing entries: a repeated wiring pass must
        // not replace the already-registered command instances
        assertSame(helpBefore, terminal.fetchCommand("$ help"));
        assertSame(helpBefore, terminal.fetchCommand("$ HELP"));
    }

    @Test
    public void testSetBuildInCommandsKeepsPreExistingCommandEntries() {
        TerminalModule terminal = new TerminalModule();

        LxCommandInt sentinelCommand = new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The sentinel command ran.", true);
            }
        };

        assertTrue(terminal.replaceCommand("$ help", sentinelCommand).getSuccess());

        new CommandSetterModule().setBuildInCommands(terminal);

        // the setter uses placeCommand: an already-registered name keeps its
        // existing command — the built-in HelpCommand does not overwrite it
        assertSame(sentinelCommand, terminal.fetchCommand("$ help"));
    }

    // INTERNAL TYPES
    private static class RecordingTerminal implements LxTerminalInt {

        public final LinkedHashMap<String, LxCommandInt> placedCommands = new LinkedHashMap<>();
        public int interruptCalls = 0;

        public LxCommandInt fetchPlacedCommand(
            String commandName
        ) {
            return this.placedCommands.get(commandName);
        }

        @Override
        public LxCommandInt fetchCommand(
            String commandName
        ) {
            return null;
        }

        @Override
        public List<String> fetchCommandNames() {
            return Collections.emptyList();
        }

        @Override
        public ProcessingResult<Boolean> placeCommand(
            String commandName,
            LxCommandInt implementation
        ) {
            this.placedCommands.put(commandName, implementation);
            return ProcessingResult.success(LogStatus.INFO, "Command placed.", true);
        }

        @Override
        public ProcessingResult<Boolean> replaceCommand(
            String commandName,
            LxCommandInt implementation
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command replaced.", true);
        }

        @Override
        public ProcessingResult<Boolean> removeCommand(
            String commandName
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command removed.", true);
        }

        @Override
        public ProcessingResult<Boolean> invokeCommand(
            TerminalCommandInvocation invocation
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command invoked.", true);
        }

        @Override
        public ProcessingResult<Boolean> placeMetaFlag(
            LxTerminalMetaFlagInt metaFlag
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Meta flag placed.", true);
        }

        @Override
        public List<LxTerminalMetaFlagInt> fetchMetaFlags() {
            return Collections.emptyList();
        }

        @Override
        public ProcessingResult<Boolean> interruptActiveCommand() {
            this.interruptCalls++;
            return ProcessingResult.success(LogStatus.MESSAGE, "Interrupt requested.", true);
        }

        @Override
        public boolean hasActiveInputCommand() {
            return false;
        }

        @Override
        public boolean fetchTerminalEnabled() {
            return false;
        }
    }
}
