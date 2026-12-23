package io.github.dp3510.core.core;
// java
import java.util.HashMap;
import java.util.Map;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
public class CoreStarterSeededModulesTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    private Map<String, String> baseValues(
        boolean autoStart
    ) {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", String.valueOf(autoStart));
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "ki-03-seeded-modules-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        return values;
    }

    private Map<String, String> sslValues(
        boolean autoStart
    ) {
        Map<String, String> values = baseValues(autoStart);
        values.put("NETWORK_MODULE_SSL_ENABLED", "true");
        values.put("NETWORK_MODULE_KEY_STORE_PATH", "ki03-keystore.p12");
        values.put("NETWORK_MODULE_TRUST_STORE_PATH", "ki03-truststore.p12");
        values.put("NETWORK_MODULE_KEY_STORE_ALIAS", "ki03-alias");
        values.put("NETWORK_MODULE_KEY_STORE_PWD", "ki03-pwd");
        values.put("NETWORK_MODULE_TRUST_STORE_PWD", "ki03-pwd");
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

    // mat-07 partial-bootstrap-failure coverage, UPDATED for
    // lifecycle-hardening a-03: the failure still lands lifecycle FAILED,
    // but the bootstrap transaction now rolls back AND always closes the
    // registry bootstrap window — the phase is COMPLETED with the root
    // LOCKED (the F4 phase-guarded close runs during rollback, before the
    // FAILED mark), never silently left IN_PROGRESS. A clean retry must
    // still bootstrap fully.
    @Test
    public void testLateBootstrapFailureLeavesFailedStateAndClosedRegistryWindow() {
        Map<String, String> values = baseValues(true);
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.0");

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "mat07-late-bootstrap-failure",
            EnvironmentModule.of(values)
        ).processingWithResult();

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());
        assertNotNull(result.getMessage());
        assertTrue(result.getMessage().contains("building additional modules"), "The failure must name the additional-modules step, got [" + result.getMessage() + "]");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        // the a-03 rollback closes the registry bootstrap window before
        // the FAILED mark: phase COMPLETED and the root registry LOCKED —
        // the manager survives the store-restore because REGISTRY_MANAGER_KEY
        // is protected from the snapshot diff (the window is closed, not
        // un-opened)
        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager, "The registry manager must survive the rollback — the window is closed, not un-opened.");
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());
        LxRegistryInt rootRegistry = registryManager.getRootRegistry();
        assertNotNull(rootRegistry, "The root registry must survive the rollback.");
        assertEquals(RegistryLockState.LOCKED, rootRegistry.getLockState(), "The root must be LOCKED once the window is closed.");

        // a retry after the test reset must bootstrap cleanly — the
        // failed run leaves no poisoned static state behind
        ModuleManager.resetForTests();

        ProcessingResult<Boolean> retry = new CoreStarterModule(
            "mat07-late-bootstrap-retry",
            EnvironmentModule.of(baseValues(true))
        ).processingWithResult();

        assertTrue(retry.getSuccess(), "The retry bootstrap must succeed, got [" + retry.getMessage() + "]");
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());
        assertEquals(RegistryBootstrapPhase.COMPLETED, ModuleManager.getRegistryManager().getBootstrapPhase());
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
