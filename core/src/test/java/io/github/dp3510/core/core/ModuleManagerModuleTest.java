package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ModuleManagerModuleTest {

    @Test
    public void testRegistrySelfRegistersAndFacadeReturnsIt() {
        LxModuleRegistryInt registry = ModuleManager.getModuleRegistry();

        assertNotNull(registry);
        assertTrue(registry instanceof ModuleManagerModule);
        assertSame(registry, ModuleManager.getModuleRegistry());
        assertSame(registry, ModuleManager.getModule(ModuleManagerModule.class));
        assertSame(registry, ModuleManager.getAdditionalModules(ModuleManagerModule.MODULE_REGISTRY_KEY));
        assertTrue(ModuleManager.existModule(ModuleManagerModule.class));
        assertTrue(ModuleManager.existAdditionalModules(ModuleManagerModule.MODULE_REGISTRY_KEY));
        assertTrue(ModuleManager.getTypedModuleTypes().contains(ModuleManagerModule.class));
        assertTrue(ModuleManager.getAdditionalModulesKeySet().contains(ModuleManagerModule.MODULE_REGISTRY_KEY));
    }

    @Test
    public void testFixedRootKeysRejectKeyedMutation() {
        LxModuleRegistryInt registry = ModuleManager.getModuleRegistry();
        Object sentinel = new Object();

        String[] fixedRootKeys = {
            ModuleManagerModule.MODULE_REGISTRY_KEY,
            ModuleManagerModule.TERMINAL_KEY,
            ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY,
            ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY
        };

        for (int i = 0; i < fixedRootKeys.length; i++) {
            String key = fixedRootKeys[i];

            assertFalse(ModuleManager.addAdditionalModule(key, sentinel), "addAdditionalModule must reject fixed root key [" + key + "].");
            assertFalse(ModuleManager.replaceAdditionalModule(key, sentinel), "replaceAdditionalModule must reject fixed root key [" + key + "].");
            assertFalse(ModuleManager.removeAdditionalModule(key), "removeAdditionalModule must reject fixed root key [" + key + "].");

            assertFalse(registry.addModule(key, sentinel), "registry.addModule must reject fixed root key [" + key + "].");
            assertFalse(registry.replaceModule(key, sentinel), "registry.replaceModule must reject fixed root key [" + key + "].");
            assertFalse(registry.removeModule(key), "registry.removeModule must reject fixed root key [" + key + "].");
        }

        assertSame(registry, ModuleManager.getAdditionalModules(ModuleManagerModule.MODULE_REGISTRY_KEY));
        assertSame(registry, registry.getModule(ModuleManagerModule.MODULE_REGISTRY_KEY));
    }

    @Test
    public void testRegistryItselfCannotBeReplacedOrRemoved() {
        LxModuleRegistryInt registry = ModuleManager.getModuleRegistry();

        assertFalse(ModuleManager.replaceModule(ModuleManagerModule.class, new ModuleManagerModule()));
        assertFalse(ModuleManager.removeModule(ModuleManagerModule.class));
        assertFalse(registry.replaceModule(ModuleManagerModule.class, new ModuleManagerModule()));
        assertFalse(registry.removeModule(ModuleManagerModule.class));

        assertSame(registry, ModuleManager.getModuleRegistry());
        assertSame(registry, ModuleManager.getModule(ModuleManagerModule.class));
    }

    @Test
    public void testBuilderAndFactoryRegistrySlotsExist() {
        LxModuleRegistryInt registry = ModuleManager.getModuleRegistry();
        assertTrue(registry instanceof ModuleManagerModule);

        ModuleManagerModule moduleManagerModule = (ModuleManagerModule) registry;

        assertNotNull(moduleManagerModule.getBuilderRegistry());
        assertNotNull(moduleManagerModule.getModuleFactoryRegistry());
        assertSame(moduleManagerModule.getBuilderRegistry(), moduleManagerModule.getBuilderRegistry());
        assertSame(moduleManagerModule.getModuleFactoryRegistry(), moduleManagerModule.getModuleFactoryRegistry());
    }

    @Test
    public void testReplaceableKeyedModuleStillWorks() {
        String key = "test-fnd-02b-replaceable";
        Object first = new Object();
        Object replacement = new Object();

        ModuleManager.removeAdditionalModule(key);

        assertTrue(ModuleManager.addAdditionalModule(key, first));
        assertFalse(ModuleManager.addAdditionalModule(key, first));
        assertSame(first, ModuleManager.getAdditionalModules(key));

        assertTrue(ModuleManager.replaceAdditionalModule(key, replacement));
        assertSame(replacement, ModuleManager.getAdditionalModules(key));

        assertTrue(ModuleManager.removeAdditionalModule(key));
        assertFalse(ModuleManager.removeAdditionalModule(key));
    }

    @Test
    public void testStoreFixedRootModuleRejectsNonFixedRootArgs() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        // non-fixed type + non-fixed key: nothing may be stored
        registry.storeFixedRootModule(String.class, "fix11-bypass-key", "value");
        assertNull(registry.getModule("fix11-bypass-key"));
        assertNull(ModuleManager.getModule(String.class));

        // non-fixed type + fixed key: the reserved keyed slot must stay untouched
        registry.storeFixedRootModule(String.class, ModuleManagerModule.TERMINAL_KEY, "value");
        assertNotEquals("value", registry.getModule(ModuleManagerModule.TERMINAL_KEY));

        // fixed type + non-fixed key: the typed slot must stay untouched
        registry.storeFixedRootModule(ModuleManagerModule.class, "fix11-bypass-key-2", registry);
        assertNull(registry.getModule("fix11-bypass-key-2"));
        assertSame(registry, ModuleManager.getModule(ModuleManagerModule.class));
    }

    @Test
    public void testStoreFixedRootModuleRejectsNullClearing() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        // 3-arg null clear of a fixed root pair is rejected, not a clear
        registry.storeFixedRootModule(ModuleManagerModule.class, ModuleManagerModule.MODULE_REGISTRY_KEY, null);
        assertSame(registry, ModuleManager.getModule(ModuleManagerModule.class));
        assertSame(registry, registry.getModule(ModuleManagerModule.MODULE_REGISTRY_KEY));

        // 2-arg null clear of a fixed root key is rejected as well
        Object keyedBefore = registry.getModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        registry.storeFixedRootModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, null);
        assertSame(keyedBefore, registry.getModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));
    }

    @Test
    public void testResetForTestsRestoresPostSeedState() {
        LxModuleRegistryInt registry = ModuleManager.getModuleRegistry();
        MainModule seededMainModule = ModuleManager.getMainModule();
        assertNotNull(seededMainModule);

        // pollute the shared static registry: drop a seeded module and add a
        // foreign keyed entry — both must be gone after the reset
        assertTrue(ModuleManager.removeModule(MainModule.class));
        assertTrue(ModuleManager.addAdditionalModule("ki05-reset-test-key", new Object()));
        assertTrue(registry.getBuilderRegistry().addBuilder("ki05-reset-test-builder", new LxBuildableInt<Object>() {
            @Override
            public ProcessingResult<Object> build() {
                return ProcessingResult.success(LogStatus.INFO, "The ki-05 test builder was invoked.");
            }
        }));
        assertTrue(registry.getModuleFactoryRegistry().addFactory("ki05-reset-test-factory", new LxModuleFactoryInt<Object>() {
            @Override
            public ProcessingResult<Object> create() {
                return ProcessingResult.success(LogStatus.INFO, "The ki-05 test factory was invoked.");
            }
        }));
        // install a lazily-wired fixed root so the post-reset assertNull below
        // proves the reset actually removed it, not that it was never there
        ModuleManager.initTerminalProgressController();
        ModuleManager.setAppVersion("ki05-reset-test-version");
        assertNull(ModuleManager.getMainModule());
        assertNotNull(ModuleManager.getAdditionalModules("ki05-reset-test-key"));
        assertTrue(registry.getBuilderRegistry().existBuilder("ki05-reset-test-builder"));
        assertTrue(registry.getModuleFactoryRegistry().existFactory("ki05-reset-test-factory"));
        assertNotNull(ModuleManager.getModule(LxProgressControllerInt.class));
        assertEquals("ki05-reset-test-version", ModuleManager.getAppVersion());

        ModuleManager.resetForTests();

        // the same registry instance is reseeded, not replaced
        assertSame(registry, ModuleManager.getModuleRegistry());
        assertSame(registry, ModuleManager.getModule(ModuleManagerModule.class));
        assertSame(registry, ModuleManager.getAdditionalModules(ModuleManagerModule.MODULE_REGISTRY_KEY));

        // seeded defaults are restored as fresh instances and every foreign
        // entry — including lazily installed fixed roots — is cleared
        MainModule reseededMainModule = ModuleManager.getMainModule();
        assertNotNull(reseededMainModule);
        assertNotSame(seededMainModule, reseededMainModule);
        assertNotNull(ModuleManager.getEnvironment());
        assertNotNull(ModuleManager.getSecretManager());
        assertNotNull(ModuleManager.getExecutionModule());
        assertNull(ModuleManager.getAdditionalModules("ki05-reset-test-key"));
        assertFalse(registry.getBuilderRegistry().existBuilder("ki05-reset-test-builder"));
        assertFalse(registry.getModuleFactoryRegistry().existFactory("ki05-reset-test-factory"));
        assertEquals("not-set", ModuleManager.getAppVersion());
        assertNull(ModuleManager.getModule(LxProgressControllerInt.class));
    }

    @Test
    public void testProgressControllerFixedRootRejectsTypedMutation() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        ModuleManager.initTerminalProgressController();
        LxProgressControllerInt installed = ModuleManager.getTerminalProgressController();
        assertNotNull(installed);

        TerminalProgressControllerModule replacement = new TerminalProgressControllerModule();

        assertFalse(ModuleManager.replaceModule(LxProgressControllerInt.class, replacement));
        assertFalse(ModuleManager.removeModule(LxProgressControllerInt.class));
        assertFalse(registry.replaceModule(LxProgressControllerInt.class, replacement));
        assertFalse(registry.removeModule(LxProgressControllerInt.class));

        assertSame(installed, ModuleManager.getTerminalProgressController());
        assertSame(installed, registry.getModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));
    }
}
