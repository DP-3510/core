package core.loaders;
// java
// mvn
// own
import core.loaders.env.secrets.*;
import core.loaders.remote.secrets.NetworkSecretsLoader;

public class DataLoadController {
    
    public void loadEnvSecrets() {
        // network        
        new NetworkSecretsEnvLoader().processing();        
    }
    
    public void loadRemoteSecrets() {
        // vault
        new VaultSecretsEnvLoader().processing();
        // network
        new NetworkSecretsLoader().processing(); 
    }
}
