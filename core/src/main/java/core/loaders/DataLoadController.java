package core.loaders;
import core.builders.ModuleBuilderController;
// java
// mvn
// own
import core.loaders.env.secrets.*;
import core.loaders.remote.secrets.NetworkSecretsLoader;

public class DataLoadController {
    
    public void loadEnvSecrets() {
        // network        
        new NetworkSecretsEnvLoader().processing();

        new ModuleBuilderController().buildHttpClients();
    }
    
    public void loadRemoteSecrets() {
        // vault
        new VaultSecretsLoader().processing();
        // network
        new NetworkSecretsLoader().processing();
        
        new ModuleBuilderController().buildHttpClients();
    }
}
