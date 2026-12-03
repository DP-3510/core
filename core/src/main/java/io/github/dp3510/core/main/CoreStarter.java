package io.github.dp3510.core.main;
// java
// mvn
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.loaders.DataLoadController;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.builders.ModuleBuilderController;

public class CoreStarter {

    private final String APP_VERSION;
    private final Environment environment;

    public CoreStarter() {
        this.APP_VERSION = null;
        this.environment = Environment.system();
    }

    public CoreStarter(
        String appVersion
    ) {
        this(appVersion, Environment.system());
    }

    public CoreStarter(
        String appVersion,
        Environment environment
    ) {
        this.APP_VERSION = appVersion;
        this.environment = environment == null ? Environment.system() : environment;

        if (appVersion != null)
            ModuleManager.setAppVersion(appVersion);
    }

    public String getAppVersion() { return this.APP_VERSION; }
    public Environment getEnvironment() { return this.environment; }

    public ProcessingResult<Boolean> processing() {
        try {
            ModuleBuilderController moduleBuilderController = new ModuleBuilderController();

            ProcessingResult<Boolean> basicConfigurationsResult = moduleBuilderController.buildBasicConfigModules(environment);
            ProcessingResult<Boolean> basicToolsResult = moduleBuilderController.buildBasicTools();

            if (!basicConfigurationsResult.getSuccess() || !basicToolsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building basic modules.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building basic modules. Core startup was stopped.");
            }

            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.BASIC_STARTED, "Core basic bootstrap completed.");

            ProcessingResult.success(LogStatus.MESSAGE, "<=== L0 CORE STARTED ===>");

            if (!ModuleManager.getMainConfigurations().CORE_AUTO_START)
                return ProcessingResult.success(LogStatus.MESSAGE, "Core basic bootstrap completed. Full bootstrap is disabled.", true);

            ProcessingResult<Boolean> additionalConfigurationsResult = moduleBuilderController.buildAdditionalConfigModules(environment);
            if (!additionalConfigurationsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building additional configuration modules.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building additional configuration modules. Core startup was stopped.");
            }

            DataLoadController dataLoadController = new DataLoadController();
            ProcessingResult<Boolean> envSecretsResult = dataLoadController.loadEnvSecrets();
            if (!envSecretsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while loading environment secrets.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while loading environment secrets. Core startup was stopped.");
            }

            ProcessingResult<Boolean> defaultHttpClientResult = moduleBuilderController.buildDefaultHttpClient();
            if (!defaultHttpClientResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT. Core startup was stopped.");
            }

            ProcessingResult<Boolean> trustEveryOneHttpClientResult = moduleBuilderController.buildTrustEveryOneHttpClient();
            if (!trustEveryOneHttpClientResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT. Core startup was stopped.");
            }

            ProcessingResult<Boolean> remoteSecretsResult = dataLoadController.loadRemoteSecrets();
            if (!remoteSecretsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while loading remote secrets.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while loading remote secrets. Core startup was stopped.");
            }

            ProcessingResult<Boolean> httpClientsResult = moduleBuilderController.buildHttpClients();
            if (!httpClientsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building configured HTTP clients.");
                return ProcessingResult.error(LogStatus.ERROR, "Core bootstrap failed while building configured HTTP clients. Core startup was stopped.");
            }

            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "Core bootstrap completed successfully.");
            ProcessingResult.success(LogStatus.MESSAGE, "<=== L0 CORE LAYER LOGS ENDS HERE ===>");
            return ProcessingResult.success(LogStatus.MESSAGE, "Core bootstrap completed successfully.", true);
        }
        catch (Exception e) {
            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Exception while starting core.");
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting core.", e);
        }
    }
}
