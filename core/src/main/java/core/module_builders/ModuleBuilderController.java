package core.module_builders;
// java
import java.util.Scanner;
// mvn
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import core.tools.debugging.ProcessingResult;
import core.configs.*;
import core.module_builders.clients.*;
import core.module_builders.env.configurations.*;
import core.main.ModuleManager;

public class ModuleBuilderController {
    
    public void builBasicConfigModules() {
        // debugging
        DebuggingConfigurationsBuilder debuggingConfigurationsBuilder = new DebuggingConfigurationsBuilder();
        ProcessingResult<DebuggingConfigurations> debuggingConfigurationsBuildResult = debuggingConfigurationsBuilder.processing();

        if (debuggingConfigurationsBuildResult.getSuccess())
            ModuleManager.setDebuggingConfigurations(debuggingConfigurationsBuildResult.getData());

        // main
        MainConfigurationsBuilder mainConfigurationsBuilder = new MainConfigurationsBuilder();
        ProcessingResult<MainConfigurations> mainConfigurationsBuildResult = mainConfigurationsBuilder.processing();

        if (mainConfigurationsBuildResult.getSuccess())
            ModuleManager.setMainConfigurations(mainConfigurationsBuildResult.getData());
    }

    public void buildAdditionalConfigModules() {
        // vault
        VaultConfigurationsBuilder vaultConfigurationsBuilder = new VaultConfigurationsBuilder();
        ProcessingResult<VaultConfigurations> vaultConfigurationsBuildResult = vaultConfigurationsBuilder.processing();
        
        if (vaultConfigurationsBuildResult.getSuccess())
            ModuleManager.setVaultConfigurations(vaultConfigurationsBuildResult.getData());

        // network
        NetworkConfigurationsBuilder networkConfigurationsBuilder = new NetworkConfigurationsBuilder();
        ProcessingResult<NetworkConfigurations> networkConfigurationsBuildResult = networkConfigurationsBuilder.processing();

        if (networkConfigurationsBuildResult.getSuccess())
            ModuleManager.setNetworkConfigurations(networkConfigurationsBuildResult.getData());

        // clients
        ClientsConfigurationsBuilder clientsConfigurationsBuilder = new ClientsConfigurationsBuilder();
        ProcessingResult<ClientsConfigurations> clientsConfigurationsBuildResult = clientsConfigurationsBuilder.processing();

        if (clientsConfigurationsBuildResult.getSuccess())
            ModuleManager.setClientsConfigurations(clientsConfigurationsBuildResult.getData());
    }

    public void buildBasicTools() {
        ModuleManager.setObjectMapper(new ObjectMapper());
        ModuleManager.setScanner(new Scanner(System.in));
    }

    public void buildHttpClients() {
        CustomHttpClientBuilder customHttpClientBuilder = new CustomHttpClientBuilder();
        customHttpClientBuilder.tryToBuild();

        DefaultHttpClientBuilder defaultHttpClientBuilder = new DefaultHttpClientBuilder();
        defaultHttpClientBuilder.tryToBuild();

        TrustEveryOneHttpClientBuilder trustEveryOneHttpClientBuilder = new TrustEveryOneHttpClientBuilder();
        trustEveryOneHttpClientBuilder.tryToBuild();
    }
}
