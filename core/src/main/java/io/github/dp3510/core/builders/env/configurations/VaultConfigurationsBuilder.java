package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.VaultConfigurations;

public class VaultConfigurationsBuilder {

    private final Environment environment;

    public VaultConfigurationsBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public VaultConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private static final String DEFAULT_VAULT_PROTOCOL = "https";
    private static final String DEFAULT_VAULT_HOST = "not-set";
    private static final int DEFAULT_VAULT_PORT = 8200;

    private boolean isSupportedProtocol(
        String protocol
    ) {
        return "http".equalsIgnoreCase(protocol) || "https".equalsIgnoreCase(protocol);
    }

    private VaultConfigurations tryToBuild() {
        ProcessingResult<Boolean> vaultUseResult = environment.parseBoolean("VAULT_USE", false);

        ProcessingResult<String> vaultProtocolResult = environment.parseString("VAULT_PROTOCOL", DEFAULT_VAULT_PROTOCOL);
        ProcessingResult<Integer> vaultPortResult = environment.parsePort("VAULT_PORT", DEFAULT_VAULT_PORT);

        if (!vaultUseResult.getSuccess() ||
            !vaultProtocolResult.getSuccess() ||
            !vaultPortResult.getSuccess()
        )
            return null;

        if (!isSupportedProtocol(vaultProtocolResult.getData())) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [VAULT_PROTOCOL] must be [http] or [https].");
            return null;
        }

        if (!vaultUseResult.getData()) {
            return new VaultConfigurations(
                false,
                vaultProtocolResult.getData().toLowerCase(),
                DEFAULT_VAULT_HOST,
                vaultPortResult.getData()
            );
        }

        ProcessingResult<String> vaultHostResult = environment.parseString("VAULT_HOST");

        if (!vaultHostResult.getSuccess())
            return null;

        return new VaultConfigurations(
            true,
            vaultProtocolResult.getData().toLowerCase(),
            vaultHostResult.getData(),
            vaultPortResult.getData()
        );
    }

    public ProcessingResult<VaultConfigurations> processing() {
        try {
            VaultConfigurations VAULT_CONFIGURATIONS = tryToBuild();

            if (VAULT_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the VAULT_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "The VAULT_CONFIGURATIONS module was built successfully.", VAULT_CONFIGURATIONS);

        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the VAULT_CONFIGURATIONS module.", e);
        }
    }
}
