package core.loaders;
import core.builders.ModuleBuilderController;
// java
// mvn
// own
import core.loaders.env.secrets.VaultSecretsLoader;
import core.loaders.remote.secrets.*;

public class DataLoadController {
    
    public void loadEnvSecrets() {
        // network
        NetworkSecretsLoader networkSecretsLoader = new NetworkSecretsLoader();
        networkSecretsLoader.processing();
        
        ModuleBuilderController moduleBuilderController = new ModuleBuilderController();
        moduleBuilderController.buildHttpClients();
    }
    
    public void loadRemoteSecrets() {
        // vault
        VaultSecretsLoader vaultSecretsLoader = new VaultSecretsLoader();
        vaultSecretsLoader.processing();
        // network
        NetworkSecretsLoader networkSecretsLoader = new NetworkSecretsLoader();
        networkSecretsLoader.processing();
        
        ModuleBuilderController moduleBuilderController = new ModuleBuilderController();
        moduleBuilderController.buildHttpClients();
    }
}
