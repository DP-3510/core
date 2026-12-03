package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.configs.VaultConfigurations;

public class VaultConfigurationsBuilder {

    private final Environment environment;

    public VaultConfigurationsBuilder() {
        this.environment = Environment.system();
    }

    public VaultConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? Environment.system() : environment;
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
        ProcessingResult<Boolean> vaultUseResult = Parse.toBoolean("VAULT_USE", environment.get("VAULT_USE"), false);

        ProcessingResult<String> vaultProtocolResult = Parse.toString("VAULT_PROTOCOL", environment.get("VAULT_PROTOCOL"), DEFAULT_VAULT_PROTOCOL);
        ProcessingResult<Integer> vaultPortResult = Parse.toPort("VAULT_PORT", environment.get("VAULT_PORT"), DEFAULT_VAULT_PORT);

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

        ProcessingResult<String> vaultHostResult = Parse.toString("VAULT_HOST", environment.get("VAULT_HOST"));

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
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build VAULT_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "VAULT_CONFIGURATIONS module was built successfully.", VAULT_CONFIGURATIONS);

        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building VAULT_CONFIGURATIONS module.", e);
        }
    }
}
