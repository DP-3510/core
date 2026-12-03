package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.configs.NetworkConfigurations;

public class NetworkConfigurationsBuilder {

    private final Environment environment;

    public NetworkConfigurationsBuilder() {
        this.environment = Environment.system();
    }

    public NetworkConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? Environment.system() : environment;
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

    private NetworkConfigurations buildDisabledSslConfigurations(
        int appPort,
        String sslContextName,
        String tlsVersion,
        boolean mtlsEnabled
    ) {
        return new NetworkConfigurations(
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

    private NetworkConfigurations tryToBuild() {

        ProcessingResult<Integer> appPortResult = Parse.toPort("APP_PORT", environment.get("APP_PORT"), DEFAULT_APP_PORT);
        ProcessingResult<Boolean> sslEnabledResult = Parse.toBoolean("SSL_ENABLED", environment.get("SSL_ENABLED"), false);

        ProcessingResult<String> sslContextNameResult = Parse.toString("SSL_CONTEXT_NAME", environment.get("SSL_CONTEXT_NAME"), DEFAULT_SSL_CONTEXT_NAME);

        ProcessingResult<String> tlsVersionResult = Parse.toString("TLS_VERSION", environment.get("TLS_VERSION"), DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> mtlsEnabledResult = Parse.toBoolean("mTLS_ENABLED", environment.get("mTLS_ENABLED"), false);

        if (!appPortResult.getSuccess() ||
            !sslEnabledResult.getSuccess() ||
            !sslContextNameResult.getSuccess() ||
            !tlsVersionResult.getSuccess() ||
            !mtlsEnabledResult.getSuccess()
        )
            return null;

        if (!isSupportedTlsVersion(tlsVersionResult.getData())) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TLS_VERSION] must be [TLSv1.2] or [TLSv1.3].");
            return null;
        }

        if (!sslEnabledResult.getData()) {
            return buildDisabledSslConfigurations(
                appPortResult.getData(),
                sslContextNameResult.getData(),
                tlsVersionResult.getData(),
                mtlsEnabledResult.getData()
            );
        }

        ProcessingResult<String> keyStorePathResult = Parse.toString("KEY_STORE_PATH", environment.get("KEY_STORE_PATH"));
        ProcessingResult<String> keyStoreTypeResult = Parse.toString("KEY_STORE_TYPE", environment.get("KEY_STORE_TYPE"), "PKCS12");

        ProcessingResult<String> trustStorePathResult = Parse.toString("TRUST_STORE_PATH", environment.get("TRUST_STORE_PATH"));
        ProcessingResult<String> trustStoreTypeResult = Parse.toString("TRUST_STORE_TYPE", environment.get("TRUST_STORE_TYPE"), "PKCS12");

        ProcessingResult<String> keyStoreAliasResult = Parse.toString("KEY_STORE_ALIAS", environment.get("KEY_STORE_ALIAS"));

        if (keyStorePathResult.getSuccess() &&
            keyStoreTypeResult.getSuccess() &&

            trustStorePathResult.getSuccess() &&
            trustStoreTypeResult.getSuccess() &&

            keyStoreAliasResult.getSuccess()
        ) {
            return new NetworkConfigurations(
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

    public ProcessingResult<NetworkConfigurations> processing() {
        try {
            NetworkConfigurations NETWORK_CONFIGURATIONS = tryToBuild();

            if (NETWORK_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build NETWORK_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "NETWORK_CONFIGURATIONS module was built successfully.", NETWORK_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building NETWORK_CONFIGURATIONS module.", e);
        }
    }
}
