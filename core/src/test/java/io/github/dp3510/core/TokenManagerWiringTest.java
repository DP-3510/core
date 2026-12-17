package io.github.dp3510.core;
// java
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// sec-04 (section 02): the token manager is wired into the module system —
// seeded as a typed LxTokenManagerInt module in ModuleManagerModule's
// seedDefaults, exposed through ModuleManager.getTokenManager(), and its
// dedicated TOKEN_STORE self-registers lazily with the registry-of-
// registries both inside and after the bootstrap window. Replaceability
// decision (Q-2/Q-4): the token manager is a NORMAL seeded typed module —
// NOT a fixed root — so consumers swap or remove it through the standard
// typed-module replaceModule/removeModule path; nothing hardcodes the
// concrete TokenManagerModule
public class TokenManagerWiringTest {

    @AfterEach
    public void cleanModules() {
        ModuleManager.resetForTests();
    }

    @Test
    public void testTokenManagerSeededAsTypedModule() {
        ModuleManager.resetForTests();

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();

        assertNotNull(tokenManager, "The seeded token manager must be reachable through ModuleManager.getTokenManager().");
        assertTrue(tokenManager instanceof TokenManagerModule);
        assertTrue(ModuleManager.existModule(LxTokenManagerInt.class));
        assertSame(tokenManager, ModuleManager.getModule(LxTokenManagerInt.class));
        assertSame(tokenManager, ModuleManager.requireModule(LxTokenManagerInt.class).getData());
    }

    @Test
    public void testTokenManagerReplaceableThroughStandardModuleReplacement() {
        ModuleManager.resetForTests();

        LxTokenManagerInt seeded = ModuleManager.getTokenManager();
        assertNotNull(seeded);

        TokenManagerModule replacement = new TokenManagerModule();

        try {
            assertTrue(ModuleManager.replaceModule(LxTokenManagerInt.class, replacement));
            assertSame(replacement, ModuleManager.getTokenManager());
            assertSame(replacement, ModuleManager.getModule(LxTokenManagerInt.class));

            assertTrue(ModuleManager.removeModule(LxTokenManagerInt.class));
            assertNull(ModuleManager.getTokenManager());
        }
        finally {
            ModuleManager.removeModule(LxTokenManagerInt.class);
            ModuleManager.addModule(LxTokenManagerInt.class, seeded);
        }

        assertSame(seeded, ModuleManager.getTokenManager());
    }

    @Test
    public void testTokenStoreSelfRegistersInsideBootstrapWindow() {
        ModuleManager.resetForTests();

        ProcessingResult<RegistryManagerModule> created = RegistryManagerModule.createWithRootRegistry("sec04-inside-root");
        assertTrue(created.getSuccess());
        RegistryManagerModule registryManager = created.getData();
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, registryManager.getBootstrapPhase());

        // install the manager under the reserved fixed-root key — the same
        // slot RegistryBootstrapModule populates during the real bootstrap
        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, registryManager);

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager);
        String storeId = ((TokenManagerModule) tokenManager).getRegistryStore().getRegistryId();

        assertNull(registryManager.getRegistry(storeId), "The token store must not be registered before the first token operation.");

        // any token-manager entry point triggers ensureRegistryStoreRegistered
        tokenManager.getTokenState("sec04-unknown-token");

        assertSame(((TokenManagerModule) tokenManager).getRegistryStore(), registryManager.getRegistry(storeId),
            "The token store must self-register with the registry manager while the bootstrap phase is still IN_PROGRESS.");
    }

    @Test
    public void testTokenStoreSelfRegistersAfterBootstrapCompletion() {
        ModuleManager.resetForTests();

        ProcessingResult<RegistryManagerModule> created = RegistryManagerModule.createWithRootRegistry("sec04-after-root");
        assertTrue(created.getSuccess());
        RegistryManagerModule registryManager = created.getData();
        assertTrue(registryManager.completeBootstrap().getSuccess());
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());

        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, registryManager);

        // a token manager created after the bootstrap window closed must
        // still self-register its store lazily on first use
        TokenManagerModule lateManager = new TokenManagerModule();
        String storeId = lateManager.getRegistryStore().getRegistryId();

        lateManager.getTokenState("sec04-late-unknown-token");

        assertSame(lateManager.getRegistryStore(), registryManager.getRegistry(storeId),
            "The token store must self-register with the registry manager after bootstrap COMPLETED.");
    }

    @Test
    public void testTokenStoreRegistrationIsNoOpWithoutRegistryManager() {
        ModuleManager.resetForTests();

        // no bootstrap manager installed -> the lazy registration is a
        // silent no-op and token operations still work standalone
        assertNull(ModuleManager.getRegistryManager());

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager);

        assertFalse(tokenManager.getTokenState("sec04-standalone-token").getSuccess());
    }
}
