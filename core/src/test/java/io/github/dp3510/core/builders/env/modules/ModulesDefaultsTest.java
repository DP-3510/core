package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.ProgressModule;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.modules.SecurityModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class ModulesDefaultsTest {

    @Test
    public void testMainModuleUsesDefaults() {

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CORE_AUTO_START);
        assertFalse(result.getData().IS_APP_ACTIVE);
        assertEquals("not-set", result.getData().APP_NAME);
        assertFalse(result.getData().FAILSAFE_MODE);
    }

    @Test
    public void testMainModuleFourArgConstructorSetsFailsafeMode() {

        MainModule module = new MainModule(true, true, "failsafe-app", true);

        assertTrue(module.ARE_SET);
        assertTrue(module.CORE_AUTO_START);
        assertTrue(module.IS_APP_ACTIVE);
        assertEquals("failsafe-app", module.APP_NAME);
        assertTrue(module.FAILSAFE_MODE);

        MainModule threeArgModule = new MainModule(true, true, "failsafe-app");

        assertTrue(threeArgModule.ARE_SET);
        assertFalse(threeArgModule.FAILSAFE_MODE);

        assertFalse(new MainModule().FAILSAFE_MODE);
    }

    @Test
    public void testDebuggingModuleUsesDefaults() {

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().CORE_OUT_PUT);
        assertFalse(result.getData().INFO_OUT_PUT);
        assertTrue(result.getData().MESSAGE_OUT_PUT);
        assertTrue(result.getData().ERROR_OUT_PUT);
    }


    @Test
    public void testFileLoggingModuleUsesSafeDefaults() {

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_ENABLED);
        assertEquals("not-set", result.getData().FILE_LOGGING_BASE_DIRECTORY);
        assertEquals(FileLoggingModule.MODE_ALL_IN_ONE, result.getData().FILE_LOGGING_MODE);
        assertFalse(result.getData().FILE_LOGGING_INFO_OUT_PUT);
        assertTrue(result.getData().FILE_LOGGING_CORE_OUT_PUT);
        assertTrue(result.getData().FILE_LOGGING_ERROR_OUT_PUT);
        assertEquals("tasks", result.getData().FILE_LOGGING_TASKS_DIRECTORY_NAME);
        assertTrue(result.getData().FILE_LOGGING_TASK_LOGS_ENABLED);
    }

    @Test
    public void testEnabledFileLoggingRequiresExplicitBaseDirectory() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingModeValidation() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "logs");
        values.put("FILE_LOGGING_MODE", "wrong");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingMixedModeIsAccepted() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "logs");
        values.put("FILE_LOGGING_MODE", "MIXED");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(FileLoggingModule.MODE_MIXED, result.getData().FILE_LOGGING_MODE);
    }

    @Test
    public void testNetworkModuleUsesDefaultsWhenSslDisabled() {

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertEquals(8080, result.getData().APP_PORT);
        assertFalse(result.getData().SSL_ENABLED);
        assertEquals("TLSv1.3", result.getData().TLS_VERSION);
        assertEquals("not-set", result.getData().KEY_STORE_PATH);
    }

    @Test
    public void testVaultModuleUsesDefaultsWhenDisabled() {

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().VAULT_USE);
        assertEquals("https", result.getData().VAULT_PROTOCOL);
        assertEquals(8200, result.getData().VAULT_PORT);
    }

    @Test
    public void testClientsModuleUsesDefaults() {

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().BUILD_DEFAULT_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_CUSTOM_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);
        assertEquals(30000, result.getData().HTTP_REQUESTS_TIME_OUT_MS);
        assertEquals("TLSv1.3", result.getData().DEFAULT_HTTP_CLIENT_TLS_VERSION);
        assertTrue(result.getData().CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED);
        assertTrue(result.getData().DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED);
        assertFalse(result.getData().TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED);
        assertFalse(result.getData().TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE);
        assertEquals(0, result.getData().HTTP_REQUESTS_RETRY_DELAY_MS);
        assertEquals(0, result.getData().HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS);
        assertEquals(0, result.getData().HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS);
        assertEquals(0, result.getData().HTTP_REQUESTS_RETRY_JITTER_MS);
        assertTrue(result.getData().HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.isEmpty());
        assertEquals(ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES, result.getData().HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES);
        assertEquals(ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE, result.getData().HTTP_BODY_READER_POOL_SIZE);
        assertEquals(ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY, result.getData().HTTP_BODY_READER_QUEUE_CAPACITY);
        assertFalse(result.getData().HTTP_BODY_READER_WAIT_ENABLED);
        assertEquals(0, result.getData().HTTP_BODY_READER_WAIT_MILLIS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS, result.getData().HTTP_CLIENT_PROTOCOLS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS, result.getData().HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS, result.getData().HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS, result.getData().HTTP_CLIENT_MAX_REQUESTS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST, result.getData().HTTP_CLIENT_MAX_REQUESTS_PER_HOST);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE, result.getData().HTTP_CLIENT_ASYNC_POOL_SIZE);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS, result.getData().HTTP_CLIENT_READ_TIMEOUT_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS, result.getData().HTTP_CLIENT_WRITE_TIMEOUT_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS, result.getData().HTTP_CLIENT_CALL_TIMEOUT_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE, result.getData().HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REDIRECT_POLICY, result.getData().HTTP_CLIENT_REDIRECT_POLICY);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES, result.getData().HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);
    }

    // F-28: the bounded body-reader queue knobs are env-configurable
    @Test
    public void testClientsModuleParsesBodyReaderQueueSettings() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_BODY_READER_QUEUE_CAPACITY", "512");
        values.put("HTTP_BODY_READER_WAIT_ENABLED", "true");
        values.put("HTTP_BODY_READER_WAIT_MILLIS", "250");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(512, result.getData().HTTP_BODY_READER_QUEUE_CAPACITY);
        assertTrue(result.getData().HTTP_BODY_READER_WAIT_ENABLED);
        assertEquals(250, result.getData().HTTP_BODY_READER_WAIT_MILLIS);
    }

    @Test
    public void testClientsModuleRejectsNonPositiveBodyReaderQueueCapacity() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_BODY_READER_QUEUE_CAPACITY", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsBodyReaderQueueCapacityAboveIntMax() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_BODY_READER_QUEUE_CAPACITY", "2147483648");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsNegativeBodyReaderWaitMillis() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_BODY_READER_WAIT_MILLIS", "-1");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // ur-15 / DEV-003: the aggregate in-flight body budget is env-configurable
    @Test
    public void testClientsModuleParsesAggregateMaxBodyBytes() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES", "268435456");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(268435456L, result.getData().HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES);
    }

    // byte-size env values accept human-friendly KB/MB/GB decimal suffixes
    @Test
    public void testClientsModuleParsesByteSizeSuffixes() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_RESPONSE_MAX_BODY_BYTES", "10MB");
        values.put("HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES", "512 mb");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(10000000L, result.getData().HTTP_RESPONSE_MAX_BODY_BYTES);
        assertEquals(512000000L, result.getData().HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES);
    }

    @Test
    public void testClientsModuleRejectsNonPositiveAggregateMaxBodyBytes() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleParsesFallbackFlags() {

        HashMap<String, String> values = new HashMap<>();
        values.put("CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED", "false");
        values.put("DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED", "false");
        values.put("TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED", "true");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED);
        assertFalse(result.getData().DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED);
        assertTrue(result.getData().TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED);
    }

    // SEC-001: the trust-all client requires a second explicit opt-in env flag
    @Test
    public void testClientsModuleParsesTrustEveryOneHttpClientOverride() {

        HashMap<String, String> values = new HashMap<>();
        values.put("TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE", "true");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE);
    }

    @Test
    public void testClientsModuleParsesRetryPolicy() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_REQUESTS_RETRY_DELAY_MS", "250");
        values.put("HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS", "100");
        values.put("HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS", "1000");
        values.put("HTTP_REQUESTS_RETRY_JITTER_MS", "25");
        values.put("HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES", "connect, TLS_HANDSHAKE, admission");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(250, result.getData().HTTP_REQUESTS_RETRY_DELAY_MS);
        assertEquals(100, result.getData().HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS);
        assertEquals(1000, result.getData().HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS);
        assertEquals(25, result.getData().HTTP_REQUESTS_RETRY_JITTER_MS);
        // tags are normalized to the lowercase-hyphen NetworkRequestStage form;
        // the additive ADMISSION constant is accepted automatically via values()
        assertEquals(3, result.getData().HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.size());
        assertTrue(result.getData().HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.contains("connect"));
        assertTrue(result.getData().HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.contains("tls-handshake"));
        assertTrue(result.getData().HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.contains("admission"));
    }

    @Test
    public void testClientsModuleRejectsNegativeRetryTiming() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_REQUESTS_RETRY_DELAY_MS", "-1");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsUnknownRetryableStage() {

        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES", "connect,bogus-stage");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // CORE_DEFAULT_PRESET_FALLBACK: every env builder must produce the
    // factory-defaults module (ARE_SET=true) through buildDefaultPreset(),
    // even when its configured environment would fail build()
    @Test
    public void testDebuggingModuleDefaultPreset() {

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testFileLoggingModuleDefaultPreset() {

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testMainModuleDefaultPreset() {

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testPerformanceModuleDefaultPreset() {

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testPerformanceTuningModuleDefaultPreset() {

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testExecutionModuleDefaultPreset() {

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testVaultModuleDefaultPreset() {

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testNetworkModuleDefaultPreset() {

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testClientsModuleDefaultPreset() {

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testRootProtectionModuleDefaultPreset() {

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testSecurityModuleDefaultPreset() {

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testProgressModuleDefaultPreset() {

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);
    }
}
