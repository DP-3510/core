package io.github.dp3510.core.setters;
// java
import java.util.LinkedHashMap;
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
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.EditEnvironmentVariableCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.EnvListCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.EnvVarInspectCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.LoadNetworkSecretsCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.RebuildToolsCommand;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.RemoveSecretsCommand;
import io.github.dp3510.core.terminal.available_commands.status.AdditionalModulesStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.AllSecretsStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.AllStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.ClientsStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.DebuggingStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.ExecutionStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.ExecutionStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.LogsAuditCommand;
import io.github.dp3510.core.terminal.available_commands.status.LogSessionsCommand;
import io.github.dp3510.core.terminal.available_commands.status.MainStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.NetworkStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.PerfStatsCommand;
import io.github.dp3510.core.terminal.available_commands.status.RuntimeStatusCommand;
import io.github.dp3510.core.terminal.available_commands.status.VaultStatusCommand;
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
        assertEquals(28, terminal.placedCommands.size());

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

        // status — logs audit
        assertCommandPlaced(terminal, "$ log-sessions", LogSessionsCommand.class);
        assertCommandPlaced(terminal, "$ log-audit", LogsAuditCommand.class);

        // status — execution
        assertCommandPlaced(terminal, "$ exe-stats", ExecutionStatsCommand.class);
        assertCommandPlaced(terminal, "$ exe-status", ExecutionStatusCommand.class);

        // modules & secrets management
        assertCommandPlaced(terminal, "$ env", EnvListCommand.class);
        assertCommandPlaced(terminal, "$ env-var", EnvVarInspectCommand.class);
        assertCommandPlaced(terminal, "$ env-edit", EditEnvironmentVariableCommand.class);
        assertCommandPlaced(terminal, "$ rb-tools", RebuildToolsCommand.class);
        assertCommandPlaced(terminal, "$ rb-modules", BuildModulesCommand.class);
        assertCommandPlaced(terminal, "$ ld-ntw-sec", LoadNetworkSecretsCommand.class);
        assertCommandPlaced(terminal, "$ rm-sec", RemoveSecretsCommand.class);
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
        interruptCommand.processing();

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
            public void processing() {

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
            String commandName
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command invoked.", true);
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
