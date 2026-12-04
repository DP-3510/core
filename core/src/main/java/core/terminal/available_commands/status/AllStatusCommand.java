package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class AllStatusCommand implements LxCommandInt {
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
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AllStatusCommand].", e);
        }
    }
}