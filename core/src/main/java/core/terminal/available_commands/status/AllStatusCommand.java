package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;

public class AllStatusCommand implements LxCommandInt {
    public void processing() {
        new MainStatusCommand().processing();
        new DebuggingStatusCommand().processing();
        
        new NetworkStatusCommand().processing();
        
        new VaultStatusCommand().processing();
        new ClientsStatusCommand().processing();
        new AllSecretsStatusCommand().processing();
        new AdditionalModulesStatsCommand().processing();
    }
}
