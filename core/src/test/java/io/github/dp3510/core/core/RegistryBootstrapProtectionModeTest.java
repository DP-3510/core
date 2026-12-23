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
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// rgp-3a (section 03 D1): completeBootstrap() resolves the configured
// RootProtectionModule and latches the mode through
// RegistryManagerModule.selectProtectionMode BEFORE the root LOCK and the
// phase flip — absent config resolves to the STRICT_PROTECTION fail-safe
// default, a failed bootstrap leaves the mode latched with the phase still
// IN_PROGRESS and the retry re-selects idempotently, and once COMPLETED
// the mode can never be re-selected
@Tag("integration")
public class RegistryBootstrapProtectionModeTest {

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
        values.put("MAIN_MODULE_APP_NAME", "rgp-3a-protection-mode-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        return values;
    }

    @Test
    public void testCompleteBootstrapLatchesStrictProtectionByDefault() {
        // bare bootstrap path: no RootProtectionModule is registered, so
        // the resolution falls back to the STRICT_PROTECTION default
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNull(registryManager.getProtectionMode(), "The mode must be unlatched while IN_PROGRESS.");

        assertTrue(registryBootstrap.completeBootstrap().getSuccess());
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, registryManager.getProtectionMode(), "An absent RootProtectionModule must latch the STRICT_PROTECTION default.");
        assertFalse(((RegistryManagerModule) registryManager).isRootTokenIssuancePermitted(),
            "STRICT_PROTECTION after COMPLETED must close root token issuance.");
    }

    @Test
    public void testCompleteBootstrapLatchesConfiguredDynamicAccess() {
        // a manually placed RootProtectionModule drives the resolution —
        // the same typed module the env builder places during
        // buildBasicModules
        ModuleManager.getModuleRegistry().storeModule(RootProtectionModule.class, new RootProtectionModule("DYNAMIC_ACCESS", 4));

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());
        assertTrue(registryBootstrap.completeBootstrap().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertEquals(RootProtectionMode.DYNAMIC_ACCESS, registryManager.getProtectionMode());
        assertTrue(((RegistryManagerModule) registryManager).isRootTokenIssuancePermitted(), "DYNAMIC_ACCESS after COMPLETED must keep root token issuance available.");
    }

    @Test
    public void testCompleteBootstrapRejectsUnresolvableConfiguredMode() {
        // an unparseable stored value can only come from a manually placed
        // module (the env builder validates) — it must fail the completion
        // instead of silently defaulting, leaving phase IN_PROGRESS
        ModuleManager.getModuleRegistry().storeModule(RootProtectionModule.class, new RootProtectionModule("NOT_A_MODE", 4));

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        ProcessingResult<RegistryBootstrapPhase> result = registryBootstrap.completeBootstrap();
        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, ModuleManager.getRegistryManager().getBootstrapPhase());
        assertNull(ModuleManager.getRegistryManager().getProtectionMode(), "A failed resolution must not latch any mode.");
    }

    @Test
    public void testCoreBootstrapLatchesDynamicAccessFromEnvironment() {
        // ROOT_PROTECTION_MODE=DYNAMIC_ACCESS flows through the env
        // builder into the config module and is latched at the close of
        // the bootstrap window on the basic (auto-start off) path
        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("rgp-3a-protection-mode-test")
            .environment(EnvironmentModule.of(baseValues(false)))
            .property("ROOT_PROTECTION_MODE", "DYNAMIC_ACCESS")
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess(), "Core bootstrap failed: " + result.getMessage());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());
        assertEquals(RootProtectionMode.DYNAMIC_ACCESS, registryManager.getProtectionMode(), "The env-configured DYNAMIC_ACCESS mode must be latched at bootstrap close.");
        assertTrue(((RegistryManagerModule) registryManager).isRootTokenIssuancePermitted());
    }

    @Test
    public void testCoreBootstrapLatchesStrictProtectionFromEnvironment() {
        // explicit STRICT_PROTECTION through the same env path
        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("rgp-3a-protection-mode-test")
            .environment(EnvironmentModule.of(baseValues(false)))
            .property("ROOT_PROTECTION_MODE", "STRICT_PROTECTION")
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess(), "Core bootstrap failed: " + result.getMessage());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, ModuleManager.getRegistryManager().getProtectionMode());
        assertFalse(((RegistryManagerModule) ModuleManager.getRegistryManager()).isRootTokenIssuancePermitted());
    }

    @Test
    public void testFailedBootstrapKeepsModeRetryableAndSecondCompletionDoesNotReselect() {
        // root lock failure injection: the mode latch runs BEFORE the
        // lock, so the failed attempt leaves the mode latched while the
        // phase stays IN_PROGRESS; the retry re-selects the same mode
        // idempotently and the ordering invariant (LOCK before COMPLETED)
        // is preserved
        RegistryManagerModule registryManager = new RegistryManagerModule();

        final boolean[] lockFails = { true };
        RegistryModule rootRegistry = new RegistryModule(RegistryBootstrapModule.ROOT_REGISTRY_ID, true) {
            @Override
            public ProcessingResult<RegistryLockState> requestLock() {
                if (lockFails[0])
                    return ProcessingResult.error(LogStatus.ERROR, "Injected requestLock failure.");

                return super.requestLock();
            }
        };

        assertTrue(registryManager.registerRegistry(rootRegistry).getSuccess());
        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, registryManager);
        assertSame(registryManager, ModuleManager.getRegistryManager());

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        ProcessingResult<RegistryBootstrapPhase> failed = registryBootstrap.completeBootstrap();

        assertFalse(failed.getSuccess());
        assertEquals(LogStatus.ERROR, failed.getLogStatus());
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, registryManager.getBootstrapPhase(), "A failed root LOCK must not flip the phase — completion stays retryable.");
        assertEquals(RegistryLockState.UNLOCKED, rootRegistry.getLockState());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, registryManager.getProtectionMode(), "The mode latch precedes the lock, so the failed attempt already latched the default mode.");

        // retry: same-mode re-selection is idempotent, then the lock
        // engages and the phase flips
        lockFails[0] = false;
        ProcessingResult<RegistryBootstrapPhase> completed = registryBootstrap.completeBootstrap();
        assertTrue(completed.getSuccess(), "Retry failed: " + completed.getMessage());
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());
        assertEquals(RegistryLockState.LOCKED, rootRegistry.getLockState());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, registryManager.getProtectionMode());

        // a second completeBootstrap must not re-select the mode: the
        // post-COMPLETED selection rejection surfaces as WARNING and the
        // latched mode is untouched
        ProcessingResult<RegistryBootstrapPhase> second = registryBootstrap.completeBootstrap();
        assertFalse(second.getSuccess());
        assertEquals(LogStatus.WARNING, second.getLogStatus());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, registryManager.getProtectionMode());

        // and no runtime re-selection is possible through the manager
        // either — a different mode is rejected after COMPLETED
        ProcessingResult<RootProtectionMode> reselection = registryManager.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertFalse(reselection.getSuccess());
        assertEquals(LogStatus.WARNING, reselection.getLogStatus());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, registryManager.getProtectionMode());
    }

    // lifecycle-hardening a-04 TERMINATED row: once the manager's
    // registry management is terminated the bootstrap completion can
    // never run again — the mode latch inside completeBootstrap is
    // rejected first, so phase, mode and root lock all stay untouched
    @Test
    public void testTerminatedManagerRejectsCompletionAndModeSelection() {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertTrue(registryManager instanceof RegistryManagerModule);
        assertTrue(((RegistryManagerModule) registryManager).terminateRegistryManagement().getSuccess());
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());

        ProcessingResult<RegistryBootstrapPhase> completed = registryBootstrap.completeBootstrap();
        assertFalse(completed.getSuccess());
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
        assertNull(registryManager.getProtectionMode(), "A terminated manager must not latch a protection mode.");

        ProcessingResult<RootProtectionMode> selection = ((RegistryManagerModule) registryManager).selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS);
        assertFalse(selection.getSuccess());
        assertEquals(LogStatus.WARNING, selection.getLogStatus());
        assertNull(registryManager.getProtectionMode());
    }
}
