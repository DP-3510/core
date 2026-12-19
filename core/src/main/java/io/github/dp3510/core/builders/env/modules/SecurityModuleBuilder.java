package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.SecurityModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class SecurityModuleBuilder implements LxBuildableInt<SecurityModule> {

    // VARIABLES
    private static final int MIN_SECRET_LENGTH_CHARS = 16;

    private final LxEnvironmentInt environment;

    // CONSTRUCTORS
    public SecurityModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public SecurityModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        int tokenSecretLengthChars,
        int tokenIdGenerationAttempts
    ) {
        if (tokenSecretLengthChars < MIN_SECRET_LENGTH_CHARS) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [SECURITY_TOKEN_SECRET_LENGTH_CHARS] must be greater than or equal to [" + MIN_SECRET_LENGTH_CHARS + "].");
            return false;
        }

        if (tokenIdGenerationAttempts < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [SECURITY_TOKEN_ID_GENERATION_ATTEMPTS] must be greater than or equal to [1].");
            return false;
        }

        return true;
    }

    // IMPL
    private SecurityModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("SECURITY_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new SecurityModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<Integer> tokenSecretLengthCharsResult = environment.parseInt("SECURITY_TOKEN_SECRET_LENGTH_CHARS", 32);
        ProcessingResult<Integer> tokenIdGenerationAttemptsResult = environment.parseInt("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", 16);

        if (!tokenSecretLengthCharsResult.getSuccess() ||
            !tokenIdGenerationAttemptsResult.getSuccess()
        )
            return null;

        if (!validateInputArgs(
            tokenSecretLengthCharsResult.getData(),
            tokenIdGenerationAttemptsResult.getData()
        ))
            return null;

        return new SecurityModule(
            tokenSecretLengthCharsResult.getData(),
            tokenIdGenerationAttemptsResult.getData()
        );
    }

    @Override
    public ProcessingResult<SecurityModule> build() {
        try {
            SecurityModule SECURITY_MODULE = tryToBuild();
            if (SECURITY_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the security module.");

            return ProcessingResult.success(LogStatus.INFO, "The security module was built successfully.", SECURITY_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the security module.", e);
        }
    }

    @Override
    public ProcessingResult<SecurityModule> buildDefaultPreset() {
        try {
            return new SecurityModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the security module.", e);
        }
    }
}
