package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.main.CoreRuntimeStatus;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

public class ModuleManagerRuntimeTest {

    private static final String TEST_ADDITIONAL_KEY = "test-runtime-additional-module";

    @AfterEach
    public void cleanModules() {
        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY);
        ModuleManager.removeModule(TestTypedModule.class);
    }

    @Test
    public void testAdditionalModuleOperationsReturnStatus() {
        String first = "first";
        String replacement = "replacement";

        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY);

        assertTrue(ModuleManager.addAdditionalModule(TEST_ADDITIONAL_KEY, first));
        assertFalse(ModuleManager.addAdditionalModule(TEST_ADDITIONAL_KEY, first));
        assertSame(first, ModuleManager.getAdditionalModules(TEST_ADDITIONAL_KEY));

        assertTrue(ModuleManager.replaceAdditionalModule(TEST_ADDITIONAL_KEY, replacement));
        assertSame(replacement, ModuleManager.getAdditionalModules(TEST_ADDITIONAL_KEY));

        assertTrue(ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY));
        assertFalse(ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY));
    }

    @Test
    public void testRequireAdditionalModuleReturnsTypedResult() {
        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY);
        assertTrue(ModuleManager.addAdditionalModule(TEST_ADDITIONAL_KEY, "module-value"));

        ProcessingResult<String> result = ModuleManager.requireAdditionalModule(TEST_ADDITIONAL_KEY, String.class);

        assertTrue(result.getSuccess());
        assertEquals("module-value", result.getData());
    }

    @Test
    public void testRequireAdditionalModuleRejectsWrongType() {
        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY);
        assertTrue(ModuleManager.addAdditionalModule(TEST_ADDITIONAL_KEY, "module-value"));

        ProcessingResult<Integer> result = ModuleManager.requireAdditionalModule(TEST_ADDITIONAL_KEY, Integer.class);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testRequireTypedModule() {
        TestTypedModule module = new TestTypedModule();
        ModuleManager.removeModule(TestTypedModule.class);

        assertFalse(ModuleManager.requireModule(TestTypedModule.class).getSuccess());
        assertTrue(ModuleManager.addModule(TestTypedModule.class, module));

        ProcessingResult<TestTypedModule> result = ModuleManager.requireModule(TestTypedModule.class);

        assertTrue(result.getSuccess());
        assertSame(module, result.getData());
    }

    @Test
    public void testSharedModuleRegistryBacksTypedAccessors() {
        SecretManager defaultSecretManager = ModuleManager.getSecretManager();
        assertNotNull(defaultSecretManager);

        try {
            SecretManager replacement = new SecretManager();
            assertTrue(ModuleManager.replaceModule(SecretManager.class, replacement));
            assertSame(replacement, ModuleManager.getSecretManager());

            assertTrue(ModuleManager.removeModule(SecretManager.class));
            assertNull(ModuleManager.getSecretManager());
        }
        finally {
            ModuleManager.removeModule(SecretManager.class);
            ModuleManager.addModule(SecretManager.class, defaultSecretManager);
        }

        assertSame(defaultSecretManager, ModuleManager.getSecretManager());
    }

    @Test
    public void testCoreRuntimeStatusCapturesModuleState() {
        TestTypedModule module = new TestTypedModule();
        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_KEY);
        ModuleManager.removeModule(TestTypedModule.class);

        assertTrue(ModuleManager.addAdditionalModule(TEST_ADDITIONAL_KEY, "module-value"));
        assertTrue(ModuleManager.addModule(TestTypedModule.class, module));

        CoreRuntimeStatus status = CoreRuntimeStatus.capture();

        assertTrue(status.ADDITIONAL_MODULE_KEYS.contains(TEST_ADDITIONAL_KEY));
        assertTrue(status.TYPED_MODULE_TYPES.contains(TestTypedModule.class));
        assertTrue(status.ADDITIONAL_MODULE_COUNT >= 1);
        assertTrue(status.TYPED_MODULE_COUNT >= 1);
        assertNotNull(status.CORE_STATE);
        assertNotNull(status.CREATED_AT);
    }

    @Test
    public void testCoreRuntimeStatusReportsRemovedSeededModule() {
        MainConfigurations defaultMainConfigurations = ModuleManager.getMainConfigurations();
        assertNotNull(defaultMainConfigurations);

        try {
            assertTrue(ModuleManager.removeModule(MainConfigurations.class));
            assertNull(ModuleManager.getMainConfigurations());

            CoreRuntimeStatus status = CoreRuntimeStatus.capture();

            assertFalse(status.MAIN_CONFIGURATIONS_AVAILABLE);
            assertEquals("not-set", status.CORE_VERSION);
            assertEquals("not-set", status.APP_NAME);
            assertFalse(status.CORE_AUTO_START);
            assertFalse(status.IS_APP_ACTIVE);
            assertTrue(status.SECRET_MANAGER_AVAILABLE);
        }
        finally {
            ModuleManager.removeModule(MainConfigurations.class);
            ModuleManager.addModule(MainConfigurations.class, defaultMainConfigurations);
        }

        CoreRuntimeStatus restoredStatus = CoreRuntimeStatus.capture();
        assertTrue(restoredStatus.MAIN_CONFIGURATIONS_AVAILABLE);
        assertEquals(defaultMainConfigurations.CORE_VERSION, restoredStatus.CORE_VERSION);
    }

    @Test
    public void testCoreRuntimeStatusModuleSetsAreImmutable() {
        CoreRuntimeStatus status = CoreRuntimeStatus.capture();

        assertThrows(UnsupportedOperationException.class, new Executable() {
            @Override
            public void execute() {
                status.ADDITIONAL_MODULE_KEYS.add("new-key");
            }
        });
        assertThrows(UnsupportedOperationException.class, new Executable() {
            @Override
            public void execute() {
                status.TYPED_MODULE_TYPES.add(ModuleManagerRuntimeTest.class);
            }
        });
        assertThrows(UnsupportedOperationException.class, new Executable() {
            @Override
            public void execute() {
                status.SECRET_KEYS.add("new-secret");
            }
        });
    }

    private static class TestTypedModule {

    }
}
