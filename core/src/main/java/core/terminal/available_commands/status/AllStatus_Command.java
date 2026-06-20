package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;

public class AllStatus_Command implements Command_Int {
    public void processing() {
        new MainStatus_Command().processing();
        new DebuggingStatus_Command().processing();
        
        new NetworkStatus_Command().processing();
        new InfrastructureStatus_Command().processing();
        
        new VaultStatus_Command().processing();
        new ClientsStatus_Command().processing();
        new AllSecretsStatus_Command().processing();
        new EndPointStatus_Command().processing();
    }
}
