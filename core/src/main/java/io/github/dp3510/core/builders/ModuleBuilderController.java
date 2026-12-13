package io.github.dp3510.core.builders;
// java
import java.net.http.HttpClient;
import java.util.Scanner;
// mvn
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.builders.clients.*;
import io.github.dp3510.core.builders.env.configurations.*;
import io.github.dp3510.core.configs.*;
import io.github.dp3510.core.main.ModuleManager;

public class ModuleBuilderController {

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void builBasicConfigModules() {
        buildBasicConfigModulesWithResult();
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public ProcessingResult<Boolean> builBasicConfigModules(
        Environment environment
    ) {
        return buildBasicConfigModules(environment);
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void buildBasicConfigModules() {
        buildBasicConfigModulesWithResult();
    }

    public ProcessingResult<Boolean> buildBasicConfigModulesWithResult() {
        return buildBasicConfigModules(ModuleManager.getEnvironment());
    }

    public ProcessingResult<Boolean> buildBasicConfigModules(
        Environment environment
    ) {
        try {
            boolean allModulesWereBuilt = true;

            // debugging
            ProcessingResult<DebuggingConfigurations> debuggingConfigurationsBuildResult = DebuggingConfigurationsBuilder.processing(environment);

            if (debuggingConfigurationsBuildResult.getSuccess())
                ModuleManager.setDebuggingConfigurations(debuggingConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            // file logging
            ProcessingResult<FileLoggingConfigurations> fileLoggingConfigurationsBuildResult = FileLoggingConfigurationsBuilder.processing(environment);

            if (fileLoggingConfigurationsBuildResult.getSuccess())
                ModuleManager.setFileLoggingConfigurations(fileLoggingConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            // main
            MainConfigurationsBuilder mainConfigurationsBuilder = new MainConfigurationsBuilder(environment);
            ProcessingResult<MainConfigurations> mainConfigurationsBuildResult = mainConfigurationsBuilder.processing();

            if (mainConfigurationsBuildResult.getSuccess())
                ModuleManager.setMainConfigurations(mainConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            // performance
            ProcessingResult<PerformanceConfigurations> performanceConfigurationsBuildResult = PerformanceConfigurationsBuilder.processing(environment);

            if (performanceConfigurationsBuildResult.getSuccess())
                ModuleManager.setPerformanceConfigurations(performanceConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            if (!allModulesWereBuilt)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build one or more basic configuration modules.");

            return ProcessingResult.success(LogStatus.INFO, "Basic configuration modules were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building basic configuration modules.", e);
        }
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void buildAdditionalConfigModules() {
        buildAdditionalConfigModulesWithResult();
    }

    public ProcessingResult<Boolean> buildAdditionalConfigModulesWithResult() {
        return buildAdditionalConfigModules(ModuleManager.getEnvironment());
    }

    public ProcessingResult<Boolean> buildAdditionalConfigModules(
        Environment environment
    ) {
        try {
            boolean allModulesWereBuilt = true;

            // vault
            VaultConfigurationsBuilder vaultConfigurationsBuilder = new VaultConfigurationsBuilder(environment);
            ProcessingResult<VaultConfigurations> vaultConfigurationsBuildResult = vaultConfigurationsBuilder.processing();

            if (vaultConfigurationsBuildResult.getSuccess())
                ModuleManager.setVaultConfigurations(vaultConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            // network
            NetworkConfigurationsBuilder networkConfigurationsBuilder = new NetworkConfigurationsBuilder(environment);
            ProcessingResult<NetworkConfigurations> networkConfigurationsBuildResult = networkConfigurationsBuilder.processing();

            if (networkConfigurationsBuildResult.getSuccess())
                ModuleManager.setNetworkConfigurations(networkConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            // clients
            ClientsConfigurationsBuilder clientsConfigurationsBuilder = new ClientsConfigurationsBuilder(environment);
            ProcessingResult<ClientsConfigurations> clientsConfigurationsBuildResult = clientsConfigurationsBuilder.processing();

            if (clientsConfigurationsBuildResult.getSuccess())
                ModuleManager.setClientsConfigurations(clientsConfigurationsBuildResult.getData());
            else
                allModulesWereBuilt = false;

            if (!allModulesWereBuilt)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build one or more additional configuration modules.");

            return ProcessingResult.success(LogStatus.INFO, "Additional configuration modules were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building additional configuration modules.", e);
        }
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void buildBasicTools() {
        buildBasicToolsWithResult();
    }

    public ProcessingResult<Boolean> buildBasicToolsWithResult() {
        try {
            ModuleManager.setObjectMapper(new ObjectMapper());

            if (ModuleManager.getScanner() == null)
                ModuleManager.setScanner(new Scanner(System.in));

            ModuleManager.initTerminalProgressController();

            return ProcessingResult.success(LogStatus.INFO, "Basic core tools were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building basic core tools.", e);
        }
    }

    public ProcessingResult<Boolean> buildDefaultHttpClient() {
        try {
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build DEFAULT_HTTP_CLIENT because the CLIENTS_CONFIGURATIONS module is null.");

            if (!clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT) {
                ModuleManager.setDefaultHttpClient(null);
                return ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT is not configured to be built.", true);
            }

            DefaultHttpClientBuilder defaultHttpClientBuilder = new DefaultHttpClientBuilder();
            ProcessingResult<HttpClient> defaultHttpClientBuildResult = defaultHttpClientBuilder.tryToBuild();

            if (!defaultHttpClientBuildResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build DEFAULT_HTTP_CLIENT.");

            ModuleManager.setDefaultHttpClient(defaultHttpClientBuildResult.getData());
            return ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT.", e);
        }
    }

    public ProcessingResult<Boolean> buildCustomHttpClient() {
        try {
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build CUSTOM_HTTP_CLIENT because the CLIENTS_CONFIGURATIONS module is null.");

            if (!clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT) {
                ModuleManager.setCustomHttpClient(null);
                return ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT is not configured to be built.", true);
            }

            CustomHttpClientBuilder customHttpClientBuilder = new CustomHttpClientBuilder();
            ProcessingResult<HttpClient> customHttpClientBuildResult = customHttpClientBuilder.tryToBuild();

            if (!customHttpClientBuildResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build CUSTOM_HTTP_CLIENT.");

            ModuleManager.setCustomHttpClient(customHttpClientBuildResult.getData());
            return ProcessingResult.success(LogStatus.INFO, "CUSTOM_HTTP_CLIENT was built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CUSTOM_HTTP_CLIENT.", e);
        }
    }

    public ProcessingResult<Boolean> buildTrustEveryOneHttpClient() {
        try {
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build TRUST_EVERY_ONE_HTTP_CLIENT because the CLIENTS_CONFIGURATIONS module is null.");

            if (!clientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT) {
                ModuleManager.setTrustEveryOneHttpClient(null);
                return ProcessingResult.success(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT is not configured to be built.", true);
            }

            TrustEveryOneHttpClientBuilder trustEveryOneHttpClientBuilder = new TrustEveryOneHttpClientBuilder();
            ProcessingResult<HttpClient> trustEveryOneHttpClientBuildResult = trustEveryOneHttpClientBuilder.tryToBuild();

            if (!trustEveryOneHttpClientBuildResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build TRUST_EVERY_ONE_HTTP_CLIENT.");

            ModuleManager.setTrustEveryOneHttpClient(trustEveryOneHttpClientBuildResult.getData());
            return ProcessingResult.success(LogStatus.INFO, "TRUST_EVERY_ONE_HTTP_CLIENT was built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building TRUST_EVERY_ONE_HTTP_CLIENT.", e);
        }
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void buildHttpClients() {
        buildHttpClientsWithResult();
    }

    public ProcessingResult<Boolean> buildHttpClientsWithResult() {
        try {
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build HTTP clients because the CLIENTS_CONFIGURATIONS module is null.");

            boolean allClientsWereBuilt = true;

            ProcessingResult<Boolean> defaultHttpClientBuildResult = buildDefaultHttpClient();
            if (!defaultHttpClientBuildResult.getSuccess())
                allClientsWereBuilt = false;

            ProcessingResult<Boolean> customHttpClientBuildResult = buildCustomHttpClient();
            if (!customHttpClientBuildResult.getSuccess())
                allClientsWereBuilt = false;

            ProcessingResult<Boolean> trustEveryOneHttpClientBuildResult = buildTrustEveryOneHttpClient();
            if (!trustEveryOneHttpClientBuildResult.getSuccess())
                allClientsWereBuilt = false;

            if (!allClientsWereBuilt)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build one or more configured HTTP clients.");

            return ProcessingResult.success(LogStatus.INFO, "Configured HTTP clients were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building HTTP clients.", e);
        }
    }
}
