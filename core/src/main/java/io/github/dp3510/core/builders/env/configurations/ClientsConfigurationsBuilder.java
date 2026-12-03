package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.configs.ClientsConfigurations;

public class ClientsConfigurationsBuilder {

    private final Environment environment;

    public ClientsConfigurationsBuilder() {
        this.environment = Environment.system();
    }

    public ClientsConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? Environment.system() : environment;
    }

    private static final long DEFAULT_CONNECTION_TIMEOUT_MS = 5000;
    private static final long DEFAULT_REQUEST_TIMEOUT_MS = 30000;
    private static final String DEFAULT_TLS_VERSION = "TLSv1.3";

    private boolean isSupportedTlsVersion(
        String tlsVersion
    ) {
        return "TLSv1.2".equals(tlsVersion) || "TLSv1.3".equals(tlsVersion);
    }

    private boolean validateTlsVersion(
        String variableName,
        String tlsVersion
    ) {
        if (isSupportedTlsVersion(tlsVersion))
            return true;

        ProcessingResult.error(LogStatus.ERROR, "Variable [" + variableName + "] must be [TLSv1.2] or [TLSv1.3].");
        return false;
    }

    private boolean validatePositiveLong(
        String variableName,
        long value
    ) {
        if (value > 0)
            return true;

        ProcessingResult.error(LogStatus.ERROR, "Variable [" + variableName + "] must be greater than zero.");
        return false;
    }

    private ClientsConfigurations tryToBuild() {

        ProcessingResult<Long> customHttpClientConnectionTimeOutMsResult =
        Parse.toLong("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", environment.get("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"), DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> customHttpClientTlsVersionResult =
        Parse.toString("CUSTOM_HTTP_CLIENT_TLS_VERSION", environment.get("CUSTOM_HTTP_CLIENT_TLS_VERSION"), DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildCustomHttpClientResult =
        Parse.toBoolean("BUILD_CUSTOM_HTTP_CLIENT", environment.get("BUILD_CUSTOM_HTTP_CLIENT"), false);

        ProcessingResult<Long> defaultHttpClientConnectionTimeOutMsResult =
        Parse.toLong("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", environment.get("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"), DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> defaultHttpClientTlsVersionResult =
        Parse.toString("DEFAULT_HTTP_CLIENT_TLS_VERSION", environment.get("DEFAULT_HTTP_CLIENT_TLS_VERSION"), DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildDefaultHttpClientResult =
        Parse.toBoolean("BUILD_DEFAULT_HTTP_CLIENT", environment.get("BUILD_DEFAULT_HTTP_CLIENT"), true);

        ProcessingResult<Long> trustEveryOneHttpClientConnectionTimeOutMsResult =
        Parse.toLong("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", environment.get("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"), DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> trustEveryOneHttpClientTlsVersionResult =
        Parse.toString("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", environment.get("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION"), DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildTrustEveryOneHttpClientResult =
        Parse.toBoolean("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", environment.get("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT"), false);

        ProcessingResult<Long> httpRequestsTimeOutMsResult =
        Parse.toLong("HTTP_REQUESTS_TIME_OUT_MS", environment.get("HTTP_REQUESTS_TIME_OUT_MS"), DEFAULT_REQUEST_TIMEOUT_MS);

        if (!customHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !customHttpClientTlsVersionResult.getSuccess() ||
            !buildCustomHttpClientResult.getSuccess() ||

            !defaultHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !defaultHttpClientTlsVersionResult.getSuccess() ||
            !buildDefaultHttpClientResult.getSuccess() ||

            !trustEveryOneHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !trustEveryOneHttpClientTlsVersionResult.getSuccess() ||
            !buildTrustEveryOneHttpClientResult.getSuccess() ||

            !httpRequestsTimeOutMsResult.getSuccess()
        )
            return null;

        if (!validatePositiveLong("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", customHttpClientConnectionTimeOutMsResult.getData()))
            return null;
        if (!validatePositiveLong("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", defaultHttpClientConnectionTimeOutMsResult.getData()))
            return null;
        if (!validatePositiveLong("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", trustEveryOneHttpClientConnectionTimeOutMsResult.getData()))
            return null;
        if (!validatePositiveLong("HTTP_REQUESTS_TIME_OUT_MS", httpRequestsTimeOutMsResult.getData()))
            return null;

        if (!validateTlsVersion("CUSTOM_HTTP_CLIENT_TLS_VERSION", customHttpClientTlsVersionResult.getData()))
            return null;
        if (!validateTlsVersion("DEFAULT_HTTP_CLIENT_TLS_VERSION", defaultHttpClientTlsVersionResult.getData()))
            return null;
        if (!validateTlsVersion("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", trustEveryOneHttpClientTlsVersionResult.getData()))
            return null;

        return new ClientsConfigurations(
            customHttpClientConnectionTimeOutMsResult.getData(),
            customHttpClientTlsVersionResult.getData(),
            buildCustomHttpClientResult.getData(),

            defaultHttpClientConnectionTimeOutMsResult.getData(),
            defaultHttpClientTlsVersionResult.getData(),
            buildDefaultHttpClientResult.getData(),

            trustEveryOneHttpClientConnectionTimeOutMsResult.getData(),
            trustEveryOneHttpClientTlsVersionResult.getData(),
            buildTrustEveryOneHttpClientResult.getData(),

            httpRequestsTimeOutMsResult.getData()
        );
    }

    public ProcessingResult<ClientsConfigurations> processing() {
        try {
            ClientsConfigurations CLIENTS_CONFIGURATIONS = tryToBuild();

            if (CLIENTS_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build CLIENTS_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "CLIENTS_CONFIGURATIONS module was built successfully.", CLIENTS_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CLIENTS_CONFIGURATIONS module.", e);
        }
    }
}
