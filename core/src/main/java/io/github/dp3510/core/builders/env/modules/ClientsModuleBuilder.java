package io.github.dp3510.core.builders.env.modules;
// java
import java.util.HashSet;
import java.util.LinkedHashSet;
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

    // shared OkHttp transport knob defaults — single source is ClientsModule
    private static final String DEFAULT_HTTP_CLIENT_PROTOCOLS = ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS;
    private static final long DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS = ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS;
    private static final long DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS = ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS;
    private static final long DEFAULT_HTTP_CLIENT_MAX_REQUESTS = ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS;
    private static final long DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST = ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST;
    private static final long DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE = ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE;
    private static final long DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS = ClientsModule.DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS;
    private static final long DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS = ClientsModule.DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS;
    private static final long DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS = ClientsModule.DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS;
    private static final boolean DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE = ClientsModule.DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE;
    private static final String DEFAULT_HTTP_CLIENT_REDIRECT_POLICY = ClientsModule.DEFAULT_HTTP_CLIENT_REDIRECT_POLICY;
    private static final long DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES = ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES;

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

    // HTTP_CLIENT_PROTOCOLS: comma-separated allowlist; each token must be
    // "h2" or "http/1.1" (case-insensitive). Duplicates are removed keeping
    // first-seen order and the canonical lowercase spelling is stored
    // comma-joined; the result is never empty.
    private String parseHttpClientProtocols(
        String value
    ) {
        try {
            if (value == null || value.isBlank()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_PROTOCOLS] must not be empty.");
                return null;
            }

            String[] tokens = value.split(",");
            LinkedHashSet<String> protocols = new LinkedHashSet<>();
            for (int i = 0; i < tokens.length; i++) {
                String token = tokens[i].trim().toLowerCase();
                if (token.isEmpty())
                    continue;

                if (!"h2".equals(token) && !"http/1.1".equals(token)) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_PROTOCOLS] contains an unsupported protocol [" + token + "]. Allowed values are [h2] and [http/1.1].");
                    return null;
                }

                protocols.add(token);
            }

            if (protocols.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_PROTOCOLS] must not be empty.");
                return null;
            }

            return String.join(",", protocols);
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing variable [HTTP_CLIENT_PROTOCOLS].", e);
            return null;
        }
    }

    // HTTP_CLIENT_REDIRECT_POLICY: case-insensitive allowlist stored
    // uppercase as NEVER/NORMAL/ALWAYS
    private String parseHttpClientRedirectPolicy(
        String value
    ) {
        try {
            if (value == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_REDIRECT_POLICY] must not be null.");
                return null;
            }

            String normalized = value.trim().toUpperCase();
            if ("NEVER".equals(normalized) || "NORMAL".equals(normalized) || "ALWAYS".equals(normalized))
                return normalized;

            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_REDIRECT_POLICY] must be one of [NEVER], [NORMAL] or [ALWAYS].");
            return null;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing variable [HTTP_CLIENT_REDIRECT_POLICY].", e);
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
        // lifecycle-hardening b-03: bounded drain budget for the shared
        // body-reader executor shutdown; default 5000 ms
        ProcessingResult<Long> httpBodyReaderShutdownDrainMsResult =
        environment.parseLong("HTTP_BODY_READER_SHUTDOWN_DRAIN_MS", ClientsModule.DEFAULT_HTTP_BODY_READER_SHUTDOWN_DRAIN_MS);

        // SECTION: shared OkHttp transport knobs (HTTP_CLIENT_*)
        ProcessingResult<String> httpClientProtocolsResult =
        environment.parseString("HTTP_CLIENT_PROTOCOLS", DEFAULT_HTTP_CLIENT_PROTOCOLS);
        ProcessingResult<Long> httpClientConnectionPoolMaxIdleConnectionsResult =
        environment.parseLong("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS", DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS);
        // keepAliveDuration is positive-only: OkHttp's ConnectionPool rejects
        // <= 0 (verified on okhttp-jvm 5.5.1); disable idle reuse via
        // HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS=0
        ProcessingResult<Long> httpClientConnectionPoolKeepAliveDurationMsResult =
        environment.parseLong("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS", DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS);
        ProcessingResult<Long> httpClientMaxRequestsResult =
        environment.parseLong("HTTP_CLIENT_MAX_REQUESTS", DEFAULT_HTTP_CLIENT_MAX_REQUESTS);
        ProcessingResult<Long> httpClientMaxRequestsPerHostResult =
        environment.parseLong("HTTP_CLIENT_MAX_REQUESTS_PER_HOST", DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST);
        ProcessingResult<Long> httpClientAsyncPoolSizeResult =
        environment.parseLong("HTTP_CLIENT_ASYNC_POOL_SIZE", DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE);
        ProcessingResult<Long> httpClientReadTimeoutMsResult =
        environment.parseLong("HTTP_CLIENT_READ_TIMEOUT_MS", DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS);
        ProcessingResult<Long> httpClientWriteTimeoutMsResult =
        environment.parseLong("HTTP_CLIENT_WRITE_TIMEOUT_MS", DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS);
        ProcessingResult<Long> httpClientCallTimeoutMsResult =
        environment.parseLong("HTTP_CLIENT_CALL_TIMEOUT_MS", DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS);
        ProcessingResult<Boolean> httpClientRetryOnConnectionFailureResult =
        environment.parseBoolean("HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE", DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE);
        ProcessingResult<String> httpClientRedirectPolicyResult =
        environment.parseString("HTTP_CLIENT_REDIRECT_POLICY", DEFAULT_HTTP_CLIENT_REDIRECT_POLICY);
        ProcessingResult<Long> httpClientRequestMaxBodyBytesResult =
        environment.parseLong("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES", DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);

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
            !httpBodyReaderWaitMillisResult.getSuccess() ||
            !httpBodyReaderShutdownDrainMsResult.getSuccess() ||

            !httpClientProtocolsResult.getSuccess() ||
            !httpClientConnectionPoolMaxIdleConnectionsResult.getSuccess() ||
            !httpClientConnectionPoolKeepAliveDurationMsResult.getSuccess() ||
            !httpClientMaxRequestsResult.getSuccess() ||
            !httpClientMaxRequestsPerHostResult.getSuccess() ||
            !httpClientAsyncPoolSizeResult.getSuccess() ||
            !httpClientReadTimeoutMsResult.getSuccess() ||
            !httpClientWriteTimeoutMsResult.getSuccess() ||
            !httpClientCallTimeoutMsResult.getSuccess() ||
            !httpClientRetryOnConnectionFailureResult.getSuccess() ||
            !httpClientRedirectPolicyResult.getSuccess() ||
            !httpClientRequestMaxBodyBytesResult.getSuccess()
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
        if (!validateNonNegativeLong("HTTP_BODY_READER_SHUTDOWN_DRAIN_MS", httpBodyReaderShutdownDrainMsResult.getData()))
            return null;

        // SECTION: shared OkHttp transport knob validation
        // maxIdleConnections 0 disables idle connection reuse (OkHttp accepts
        // it); keepAliveDuration is positive-only because OkHttp's
        // ConnectionPool rejects <= 0 — disable idle reuse via maxIdle=0
        if (!validateNonNegativeLong("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS", httpClientConnectionPoolMaxIdleConnectionsResult.getData()))
            return null;
        if (httpClientConnectionPoolMaxIdleConnectionsResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validatePositiveLong("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS", httpClientConnectionPoolKeepAliveDurationMsResult.getData()))
            return null;
        if (!validatePositiveLong("HTTP_CLIENT_MAX_REQUESTS", httpClientMaxRequestsResult.getData()))
            return null;
        if (httpClientMaxRequestsResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_MAX_REQUESTS] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validatePositiveLong("HTTP_CLIENT_MAX_REQUESTS_PER_HOST", httpClientMaxRequestsPerHostResult.getData()))
            return null;
        if (httpClientMaxRequestsPerHostResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_MAX_REQUESTS_PER_HOST] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validatePositiveLong("HTTP_CLIENT_ASYNC_POOL_SIZE", httpClientAsyncPoolSizeResult.getData()))
            return null;
        if (httpClientAsyncPoolSizeResult.getData() > 1024) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_ASYNC_POOL_SIZE] must not exceed [1024].");
            return null;
        }
        // OkHttp timeout millis are int-bounded internally; 0 disables
        if (!validateNonNegativeLong("HTTP_CLIENT_READ_TIMEOUT_MS", httpClientReadTimeoutMsResult.getData()))
            return null;
        if (httpClientReadTimeoutMsResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_READ_TIMEOUT_MS] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validateNonNegativeLong("HTTP_CLIENT_WRITE_TIMEOUT_MS", httpClientWriteTimeoutMsResult.getData()))
            return null;
        if (httpClientWriteTimeoutMsResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_WRITE_TIMEOUT_MS] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validateNonNegativeLong("HTTP_CLIENT_CALL_TIMEOUT_MS", httpClientCallTimeoutMsResult.getData()))
            return null;
        if (httpClientCallTimeoutMsResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_CALL_TIMEOUT_MS] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }
        if (!validatePositiveLong("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES", httpClientRequestMaxBodyBytesResult.getData()))
            return null;
        if (httpClientRequestMaxBodyBytesResult.getData() > Integer.MAX_VALUE) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [HTTP_CLIENT_REQUEST_MAX_BODY_BYTES] must not exceed [" + Integer.MAX_VALUE + "].");
            return null;
        }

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

        String httpClientProtocols =
        parseHttpClientProtocols(httpClientProtocolsResult.getData());
        if (httpClientProtocols == null)
            return null;

        String httpClientRedirectPolicy =
        parseHttpClientRedirectPolicy(httpClientRedirectPolicyResult.getData());
        if (httpClientRedirectPolicy == null)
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
            httpBodyReaderWaitMillisResult.getData(),

            httpClientProtocols,
            httpClientConnectionPoolMaxIdleConnectionsResult.getData(),
            httpClientConnectionPoolKeepAliveDurationMsResult.getData(),
            httpClientMaxRequestsResult.getData(),
            httpClientMaxRequestsPerHostResult.getData(),
            httpClientAsyncPoolSizeResult.getData(),
            httpClientReadTimeoutMsResult.getData(),
            httpClientWriteTimeoutMsResult.getData(),
            httpClientCallTimeoutMsResult.getData(),
            httpClientRetryOnConnectionFailureResult.getData(),
            httpClientRedirectPolicy,
            httpClientRequestMaxBodyBytesResult.getData(),

            httpBodyReaderShutdownDrainMsResult.getData()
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
