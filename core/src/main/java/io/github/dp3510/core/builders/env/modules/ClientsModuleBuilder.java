package io.github.dp3510.core.builders.env.modules;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ClientsModule;

public class ClientsModuleBuilder implements LxBuildableInt<ClientsModule> {

    private final LxEnvironmentInt environment;

    public ClientsModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public ClientsModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private static final long DEFAULT_CONNECTION_TIMEOUT_MS = 5000;
    private static final long DEFAULT_REQUEST_TIMEOUT_MS = 30000;
    private static final long DEFAULT_MAX_RESPONSE_BODY_BYTES = ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;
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

    private ClientsModule tryToBuild() {

        ProcessingResult<Long> customHttpClientConnectionTimeOutMsResult =
        environment.parseLong("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> customHttpClientTlsVersionResult =
        environment.parseString("CUSTOM_HTTP_CLIENT_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildCustomHttpClientResult =
        environment.parseBoolean("BUILD_CUSTOM_HTTP_CLIENT", false);

        ProcessingResult<Long> defaultHttpClientConnectionTimeOutMsResult =
        environment.parseLong("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> defaultHttpClientTlsVersionResult =
        environment.parseString("DEFAULT_HTTP_CLIENT_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildDefaultHttpClientResult =
        environment.parseBoolean("BUILD_DEFAULT_HTTP_CLIENT", true);

        ProcessingResult<Long> trustEveryOneHttpClientConnectionTimeOutMsResult =
        environment.parseLong("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> trustEveryOneHttpClientTlsVersionResult =
        environment.parseString("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildTrustEveryOneHttpClientResult =
        environment.parseBoolean("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", false);

        ProcessingResult<Long> httpRequestsTimeOutMsResult =
        environment.parseLong("HTTP_REQUESTS_TIME_OUT_MS", DEFAULT_REQUEST_TIMEOUT_MS);
        ProcessingResult<Long> httpResponseMaxBodyBytesResult =
        environment.parseLong("HTTP_RESPONSE_MAX_BODY_BYTES", DEFAULT_MAX_RESPONSE_BODY_BYTES);

        if (!customHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !customHttpClientTlsVersionResult.getSuccess() ||
            !buildCustomHttpClientResult.getSuccess() ||

            !defaultHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !defaultHttpClientTlsVersionResult.getSuccess() ||
            !buildDefaultHttpClientResult.getSuccess() ||

            !trustEveryOneHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !trustEveryOneHttpClientTlsVersionResult.getSuccess() ||
            !buildTrustEveryOneHttpClientResult.getSuccess() ||

            !httpRequestsTimeOutMsResult.getSuccess() ||
            !httpResponseMaxBodyBytesResult.getSuccess()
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
        if (!validatePositiveLong("HTTP_RESPONSE_MAX_BODY_BYTES", httpResponseMaxBodyBytesResult.getData()))
            return null;

        if (!validateTlsVersion("CUSTOM_HTTP_CLIENT_TLS_VERSION", customHttpClientTlsVersionResult.getData()))
            return null;
        if (!validateTlsVersion("DEFAULT_HTTP_CLIENT_TLS_VERSION", defaultHttpClientTlsVersionResult.getData()))
            return null;
        if (!validateTlsVersion("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", trustEveryOneHttpClientTlsVersionResult.getData()))
            return null;

        return new ClientsModule(
            customHttpClientConnectionTimeOutMsResult.getData(),
            customHttpClientTlsVersionResult.getData(),
            buildCustomHttpClientResult.getData(),

            defaultHttpClientConnectionTimeOutMsResult.getData(),
            defaultHttpClientTlsVersionResult.getData(),
            buildDefaultHttpClientResult.getData(),

            trustEveryOneHttpClientConnectionTimeOutMsResult.getData(),
            trustEveryOneHttpClientTlsVersionResult.getData(),
            buildTrustEveryOneHttpClientResult.getData(),

            httpRequestsTimeOutMsResult.getData(),
            httpResponseMaxBodyBytesResult.getData()
        );
    }

    @Override
    public ProcessingResult<ClientsModule> build() {
        try {
            ClientsModule CLIENTS_MODULE = tryToBuild();

            if (CLIENTS_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the CLIENTS_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The CLIENTS_MODULE module was built successfully.", CLIENTS_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the CLIENTS_MODULE module.", e);
        }
    }
}
