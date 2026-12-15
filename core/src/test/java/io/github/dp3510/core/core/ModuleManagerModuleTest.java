package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxModuleRegistryInt;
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
}
