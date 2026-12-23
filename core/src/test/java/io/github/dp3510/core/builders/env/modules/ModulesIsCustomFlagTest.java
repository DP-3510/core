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

public class ModulesIsCustomFlagTest {

    // MAIN_MODULE_IS_CUSTOM
    @Test
    public void testMainModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_IS_CUSTOM", "false");
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "custom-app");
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CORE_AUTO_START);
        assertFalse(result.getData().IS_APP_ACTIVE);
        assertEquals("not-set", result.getData().APP_NAME);
        assertFalse(result.getData().FAILSAFE_MODE);
    }

    @Test
    public void testMainModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_IS_CUSTOM", "true");
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "custom-app");
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().CORE_AUTO_START);
        assertTrue(result.getData().IS_APP_ACTIVE);
        assertEquals("custom-app", result.getData().APP_NAME);
        assertTrue(result.getData().FAILSAFE_MODE);
    }

    @Test
    public void testMainModuleFailsafeModeHonoredWhenCustom() {
        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().FAILSAFE_MODE);
    }

    @Test
    public void testMainModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_IS_CUSTOM", "not-a-boolean");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // DEBUGGING_MODULE_IS_CUSTOM
    @Test
    public void testDebuggingModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_IS_CUSTOM", "false");
        values.put("DEBUGGING_MODULE_INFO_OUT_PUT", "true");
        values.put("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", "5");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().INFO_OUT_PUT);
        assertEquals(0, result.getData().TOGGLE_TIME_HOURS);
        assertTrue(result.getData().CORE_OUT_PUT);
    }

    @Test
    public void testDebuggingModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_IS_CUSTOM", "true");
        values.put("DEBUGGING_MODULE_INFO_OUT_PUT", "true");
        values.put("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", "5");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().INFO_OUT_PUT);
        assertEquals(5, result.getData().TOGGLE_TIME_HOURS);
    }

    @Test
    public void testDebuggingModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_IS_CUSTOM", "yes");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // FILE_LOGGING_IS_CUSTOM
    @Test
    public void testFileLoggingIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_IS_CUSTOM", "false");
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "custom-logs");
        values.put("FILE_LOGGING_MODE", "MIXED");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_ENABLED);
        assertEquals("not-set", result.getData().FILE_LOGGING_BASE_DIRECTORY);
        assertEquals(FileLoggingModule.MODE_ALL_IN_ONE, result.getData().FILE_LOGGING_MODE);
    }

    @Test
    public void testFileLoggingIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_IS_CUSTOM", "true");
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "custom-logs");
        values.put("FILE_LOGGING_MODE", "MIXED");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().FILE_LOGGING_ENABLED);
        assertEquals("custom-logs", result.getData().FILE_LOGGING_BASE_DIRECTORY);
        assertEquals(FileLoggingModule.MODE_MIXED, result.getData().FILE_LOGGING_MODE);
    }

    @Test
    public void testFileLoggingIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_IS_CUSTOM", "1");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // EXECUTION_MODULE_IS_CUSTOM
    @Test
    public void testExecutionModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_IS_CUSTOM", "false");
        values.put("EXECUTION_MODULE_MAX_WORKLOADS", "3");
        values.put("EXECUTION_MODULE_MAX_CYCLES", "42");
        values.put("EXECUTION_MODULE_METRICS_ENABLED", "false");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(8, result.getData().EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(-1, result.getData().EXECUTION_MODULE_MAX_CYCLES);
        assertTrue(result.getData().EXECUTION_MODULE_METRICS_ENABLED);
    }

    @Test
    public void testExecutionModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_IS_CUSTOM", "true");
        values.put("EXECUTION_MODULE_MAX_WORKLOADS", "3");
        values.put("EXECUTION_MODULE_MAX_CYCLES", "42");
        values.put("EXECUTION_MODULE_METRICS_ENABLED", "false");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(3, result.getData().EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(42, result.getData().EXECUTION_MODULE_MAX_CYCLES);
        assertFalse(result.getData().EXECUTION_MODULE_METRICS_ENABLED);
    }

    @Test
    public void testExecutionModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_IS_CUSTOM", "maybe");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // PERFORMANCE_MODULE_IS_CUSTOM
    @Test
    public void testPerformanceModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_IS_CUSTOM", "false");
        values.put("PERFORMANCE_MODULE_STATS_LOG_ENABLED", "false");
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "1234");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(60000, result.getData().PERF_STATS_LOG_INTERVAL_MS);
    }

    @Test
    public void testPerformanceModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_IS_CUSTOM", "true");
        values.put("PERFORMANCE_MODULE_STATS_LOG_ENABLED", "false");
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "1234");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(1234, result.getData().PERF_STATS_LOG_INTERVAL_MS);
    }

    @Test
    public void testPerformanceModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_IS_CUSTOM", "off");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // PERF_MODULE_IS_CUSTOM
    @Test
    public void testPerformanceTuningModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MODULE_IS_CUSTOM", "false");
        values.put("PERF_HEAP_WARNING_PERCENT", "50");
        values.put("PERF_MONITOR_INTERVAL_MS", "2000");
        values.put("PERF_TEMP_RESOURCE_SWEEP_ENABLED", "false");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(75, result.getData().PERF_HEAP_WARNING_PERCENT);
        assertEquals(1000, result.getData().PERF_MONITOR_INTERVAL_MS);
        assertTrue(result.getData().PERF_TEMP_RESOURCE_SWEEP_ENABLED);
    }

    @Test
    public void testPerformanceTuningModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MODULE_IS_CUSTOM", "true");
        values.put("PERF_HEAP_WARNING_PERCENT", "50");
        values.put("PERF_MONITOR_INTERVAL_MS", "2000");
        values.put("PERF_TEMP_RESOURCE_SWEEP_ENABLED", "false");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(50, result.getData().PERF_HEAP_WARNING_PERCENT);
        assertEquals(2000, result.getData().PERF_MONITOR_INTERVAL_MS);
        assertFalse(result.getData().PERF_TEMP_RESOURCE_SWEEP_ENABLED);
    }

    @Test
    public void testPerformanceTuningModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MODULE_IS_CUSTOM", "disabled");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // ROOT_PROTECTION_IS_CUSTOM
    @Test
    public void testRootProtectionModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_IS_CUSTOM", "false");
        values.put("ROOT_PROTECTION_MODE", "DYNAMIC_ACCESS");
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "4");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("STRICT_PROTECTION", result.getData().ROOT_PROTECTION_MODE);
        assertEquals(8, result.getData().ROOT_PROTECTION_MAX_ACTIVE_TOKENS);
    }

    @Test
    public void testRootProtectionModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_IS_CUSTOM", "true");
        values.put("ROOT_PROTECTION_MODE", "DYNAMIC_ACCESS");
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "4");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("DYNAMIC_ACCESS", result.getData().ROOT_PROTECTION_MODE);
        assertEquals(4, result.getData().ROOT_PROTECTION_MAX_ACTIVE_TOKENS);
    }

    @Test
    public void testRootProtectionModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_IS_CUSTOM", "no");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // SECURITY_MODULE_IS_CUSTOM
    @Test
    public void testSecurityModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_MODULE_IS_CUSTOM", "false");
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "48");
        values.put("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", "32");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(32, result.getData().SECURITY_TOKEN_SECRET_LENGTH_CHARS);
        assertEquals(16, result.getData().SECURITY_TOKEN_ID_GENERATION_ATTEMPTS);
    }

    @Test
    public void testSecurityModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_MODULE_IS_CUSTOM", "true");
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "48");
        values.put("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", "32");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(48, result.getData().SECURITY_TOKEN_SECRET_LENGTH_CHARS);
        assertEquals(32, result.getData().SECURITY_TOKEN_ID_GENERATION_ATTEMPTS);
    }

    @Test
    public void testSecurityModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_MODULE_IS_CUSTOM", "falsee");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // TERMINAL_PROGRESS_IS_CUSTOM
    @Test
    public void testProgressModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_IS_CUSTOM", "false");
        values.put("TERMINAL_PROGRESS_DEFAULT_WIDTH", "100");
        values.put("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS", "4");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(240, result.getData().TERMINAL_PROGRESS_DEFAULT_WIDTH);
        assertEquals(8, result.getData().TERMINAL_PROGRESS_MAX_VISIBLE_ROWS);
    }

    @Test
    public void testProgressModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_IS_CUSTOM", "true");
        values.put("TERMINAL_PROGRESS_DEFAULT_WIDTH", "100");
        values.put("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS", "4");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(100, result.getData().TERMINAL_PROGRESS_DEFAULT_WIDTH);
        assertEquals(4, result.getData().TERMINAL_PROGRESS_MAX_VISIBLE_ROWS);
    }

    @Test
    public void testProgressModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_IS_CUSTOM", "enabled");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // CLIENTS_MODULE_IS_CUSTOM
    @Test
    public void testClientsModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CLIENTS_MODULE_IS_CUSTOM", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("HTTP_REQUESTS_TIME_OUT_MS", "12345");
        values.put("DEFAULT_HTTP_CLIENT_TLS_VERSION", "TLSv1.2");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().BUILD_DEFAULT_HTTP_CLIENT);
        assertEquals(30000, result.getData().HTTP_REQUESTS_TIME_OUT_MS);
        assertEquals("TLSv1.3", result.getData().DEFAULT_HTTP_CLIENT_TLS_VERSION);
    }

    @Test
    public void testClientsModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CLIENTS_MODULE_IS_CUSTOM", "true");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("HTTP_REQUESTS_TIME_OUT_MS", "12345");
        values.put("DEFAULT_HTTP_CLIENT_TLS_VERSION", "TLSv1.2");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().BUILD_DEFAULT_HTTP_CLIENT);
        assertEquals(12345, result.getData().HTTP_REQUESTS_TIME_OUT_MS);
        assertEquals("TLSv1.2", result.getData().DEFAULT_HTTP_CLIENT_TLS_VERSION);
    }

    @Test
    public void testClientsModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CLIENTS_MODULE_IS_CUSTOM", "custom");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // NETWORK_MODULE_IS_CUSTOM
    @Test
    public void testNetworkModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_IS_CUSTOM", "false");
        values.put("MAIN_MODULE_APP_PORT", "9090");
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.2");
        values.put("NETWORK_MODULE_SSL_CONTEXT_NAME", "custom-ctx");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(8080, result.getData().APP_PORT);
        assertEquals("TLSv1.3", result.getData().TLS_VERSION);
        assertEquals("TLS", result.getData().SSL_CONTEXT_NAME);
    }

    @Test
    public void testNetworkModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_IS_CUSTOM", "true");
        values.put("MAIN_MODULE_APP_PORT", "9090");
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.2");
        values.put("NETWORK_MODULE_SSL_CONTEXT_NAME", "custom-ctx");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(9090, result.getData().APP_PORT);
        assertEquals("TLSv1.2", result.getData().TLS_VERSION);
        assertEquals("custom-ctx", result.getData().SSL_CONTEXT_NAME);
    }

    @Test
    public void testNetworkModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_IS_CUSTOM", "standard");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // VAULT_MODULE_IS_CUSTOM
    @Test
    public void testVaultModuleIsCustomFalseIgnoresCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_IS_CUSTOM", "false");
        values.put("VAULT_MODULE_USE", "true");
        values.put("VAULT_MODULE_HOST", "vault.local");
        values.put("VAULT_MODULE_PORT", "8300");
        values.put("VAULT_MODULE_PROTOCOL", "http");

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().VAULT_USE);
        assertEquals("https", result.getData().VAULT_PROTOCOL);
        assertEquals("not-set", result.getData().VAULT_HOST);
        assertEquals(8200, result.getData().VAULT_PORT);
    }

    @Test
    public void testVaultModuleIsCustomTrueHonorsCustomEnv() {
        HashMap<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_IS_CUSTOM", "true");
        values.put("VAULT_MODULE_USE", "true");
        values.put("VAULT_MODULE_HOST", "vault.local");
        values.put("VAULT_MODULE_PORT", "8300");
        values.put("VAULT_MODULE_PROTOCOL", "http");

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().VAULT_USE);
        assertEquals("http", result.getData().VAULT_PROTOCOL);
        assertEquals("vault.local", result.getData().VAULT_HOST);
        assertEquals(8300, result.getData().VAULT_PORT);
    }

    @Test
    public void testVaultModuleIsCustomInvalidFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_IS_CUSTOM", "use-vault");

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }
}
