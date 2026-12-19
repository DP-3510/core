package io.github.dp3510.core.builders.env.modules;
// java
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
// spring
// own
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.network.NetworkRequestStage;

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
    private static final long DEFAULT_AGGREGATE_MAX_BODY_BYTES = ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;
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

    private boolean validateNonNegativeLong(
        String variableName,
        long value
    ) {
        if (value >= 0)
            return true;

        ProcessingResult.error(LogStatus.ERROR, "Variable [" + variableName + "] must be greater than or equal to zero.");
        return false;
    }

    // the stage allowlist accepts NetworkRequestStage tags case-insensitively
    // ("tls-handshake" or "TLS_HANDSHAKE"); an empty value means every classified
    // failure stage stays retryable, which is the historical behavior
    private Set<String> parseRetryableFailureStages(
        String value
    ) {
        try {
            Set<String> stages = new HashSet<>();
            if (value == null || value.isBlank())
                return stages;

            String[] tokens = value.split(",");
            for (int i = 0; i < tokens.length; i++) {
                String tag = tokens[i].trim().toLowerCase().replace('_', '-');
                if (tag.isEmpty())
                    continue;

                boolean known = false;
                NetworkRequestStage[] allStages = NetworkRequestStage.values();
                for (int j = 0; j < allStages.length; j++) {
                    if (allStages[j].getTag().equals(tag)) {
                        known = true;
                        break;
                    }
                }
                if (!known) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES] contains an unknown stage tag [" + tag + "].");
                    return null;
                }

                stages.add(tag);
            }

            return stages;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing variable [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES].", e);
            return null;
        }
    }

    private ClientsModule tryToBuild() {

        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("CLIENTS_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new ClientsModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<Long> customHttpClientConnectionTimeOutMsResult =
        environment.parseLong("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> customHttpClientTlsVersionResult =
        environment.parseString("CUSTOM_HTTP_CLIENT_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildCustomHttpClientResult =
        environment.parseBoolean("BUILD_CUSTOM_HTTP_CLIENT", false);
        ProcessingResult<Boolean> customHttpClientFallbackEnabledResult =
        environment.parseBoolean("CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED", true);

        ProcessingResult<Long> defaultHttpClientConnectionTimeOutMsResult =
        environment.parseLong("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> defaultHttpClientTlsVersionResult =
        environment.parseString("DEFAULT_HTTP_CLIENT_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildDefaultHttpClientResult =
        environment.parseBoolean("BUILD_DEFAULT_HTTP_CLIENT", true);
        ProcessingResult<Boolean> defaultHttpClientFallbackEnabledResult =
        environment.parseBoolean("DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED", true);

        ProcessingResult<Long> trustEveryOneHttpClientConnectionTimeOutMsResult =
        environment.parseLong("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", DEFAULT_CONNECTION_TIMEOUT_MS);
        ProcessingResult<String> trustEveryOneHttpClientTlsVersionResult =
        environment.parseString("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", DEFAULT_TLS_VERSION);
        ProcessingResult<Boolean> buildTrustEveryOneHttpClientResult =
        environment.parseBoolean("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", false);
        ProcessingResult<Boolean> trustEveryOneHttpClientFallbackEnabledResult =
        environment.parseBoolean("TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED", false);
        // SEC-001: second explicit opt-in for the insecure trust-all client;
        // core has no production-environment indicator, so the build refuses
        // unless BOTH BUILD_TRUST_EVERY_ONE_HTTP_CLIENT and this override are true
        ProcessingResult<Boolean> trustEveryOneHttpClientOverrideResult =
        environment.parseBoolean("TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE", false);

        ProcessingResult<Long> httpRequestsTimeOutMsResult =
        environment.parseLong("HTTP_REQUESTS_TIME_OUT_MS", DEFAULT_REQUEST_TIMEOUT_MS);
        ProcessingResult<Long> httpResponseMaxBodyBytesResult =
        environment.parseBytes("HTTP_RESPONSE_MAX_BODY_BYTES", DEFAULT_MAX_RESPONSE_BODY_BYTES);
        ProcessingResult<Long> httpResponseAggregateMaxBodyBytesResult =
        environment.parseBytes("HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES", DEFAULT_AGGREGATE_MAX_BODY_BYTES);

        ProcessingResult<Long> httpRequestsRetryDelayMsResult =
        environment.parseLong("HTTP_REQUESTS_RETRY_DELAY_MS", 0);
        ProcessingResult<Long> httpRequestsRetryBackoffBaseMsResult =
        environment.parseLong("HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS", 0);
        ProcessingResult<Long> httpRequestsRetryBackoffMaxMsResult =
        environment.parseLong("HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS", 0);
        ProcessingResult<Long> httpRequestsRetryJitterMsResult =
        environment.parseLong("HTTP_REQUESTS_RETRY_JITTER_MS", 0);
        ProcessingResult<String> httpRequestsRetryableFailureStagesResult =
        environment.parseString("HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES", "");
        // audit F-02 / BUG-002: explicit opt-in to retry non-idempotent
        // methods; default false keeps POST-like requests single-attempt
        ProcessingResult<Boolean> httpRequestsRetryNonIdempotentMethodsResult =
        environment.parseBoolean("HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS", false);
        // audit F-02 / BUG-004: bounded shared pool size for streaming
        // response-body readers; default keeps 4 concurrent readers
        ProcessingResult<Long> httpBodyReaderPoolSizeResult =
        environment.parseLong("HTTP_BODY_READER_POOL_SIZE", ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE);
        // audit F-28: bounded backlog for the shared body-reader executor
        // queue plus opt-in bounded backpressure while the queue is full
        ProcessingResult<Long> httpBodyReaderQueueCapacityResult =
        environment.parseLong("HTTP_BODY_READER_QUEUE_CAPACITY", ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY);
        ProcessingResult<Boolean> httpBodyReaderWaitEnabledResult =
        environment.parseBoolean("HTTP_BODY_READER_WAIT_ENABLED", false);
        ProcessingResult<Long> httpBodyReaderWaitMillisResult =
        environment.parseLong("HTTP_BODY_READER_WAIT_MILLIS", 0);

        if (!customHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !customHttpClientTlsVersionResult.getSuccess() ||
            !buildCustomHttpClientResult.getSuccess() ||
            !customHttpClientFallbackEnabledResult.getSuccess() ||

            !defaultHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !defaultHttpClientTlsVersionResult.getSuccess() ||
            !buildDefaultHttpClientResult.getSuccess() ||
            !defaultHttpClientFallbackEnabledResult.getSuccess() ||

            !trustEveryOneHttpClientConnectionTimeOutMsResult.getSuccess() ||
            !trustEveryOneHttpClientTlsVersionResult.getSuccess() ||
            !buildTrustEveryOneHttpClientResult.getSuccess() ||
            !trustEveryOneHttpClientFallbackEnabledResult.getSuccess() ||
            !trustEveryOneHttpClientOverrideResult.getSuccess() ||

            !httpRequestsTimeOutMsResult.getSuccess() ||
            !httpResponseMaxBodyBytesResult.getSuccess() ||
            !httpResponseAggregateMaxBodyBytesResult.getSuccess() ||

            !httpRequestsRetryDelayMsResult.getSuccess() ||
            !httpRequestsRetryBackoffBaseMsResult.getSuccess() ||
            !httpRequestsRetryBackoffMaxMsResult.getSuccess() ||
            !httpRequestsRetryJitterMsResult.getSuccess() ||
            !httpRequestsRetryableFailureStagesResult.getSuccess() ||
            !httpRequestsRetryNonIdempotentMethodsResult.getSuccess() ||
            !httpBodyReaderPoolSizeResult.getSuccess() ||
            !httpBodyReaderQueueCapacityResult.getSuccess() ||
            !httpBodyReaderWaitEnabledResult.getSuccess() ||
            !httpBodyReaderWaitMillisResult.getSuccess()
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
        if (!validatePositiveLong("HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES", httpResponseAggregateMaxBodyBytesResult.getData()))
            return null;

        if (!validateNonNegativeLong("HTTP_REQUESTS_RETRY_DELAY_MS", httpRequestsRetryDelayMsResult.getData()))
            return null;
        if (!validateNonNegativeLong("HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS", httpRequestsRetryBackoffBaseMsResult.getData()))
            return null;
        if (!validateNonNegativeLong("HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS", httpRequestsRetryBackoffMaxMsResult.getData()))
            return null;
        if (!validateNonNegativeLong("HTTP_REQUESTS_RETRY_JITTER_MS", httpRequestsRetryJitterMsResult.getData()))
            return null;
        if (!validatePositiveLong("HTTP_BODY_READER_POOL_SIZE", httpBodyReaderPoolSizeResult.getData()))
            return null;
        if (!validatePositiveLong("HTTP_BODY_READER_QUEUE_CAPACITY", httpBodyReaderQueueCapacityResult.getData()))
            return null;
        if (httpBodyReaderQueueCapacityResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_BODY_READER_QUEUE_CAPACITY] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validateNonNegativeLong("HTTP_BODY_READER_WAIT_MILLIS", httpBodyReaderWaitMillisResult.getData()))
            return null;

        if (!validateTlsVersion("CUSTOM_HTTP_CLIENT_TLS_VERSION", customHttpClientTlsVersionResult.getData()))
            return null;
        if (!validateTlsVersion("DEFAULT_HTTP_CLIENT_TLS_VERSION", defaultHttpClientTlsVersionResult.getData()))
            return null;
        if (!validateTlsVersion("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", trustEveryOneHttpClientTlsVersionResult.getData()))
            return null;

        Set<String> retryableFailureStages =
        parseRetryableFailureStages(httpRequestsRetryableFailureStagesResult.getData());
        if (retryableFailureStages == null)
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
            httpResponseMaxBodyBytesResult.getData(),

            customHttpClientFallbackEnabledResult.getData(),
            defaultHttpClientFallbackEnabledResult.getData(),
            trustEveryOneHttpClientFallbackEnabledResult.getData(),

            httpRequestsRetryDelayMsResult.getData(),
            httpRequestsRetryBackoffBaseMsResult.getData(),
            httpRequestsRetryBackoffMaxMsResult.getData(),
            httpRequestsRetryJitterMsResult.getData(),
            retryableFailureStages,

            httpResponseAggregateMaxBodyBytesResult.getData(),

            trustEveryOneHttpClientOverrideResult.getData(),

            httpRequestsRetryNonIdempotentMethodsResult.getData(),
            httpBodyReaderPoolSizeResult.getData(),

            (int) httpBodyReaderQueueCapacityResult.getData().longValue(),
            httpBodyReaderWaitEnabledResult.getData(),
            httpBodyReaderWaitMillisResult.getData()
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

    @Override
    public ProcessingResult<ClientsModule> buildDefaultPreset() {
        try {
            return new ClientsModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the CLIENTS_MODULE module.", e);
        }
    }
}
