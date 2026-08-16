package core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.loaders.DataLoadController;

public class LoadNetworkSecretsCommand implements LxCommandInt {
    
    @Override
    public void processing() {
        new DataLoadController().loadEnvSecrets();
        new DataLoadController().loadRemoteSecrets();
    }
}
