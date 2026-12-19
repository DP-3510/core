package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Locale;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RootProtectionModuleBuilder implements LxBuildableInt<RootProtectionModule> {

    private final LxEnvironmentInt environment;

    public RootProtectionModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public RootProtectionModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        String protectionMode,
        int protectionMaxActiveTokens
    ) {
        if (protectionMode == null) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [ROOT_PROTECTION_MODE] must be [STRICT_PROTECTION] or [DYNAMIC_ACCESS].");
            return false;
        }

        if (protectionMaxActiveTokens < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [ROOT_PROTECTION_MAX_ACTIVE_TOKENS] must be greater than or equal to [1].");
            return false;
        }

        return true;
    }

    private String resolveProtectionMode(
        String protectionMode
    ) {
        if (protectionMode == null)
            return null;

        try {
            return RootProtectionMode.valueOf(protectionMode.trim().toUpperCase(Locale.ROOT)).name();
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private RootProtectionModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("ROOT_PROTECTION_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new RootProtectionModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<String> protectionModeResult = environment.parseString("ROOT_PROTECTION_MODE", "STRICT_PROTECTION");
        ProcessingResult<Integer> protectionMaxActiveTokensResult = environment.parseInt("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", 8);

        if (!protectionModeResult.getSuccess() ||
            !protectionMaxActiveTokensResult.getSuccess()
        )
            return null;

        String protectionMode = resolveProtectionMode(protectionModeResult.getData());

        if (!validateInputArgs(
            protectionMode,
            protectionMaxActiveTokensResult.getData()
        ))
            return null;

        return new RootProtectionModule(
            protectionMode,
            protectionMaxActiveTokensResult.getData()
        );
    }

    @Override
    public ProcessingResult<RootProtectionModule> build() {
        try {
            RootProtectionModule ROOT_PROTECTION_MODULE = tryToBuild();
            if (ROOT_PROTECTION_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the root protection module.");

            return ProcessingResult.success(LogStatus.INFO, "The root protection module was built successfully.", ROOT_PROTECTION_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the root protection module.", e);
        }
    }

    @Override
    public ProcessingResult<RootProtectionModule> buildDefaultPreset() {
        try {
            return new RootProtectionModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the root protection module.", e);
        }
    }
}
