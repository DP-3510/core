package io.github.dp3510.core.core;
// java
import java.util.HashMap;
import java.util.Map;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

public class CoreStarterSeededModulesTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
    }

    private Map<String, String> baseValues(
        boolean autoStart
    ) {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", String.valueOf(autoStart));
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "ki-03-seeded-modules-test");
        values.put("SSL_ENABLED", "false");
        values.put("VAULT_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        return values;
    }

    private Map<String, String> sslValues(
        boolean autoStart
    ) {
        Map<String, String> values = baseValues(autoStart);
        values.put("SSL_ENABLED", "true");
        values.put("KEY_STORE_PATH", "ki03-keystore.p12");
        values.put("TRUST_STORE_PATH", "ki03-truststore.p12");
        values.put("KEY_STORE_ALIAS", "ki03-alias");
        values.put("KEY_STORE_PWD", "ki03-pwd");
        values.put("TRUST_STORE_PWD", "ki03-pwd");
        return values;
    }

    @Test
    public void testMissingEnvironmentFailsWithNamedError() {
        ModuleManager.removeModule(LxEnvironmentInt.class);

        ProcessingResult<Boolean> result = new CoreStarterModule("ki-03-seeded-modules-test").processingWithResult();

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());
        assertNotNull(result.getMessage());
        assertTrue(result.getMessage().contains("LxEnvironmentInt"), "The error must name the missing seeded module, got [" + result.getMessage() + "].");
    }

    @Test
    public void testMissingEnvironmentWithExplicitEnvironmentStillWorks() {
        ModuleManager.removeModule(LxEnvironmentInt.class);

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("ki-03-seeded-modules-test")
            .environment(EnvironmentModule.of(baseValues(false)))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess(), "An explicitly provided environment re-registers the seeded module, got [" + result.getMessage() + "].");
    }

    @Test
    public void testMissingSecretStoreFailsWithNamedErrorWhenSslEnabled() {
        ModuleManager.removeModule(LxSecretStoreInt.class);

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "ki-03-seeded-modules-test",
            EnvironmentModule.of(sslValues(true))
        ).processingWithResult();

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());
        assertNotNull(result.getMessage());
        assertTrue(result.getMessage().contains("LxSecretStoreInt"), "The error must name the missing seeded module, got [" + result.getMessage() + "].");
    }

    @Test
    public void testMissingSecretStoreAllowedWhenSslDisabled() {
        ModuleManager.removeModule(LxSecretStoreInt.class);

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "ki-03-seeded-modules-test",
            EnvironmentModule.of(baseValues(true))
        ).processingWithResult();

        assertTrue(result.getSuccess(), "The secret store is not required when no SSL/Vault secret path runs, got [" + result.getMessage() + "].");
    }

    @Test
    public void testMissingSecretStoreAllowedOnBasicBootstrap() {
        ModuleManager.removeModule(LxSecretStoreInt.class);

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "ki-03-seeded-modules-test",
            EnvironmentModule.of(sslValues(false))
        ).processingWithResult();

        assertTrue(result.getSuccess(), "The basic bootstrap never reaches the secret paths, got [" + result.getMessage() + "].");
    }

    @Test
    public void testOptionalSeededModuleRemovalStillWorks() {
        Class<?>[] optionalSeededModules = {
            MainModule.class,
            DebuggingModule.class,
            FileLoggingModule.class,
            PerformanceModule.class,
            ExecutionModule.class,
            CoreLifecycleStatus.class,
            ModuleManagerModule.HttpClientModules.class
        };

        for (int i = 0; i < optionalSeededModules.length; i++) {
            Class<?> removedType = optionalSeededModules[i];
            ModuleManager.removeModule(removedType);

            ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
                .appVersion("ki-03-seeded-modules-test")
                .environment(EnvironmentModule.of(baseValues(true)))
                .startTerminal(false)
                .build()
                .start();

            assertTrue(result.getSuccess(), "Removing the optional seeded module [" + removedType.getSimpleName() + "] must not break bootstrap, got [" + result.getMessage() + "].");

            ModuleManager.resetForTests();
        }
    }
}
