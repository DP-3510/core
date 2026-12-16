package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.CoreRuntimeStatus;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

public class ModuleManagerRuntimeTest {

    private static final String TEST_ADDITIONAL_KEY = "test-runtime-additional-module";

    @AfterEach
    public void cleanModules() {
        // the official test hook restores the post-seed registry state —
        // stronger than removing only this class's own keys
        ModuleManager.resetForTests();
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
        LxSecretStoreInt defaultSecretManager = ModuleManager.getSecretManager();
        assertNotNull(defaultSecretManager);

        try {
            LxSecretStoreInt replacement = new SecretManagerModule();
            assertTrue(ModuleManager.replaceModule(LxSecretStoreInt.class, replacement));
            assertSame(replacement, ModuleManager.getSecretManager());

            assertTrue(ModuleManager.removeModule(LxSecretStoreInt.class));
            assertNull(ModuleManager.getSecretManager());
        }
        finally {
            ModuleManager.removeModule(LxSecretStoreInt.class);
            ModuleManager.addModule(LxSecretStoreInt.class, defaultSecretManager);
        }

        assertSame(defaultSecretManager, ModuleManager.getSecretManager());
    }

    @Test
    public void testSetTerminalProgressControllerWritesTypedAndKeyedEntries() {
        ModuleManager.initTerminalProgressController();
        LxProgressControllerInt original = ModuleManager.getTerminalProgressController();
        assertNotNull(original);

        TerminalProgressControllerModule replacement = new TerminalProgressControllerModule();

        try {
            ModuleManager.setTerminalProgressController(replacement);

            assertSame(replacement, ModuleManager.getTerminalProgressController());
            assertSame(replacement, ModuleManager.getModule(LxProgressControllerInt.class));
            assertSame(replacement, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));
        }
        finally {
            ModuleManager.setTerminalProgressController(original);
        }

        assertSame(original, ModuleManager.getTerminalProgressController());
        assertSame(original, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));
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
        MainModule defaultMainModule = ModuleManager.getMainModule();
        assertNotNull(defaultMainModule);

        try {
            assertTrue(ModuleManager.removeModule(MainModule.class));
            assertNull(ModuleManager.getMainModule());

            CoreRuntimeStatus status = CoreRuntimeStatus.capture();

            assertFalse(status.MAIN_MODULE_AVAILABLE);
            assertEquals("not-set", status.CORE_VERSION);
            assertEquals("not-set", status.APP_NAME);
            assertFalse(status.CORE_AUTO_START);
            assertFalse(status.IS_APP_ACTIVE);
            assertTrue(status.SECRET_MANAGER_AVAILABLE);
        }
        finally {
            ModuleManager.removeModule(MainModule.class);
            ModuleManager.addModule(MainModule.class, defaultMainModule);
        }

        CoreRuntimeStatus restoredStatus = CoreRuntimeStatus.capture();
        assertTrue(restoredStatus.MAIN_MODULE_AVAILABLE);
        assertEquals(defaultMainModule.CORE_VERSION, restoredStatus.CORE_VERSION);
    }

    // ur-17 gap G-3 — ModuleManager.registerConsumerRegistryStore defensive
    // no-op branches: null arg, root-flagged store, missing manager,
    // already-registered idempotent skip and the exception swallow path
    // were only covered on the happy path (RBMT)
    @Test
    public void testRegisterConsumerRegistryStoreNoOpBranches() {
        ModuleManager.resetForTests();

        RegistryModule store = new RegistryModule("mat07-consumer-store", false);

        // no bootstrap manager installed -> the call is a silent no-op
        ModuleManager.registerConsumerRegistryStore(store);
        assertNull(ModuleManager.getRegistryManager());

        // install a fresh manager under the reserved fixed-root key — the
        // same slot RegistryBootstrapModule populates during bootstrap
        RegistryManagerModule manager = new RegistryManagerModule();
        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, manager);

        // null arg and root-flagged stores are rejected before any lookup
        ModuleManager.registerConsumerRegistryStore(null);
        ModuleManager.registerConsumerRegistryStore(new RegistryModule("mat07-root-store", true));
        assertNull(manager.getRegistry("mat07-root-store"));

        // the non-root consumer store self-registers lazily
        ModuleManager.registerConsumerRegistryStore(store);
        assertSame(store, manager.getRegistry("mat07-consumer-store"));
        assertEquals(1, manager.getRegistryIds().size());

        // a second call hits the already-registered skip branch — still
        // exactly one registration, no error surfaced
        ModuleManager.registerConsumerRegistryStore(store);
        assertEquals(1, manager.getRegistryIds().size());

        // a different store instance carrying an already-registered id is
        // skipped the same way
        ModuleManager.registerConsumerRegistryStore(new RegistryModule("mat07-consumer-store", false));
        assertSame(store, manager.getRegistry("mat07-consumer-store"));
        assertEquals(1, manager.getRegistryIds().size());

        // the exception swallow path: a store whose isRoot() throws must
        // not propagate — the facade catches and only logs
        RegistryModule throwingStore = new RegistryModule("mat07-throwing-store", false) {
            @Override
            public boolean isRoot() {
                throw new RuntimeException("probe failure on purpose");
            }
        };

        ModuleManager.registerConsumerRegistryStore(throwingStore);
        assertNull(manager.getRegistry("mat07-throwing-store"));
    }

    // ur-17 gap G-3 (continued) — consumer stores keep self-registering
    // AFTER the bootstrap phase completes: that lazy post-bootstrap path
    // is the designed behaviour for modules created after the window
    // closed (secret store, terminal command registry, ...)
    @Test
    public void testRegisterConsumerRegistryStoreAfterBootstrapCompletion() {
        ModuleManager.resetForTests();

        ProcessingResult<RegistryManagerModule> created = RegistryManagerModule.createWithRootRegistry("mat07-g3-root");
        assertTrue(created.getSuccess());
        RegistryManagerModule manager = created.getData();

        assertTrue(manager.completeBootstrap().getSuccess());
        assertEquals(RegistryBootstrapPhase.COMPLETED, manager.getBootstrapPhase());

        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, manager);

        RegistryModule store = new RegistryModule("mat07-post-bootstrap-store", false);
        ModuleManager.registerConsumerRegistryStore(store);

        assertSame(store, manager.getRegistry("mat07-post-bootstrap-store"),
            "A non-root consumer store must still self-register after bootstrap COMPLETED.");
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
