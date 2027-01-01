package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.Map;
// spring
// own
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.VaultModule;

public class VaultModuleBuilder implements LxBuildableInt<VaultModule> {

    private final LxVariablesInt variables;

    public VaultModuleBuilder() {
        this.variables = ModuleManager.getVariables();
    }

    public VaultModuleBuilder(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
    }

    private static final String DEFAULT_VAULT_PROTOCOL = "https";
    private static final String DEFAULT_VAULT_HOST = "not-set";
    private static final int DEFAULT_VAULT_PORT = 8200;

    private boolean isSupportedProtocol(
        String protocol
    ) {
        return "http".equalsIgnoreCase(protocol) || "https".equalsIgnoreCase(protocol);
    }

    private VaultModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = variables.parseBoolean("VAULT_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new VaultModuleBuilder(VariablesModule.of(Map.of())).tryToBuild();

        ProcessingResult<Boolean> vaultUseResult = variables.parseBoolean("VAULT_MODULE_USE", false);

        ProcessingResult<String> vaultProtocolResult = variables.parseString("VAULT_MODULE_PROTOCOL", DEFAULT_VAULT_PROTOCOL);
        ProcessingResult<Integer> vaultPortResult = variables.parsePort("VAULT_MODULE_PORT", DEFAULT_VAULT_PORT);

        if (!vaultUseResult.getSuccess() ||
            !vaultProtocolResult.getSuccess() ||
            !vaultPortResult.getSuccess()
        )
            return null;

        if (!isSupportedProtocol(vaultProtocolResult.getData())) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [VAULT_MODULE_PROTOCOL] must be [http] or [https].");
            return null;
        }

        if (!vaultUseResult.getData()) {
            return new VaultModule(
                false,
                vaultProtocolResult.getData().toLowerCase(),
                DEFAULT_VAULT_HOST,
                vaultPortResult.getData()
            );
        }

        ProcessingResult<String> vaultHostResult = variables.parseString("VAULT_MODULE_HOST");

        if (!vaultHostResult.getSuccess())
            return null;

        return new VaultModule(
            true,
            vaultProtocolResult.getData().toLowerCase(),
            vaultHostResult.getData(),
            vaultPortResult.getData()
        );
    }

    @Override
    public ProcessingResult<VaultModule> build() {
        try {
            VaultModule VAULT_MODULE = tryToBuild();

            if (VAULT_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the VAULT_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The VAULT_MODULE module was built successfully.", VAULT_MODULE);

        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the VAULT_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<VaultModule> buildDefaultPreset() {
        try {
            return new VaultModuleBuilder(VariablesModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the VAULT_MODULE module.", e);
        }
    }
}
