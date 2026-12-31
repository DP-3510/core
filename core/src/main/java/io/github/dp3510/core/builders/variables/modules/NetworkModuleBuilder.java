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
import io.github.dp3510.core.modules.NetworkModule;

public class NetworkModuleBuilder implements LxBuildableInt<NetworkModule> {

    private final LxVariablesInt variables;

    public NetworkModuleBuilder() {
        this.variables = ModuleManager.getVariables();
    }

    public NetworkModuleBuilder(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
    }

    private static final int DEFAULT_APP_PORT = 8080;
    private static final String DEFAULT_SSL_CONTEXT_NAME = "TLS";
    private static final String DEFAULT_TLS_VERSION = "TLSv1.3";
    private static final String NOT_SET = "not-set";

    private boolean isSupportedTlsVersion(
        String tlsVersion
    ) {
        return "TLSv1.2".equals(tlsVersion) || "TLSv1.3".equals(tlsVersion);
    }

    private NetworkModule buildDisabledSslModule(
        int appPort,
        String sslContextName,
        String tlsVersion,
        boolean mtlsEnabled
    ) {
        return new NetworkModule(
            appPort,
            false,
            sslContextName,

            tlsVersion,
            mtlsEnabled,

            NOT_SET,
            NOT_SET,

            NOT_SET,
            NOT_SET,

            NOT_SET
        );
    }

    private NetworkModule tryToBuild() {

        ProcessingResult<Boolean> isCustomResult = variables.parseBoolean("NETWORK_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new NetworkModuleBuilder(VariablesModule.of(Map.of())).tryToBuild();

        ProcessingResult<Integer> appPortResult = variables.parsePort("MAIN_MODULE_APP_PORT", DEFAULT_APP_PORT);
        ProcessingResult<Boolean> sslEnabledResult = variables.parseBoolean("NETWORK_MODULE_SSL_ENABLED", false);

        ProcessingResult<String> sslContextNameResult = variables.parseString("NETWORK_MODULE_SSL_CONTEXT_NAME", DEFAULT_SSL_CONTEXT_NAME);

        ProcessingResult<String> tlsVersionResult = variables.parseString("NETWORK_MODULE_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> mtlsEnabledResult = variables.parseBoolean("NETWORK_MODULE_MTLS_ENABLED", false);

        if (!appPortResult.getSuccess() ||
            !sslEnabledResult.getSuccess() ||
            !sslContextNameResult.getSuccess() ||
            !tlsVersionResult.getSuccess() ||
            !mtlsEnabledResult.getSuccess()
        )
            return null;

        if (!isSupportedTlsVersion(tlsVersionResult.getData())) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [NETWORK_MODULE_TLS_VERSION] must be [TLSv1.2] or [TLSv1.3].");
            return null;
        }

        if (!sslEnabledResult.getData()) {
            return buildDisabledSslModule(
                appPortResult.getData(),
                sslContextNameResult.getData(),
                tlsVersionResult.getData(),
                mtlsEnabledResult.getData()
            );
        }

        ProcessingResult<String> keyStorePathResult = variables.parseString("NETWORK_MODULE_KEY_STORE_PATH");
        ProcessingResult<String> keyStoreTypeResult = variables.parseString("NETWORK_MODULE_KEY_STORE_TYPE", "PKCS12");

        ProcessingResult<String> trustStorePathResult = variables.parseString("NETWORK_MODULE_TRUST_STORE_PATH");
        ProcessingResult<String> trustStoreTypeResult = variables.parseString("NETWORK_MODULE_TRUST_STORE_TYPE", "PKCS12");

        ProcessingResult<String> keyStoreAliasResult = variables.parseString("NETWORK_MODULE_KEY_STORE_ALIAS");

        if (keyStorePathResult.getSuccess() &&
            keyStoreTypeResult.getSuccess() &&

            trustStorePathResult.getSuccess() &&
            trustStoreTypeResult.getSuccess() &&

            keyStoreAliasResult.getSuccess()
        ) {
            return new NetworkModule(
                appPortResult.getData(),
                sslEnabledResult.getData(),
                sslContextNameResult.getData(),

                tlsVersionResult.getData(),
                mtlsEnabledResult.getData(),

                keyStorePathResult.getData(),
                keyStoreTypeResult.getData(),

                trustStorePathResult.getData(),
                trustStoreTypeResult.getData(),

                keyStoreAliasResult.getData()
            );
        }
        return null;
    }

    @Override
    public ProcessingResult<NetworkModule> build() {
        try {
            NetworkModule NETWORK_MODULE = tryToBuild();

            if (NETWORK_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the NETWORK_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The NETWORK_MODULE module was built successfully.", NETWORK_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the NETWORK_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<NetworkModule> buildDefaultPreset() {
        try {
            return new NetworkModuleBuilder(VariablesModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the NETWORK_MODULE module.", e);
        }
    }
}
