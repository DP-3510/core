package io.github.dp3510.core.terminal.available_commands.status;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class AllStatusCommand implements LxNonInteractiveCommandInt {
    public void processing() {
        try {
            new MainStatusCommand().processing();
            new RuntimeStatusCommand().processing();
            new DebuggingStatusCommand().processing();
            
            new NetworkStatusCommand().processing();
            
            new VaultStatusCommand().processing();
            new ClientsStatusCommand().processing();
            new AllSecretsStatusCommand().processing();
            new AdditionalModulesStatsCommand().processing();
            new PerfStatsCommand().printStatsSection();
            new ExecutionStatsCommand().printStatsSection();
            new ExecutionStatusCommand().printStatusSection();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AllStatusCommand].", e);
        }
    }
}