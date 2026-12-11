package io.github.dp3510.core.main;
// java
// mvn
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.loaders.DataLoadController;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.builders.ModuleBuilderController;
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.secrets.SecretManager;

public class CoreStarter {

    private final String APP_VERSION;
    private final Environment environment;

    public CoreStarter() {
        this.APP_VERSION = null;
        this.environment = ModuleManager.getEnvironment();
    }

    public CoreStarter(
        String appVersion
    ) {
        this(appVersion, ModuleManager.getEnvironment());
    }

    public CoreStarter(
        String appVersion,
        Environment environment
    ) {
        this.APP_VERSION = appVersion;
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;

        if (appVersion != null)
            ModuleManager.setAppVersion(appVersion);
    }

    public String getAppVersion() { return this.APP_VERSION; }
    public Environment getEnvironment() { return this.environment; }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void processing() {
        processingWithResult();
    }

    public ProcessingResult<Boolean> processingWithResult() {
        return processing(this.environment);
    }

    public ProcessingResult<Boolean> processing(
        Environment environment
    ) {
        Environment currentEnvironment = environment == null ? this.environment : environment;
        CoreBootstrapProgressController bootstrapProgressController = null;

        try {
            ModuleManager.initTerminalProgressController();
            bootstrapProgressController = new CoreBootstrapProgressController();
            bootstrapProgressController.start();

            ModuleManager.setEnvironment(currentEnvironment);
            bootstrapProgressController.advance();

            ModuleBuilderController moduleBuilderController = new ModuleBuilderController();

            ProcessingResult<Boolean> basicConfigurationsResult = moduleBuilderController.buildBasicConfigModules(currentEnvironment);
            bootstrapProgressController.advance();

            ProcessingResult<Boolean> basicToolsResult = moduleBuilderController.buildBasicToolsWithResult();
            bootstrapProgressController.advance();

            if (!basicConfigurationsResult.getSuccess() || !basicToolsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building basic modules.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building basic modules. Core startup was stopped.");
            }

            FileLoggingController fileLoggingController = new FileLoggingController(ModuleManager.getFileLoggingConfigurations());
            ProcessingResult<Boolean> fileLoggingStartResult = fileLoggingController.startWithResult();
            if (!fileLoggingStartResult.getSuccess()) {
                bootstrapProgressController.advance();
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while starting file logging.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while starting file logging. Core startup was stopped.");
            }
            ModuleManager.setFileLoggingController(fileLoggingController);
            bootstrapProgressController.advance();

            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.BASIC_STARTED, "Core basic bootstrap completed.");

            ProcessingResult.success(LogStatus.MESSAGE, "<=== L0 CORE STARTED ===>");
            bootstrapProgressController.advance();

            boolean coreAutoStart = ModuleManager.getMainConfigurations().CORE_AUTO_START;
            bootstrapProgressController.advance();

            if (!coreAutoStart) {
                bootstrapProgressController.skipFullBootstrapUnits();
                bootstrapProgressController.completeNormally();
                return ProcessingResult.success(LogStatus.MESSAGE, "Core basic bootstrap completed. Full bootstrap is disabled.", true);
            }

            ProcessingResult<Boolean> additionalConfigurationsResult = moduleBuilderController.buildAdditionalConfigModules(currentEnvironment);
            bootstrapProgressController.advance();

            if (!additionalConfigurationsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building additional configuration modules.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building additional configuration modules. Core startup was stopped.");
            }

            DataLoadController dataLoadController = new DataLoadController(currentEnvironment);
            ProcessingResult<Boolean> envSecretsResult = dataLoadController.loadEnvSecretsWithResult();
            bootstrapProgressController.advance();

            if (!envSecretsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while loading environment secrets.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while loading environment secrets. Core startup was stopped.");
            }

            ProcessingResult<Boolean> defaultHttpClientResult = moduleBuilderController.buildDefaultHttpClient();
            bootstrapProgressController.advance();

            if (!defaultHttpClientResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT. Core startup was stopped.");
            }

            ProcessingResult<Boolean> trustEveryOneHttpClientResult = moduleBuilderController.buildTrustEveryOneHttpClient();
            bootstrapProgressController.advance();

            if (!trustEveryOneHttpClientResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT. Core startup was stopped.");
            }

            // build CUSTOM_HTTP_CLIENT ahead of remote loading when its secrets are already available,
            // so Vault can be reached through it even when it is the only configured client
            SecretManager secretManager = ModuleManager.getSecretManager();
            NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations != null &&
                clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT &&
                networkConfigurations != null &&
                networkConfigurations.SSL_ENABLED &&
                ModuleManager.getCustomHttpClient() == null &&
                secretManager.exist("TRUST_STORE_PWD") &&
                (!networkConfigurations.mTLS_ENABLED || secretManager.exist("KEY_STORE_PWD"))
            ) {
                moduleBuilderController.buildCustomHttpClient();
            }

            ProcessingResult<Boolean> remoteSecretsResult = dataLoadController.loadRemoteSecretsWithResult();
            bootstrapProgressController.advance();

            if (!remoteSecretsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while loading remote secrets.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while loading remote secrets. Core startup was stopped.");
            }

            ProcessingResult<Boolean> httpClientsResult = moduleBuilderController.buildHttpClientsWithResult();
            bootstrapProgressController.advance();

            if (!httpClientsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building configured HTTP clients.");
                bootstrapProgressController.completeFailed();
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building configured HTTP clients. Core startup was stopped.");
            }

            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "Core bootstrap completed successfully.");
            bootstrapProgressController.completeNormally();
            ProcessingResult.success(LogStatus.MESSAGE, "<=== L0 CORE LAYER LOGS ENDS HERE ===>");
            return ProcessingResult.success(LogStatus.MESSAGE, "Core bootstrap completed successfully.", true);
        }
        catch (Exception e) {
            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Exception while starting core.");

            if (bootstrapProgressController != null)
                bootstrapProgressController.completeFailed();

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting core.", e);
        }
    }
}
