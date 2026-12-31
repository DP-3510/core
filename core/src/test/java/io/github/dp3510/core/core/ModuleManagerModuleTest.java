package io.github.dp3510.core.core;
// java
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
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
    public void testStoreFixedRootModuleRejectsMismatchedFixedRootPair() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        TerminalModule terminal = new TerminalModule();
        Object networkSenderBefore = registry.getModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY);
        Object terminalKeyBefore = registry.getModule(ModuleManagerModule.TERMINAL_KEY);
        TerminalModule typedTerminalBefore = registry.getModule(TerminalModule.class);

        // ur-06/DEV-002: both the type and the key are fixed-root members,
        // but the pair is not declared — the mismatched store must be
        // rejected and neither entry may change
        registry.storeFixedRootModule(TerminalModule.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, terminal);
        assertSame(networkSenderBefore, registry.getModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY), "A mismatched fixed root pair must not touch the keyed entry.");
        assertSame(typedTerminalBefore, registry.getModule(TerminalModule.class), "A mismatched fixed root pair must not touch the typed entry.");

        // the swapped mismatch is rejected the same way
        registry.storeFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.TERMINAL_KEY, new NetworkRequestSenderModule());
        assertSame(terminalKeyBefore, registry.getModule(ModuleManagerModule.TERMINAL_KEY), "The swapped mismatched pair must not touch the terminal keyed entry.");
        assertSame(networkSenderBefore, registry.getModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY), "The swapped mismatched pair must not touch the network sender keyed entry.");

        // a fixed-root key without a declared typed counterpart
        // (REGISTRY_MANAGER_KEY) cannot be claimed through the 3-arg store
        Object registryManagerBefore = registry.getModule(ModuleManagerModule.REGISTRY_MANAGER_KEY);
        registry.storeFixedRootModule(TerminalModule.class, ModuleManagerModule.REGISTRY_MANAGER_KEY, terminal);
        assertSame(registryManagerBefore, registry.getModule(ModuleManagerModule.REGISTRY_MANAGER_KEY), "A keyed-only fixed root key must not be claimed by a typed store.");
        assertSame(typedTerminalBefore, registry.getModule(TerminalModule.class));
    }

    @Test
    public void testStoreFixedRootModuleAcceptsAllDeclaredPairs() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        assertDeclaredFixedRootPairStores(ModuleManagerModule.class, ModuleManagerModule.MODULE_REGISTRY_KEY, registry);
        assertDeclaredFixedRootPairStores(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY, new TerminalModule());
        assertDeclaredFixedRootPairStores(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, new TerminalProgressControllerModule());
        assertDeclaredFixedRootPairStores(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new NetworkRequestSenderModule());
    }

    @Test
    public void testFixedRootPairStoreIsAtomicUnderConcurrency() throws Exception {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();
        RegistryModule store = registry.getRegistryStore();

        // start from the absent state so the test also covers the
        // absent -> present transition, not only replace-updates
        LxNetworkClientInt typedBefore = registry.getModule(LxNetworkClientInt.class);
        TestSupport.uninstallFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY);

        final int writerCount = 5;
        final int iterationsPerWriter = 20;
        final CountDownLatch writersDone = new CountDownLatch(writerCount);
        final AtomicInteger invariantViolations = new AtomicInteger(0);
        final AtomicInteger snapshotsObserved = new AtomicInteger(0);

        Thread[] writers = new Thread[writerCount];
        for (int w = 0; w < writerCount; w++) {
            writers[w] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        for (int i = 0; i < iterationsPerWriter; i++)
                            registry.storeFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new NetworkRequestSenderModule());
                    }
                    finally {
                        writersDone.countDown();
                    }
                }
            });
            writers[w].start();
        }

        // every reader takes ONE consistent getEntries() snapshot per poll
        // and requires the typed and keyed entries of the declared pair to
        // be present-or-absent together AND to reference the same module —
        // a non-atomic dual write would expose windows where only one side
        // is visible or the two sides diverge
        Thread[] readers = new Thread[4];
        for (int r = 0; r < readers.length; r++) {
            readers[r] = new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean firstPass = true;
                    while (firstPass || writersDone.getCount() > 0) {
                        firstPass = false;
                        Set<LxRegistryEntryInt> snapshot = store.getEntries();
                        Object typedModule = null;
                        Object keyedModule = null;
                        boolean typedPresent = false;
                        boolean keyedPresent = false;

                        for (Iterator<LxRegistryEntryInt> it = snapshot.iterator(); it.hasNext();) {
                            LxRegistryEntryInt entry = it.next();
                            if (entry.getState() != RegistryEntryState.ACTIVE)
                                continue;

                            if (LxNetworkClientInt.class.equals(entry.getType())) {
                                typedPresent = true;
                                typedModule = entry.getEntry();
                            }

                            if (ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY.equals(entry.getKey())) {
                                keyedPresent = true;
                                keyedModule = entry.getEntry();
                            }
                        }

                        snapshotsObserved.incrementAndGet();
                        if (typedPresent != keyedPresent || (typedPresent && typedModule != keyedModule))
                            invariantViolations.incrementAndGet();
                    }
                }
            });
            readers[r].start();
        }

        for (int w = 0; w < writerCount; w++)
            writers[w].join();
        for (int r = 0; r < readers.length; r++)
            readers[r].join();

        assertTrue(snapshotsObserved.get() > 0, "The concurrency probe must observe at least one registry snapshot.");
        assertEquals(0, invariantViolations.get(), "No observer may see the typed fixed root entry without the keyed entry (or vice versa), and both must reference the same module.");

        // the pair converged: a final store is visible under both keys
        NetworkRequestSenderModule last = new NetworkRequestSenderModule();
        registry.storeFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, last);
        assertSame(last, registry.getModule(LxNetworkClientInt.class));
        assertSame(last, registry.getModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));

        // restore the pre-test state
        if (typedBefore == null)
            TestSupport.uninstallFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY);
        else
            registry.storeFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, typedBefore);
    }

    // mat-07 — ModuleManager-level concurrent access on the keyed
    // (non-fixed-root) module store: concurrent first-writer-wins adds
    // have exactly one winner and concurrent removes have exactly one
    // winner; the underlying RegistryModule store serializes both under
    // MUTATION_LOCK so no interleaving can double-register or
    // double-remove
    @Test
    public void testKeyedAdditionalModuleConcurrentAddAndRemoveHaveSingleWinners() throws Exception {
        final String key = "mat07-concurrent-keyed-module";

        ModuleManager.removeAdditionalModule(key);

        final int contenders = 6;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger addWinners = new AtomicInteger(0);
        final AtomicInteger[] addResults = new AtomicInteger[contenders];
        final Object[] markers = new Object[contenders];

        Thread[] adders = new Thread[contenders];
        for (int t = 0; t < contenders; t++) {
            final int index = t;
            markers[index] = new Object();
            adders[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        addResults[index] = new AtomicInteger(ModuleManager.addAdditionalModule(key, markers[index]) ? 1 : 0);
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            adders[t].start();
        }

        start.countDown();
        for (int t = 0; t < contenders; t++) {
            adders[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(adders[t].isAlive(), "Adder [" + t + "] did not finish.");
            if (addResults[t] != null)
                addWinners.addAndGet(addResults[t].get());
        }

        assertEquals(1, addWinners.get(), "Exactly one concurrent addAdditionalModule must win the absent key.");

        Object stored = ModuleManager.getAdditionalModules(key);
        assertNotNull(stored);

        boolean markerFound = false;
        for (int t = 0; t < contenders; t++) {
            if (stored == markers[t])
                markerFound = true;
        }
        assertTrue(markerFound, "The stored module must be one of the contenders' markers.");

        ModuleManager.removeAdditionalModule(key);
    }

    @Test
    public void testKeyedAdditionalModuleConcurrentRemoveHasSingleWinner() throws Exception {
        final String key = "mat07-concurrent-remove-module";
        final Object marker = new Object();

        ModuleManager.removeAdditionalModule(key);
        assertTrue(ModuleManager.addAdditionalModule(key, marker));

        final int contenders = 6;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger removeWinners = new AtomicInteger(0);
        final AtomicInteger[] removeResults = new AtomicInteger[contenders];

        Thread[] removers = new Thread[contenders];
        for (int t = 0; t < contenders; t++) {
            final int index = t;
            removers[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        removeResults[index] = new AtomicInteger(ModuleManager.removeAdditionalModule(key) ? 1 : 0);
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            removers[t].start();
        }

        start.countDown();
        for (int t = 0; t < contenders; t++) {
            removers[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(removers[t].isAlive(), "Remover [" + t + "] did not finish.");
            if (removeResults[t] != null)
                removeWinners.addAndGet(removeResults[t].get());
        }

        assertEquals(1, removeWinners.get(), "Exactly one concurrent removeAdditionalModule must win.");
        assertFalse(ModuleManager.existAdditionalModules(key));
        assertNull(ModuleManager.getAdditionalModules(key));

        ModuleManager.removeAdditionalModule(key);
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
        assertNotNull(ModuleManager.getVariables());
        assertNotNull(ModuleManager.getSecretManager());
        assertNotNull(ModuleManager.getExecutionModule());
        assertNull(ModuleManager.getAdditionalModules("ki05-reset-test-key"));
        assertFalse(registry.getBuilderRegistry().existBuilder("ki05-reset-test-builder"));
        assertFalse(registry.getModuleFactoryRegistry().existFactory("ki05-reset-test-factory"));
        assertEquals("not-set", ModuleManager.getAppVersion());
        assertNull(ModuleManager.getModule(LxProgressControllerInt.class));
    }

    @Test
    public void testModuleStoreIsBackedByUniversalRegistry() {
        // ur-05: the typed/keyed module entries live in a NON-ROOT
        // universal RegistryModule — consumer-owned lock domain kept
        // UNLOCKED so module registration continues post-bootstrap — and
        // every entry carries registry metadata (owner, timestamp, state)
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();
        RegistryModule store = registry.getRegistryStore();

        assertNotNull(store);
        assertFalse(store.isRoot(), "The module store must be a consumer-owned NON-ROOT registry.");
        assertEquals(RegistryLockState.UNLOCKED, store.getLockState());

        // the self-registration typed entry is fixed-root protected, so it
        // is present regardless of test-order pollution of the other seeds
        ProcessingResult<LxRegistryEntryInt> typedEntry = store.getEntry(ModuleManagerModule.class);
        assertTrue(typedEntry.getSuccess(), "The seeded typed entry must have registry metadata: " + typedEntry.getMessage());
        assertEquals(store.getRegistryId(), typedEntry.getData().getRegistryId());
        assertEquals(ModuleManagerModule.class, typedEntry.getData().getType());
        assertSame(registry, typedEntry.getData().getEntry());
        assertEquals(RegistryEntryState.ACTIVE, typedEntry.getData().getState());
        assertNotNull(typedEntry.getData().getOwner());
        assertTrue(typedEntry.getData().getRegisteredAtMicros() > 0);

        ProcessingResult<LxRegistryEntryInt> keyedEntry = store.getEntry(ModuleManagerModule.MODULE_REGISTRY_KEY);
        assertTrue(keyedEntry.getSuccess(), "The self-registration keyed entry must have registry metadata: " + keyedEntry.getMessage());
        assertEquals(ModuleManagerModule.MODULE_REGISTRY_KEY, keyedEntry.getData().getKey());
        assertSame(registry, keyedEntry.getData().getEntry());

        // the builder and module-factory registries are universal stores too
        assertNotNull(registry.getBuilderRegistry().getRegistryStore());
        assertFalse(registry.getBuilderRegistry().getRegistryStore().isRoot());
        assertNotNull(registry.getModuleFactoryRegistry().getRegistryStore());
        assertFalse(registry.getModuleFactoryRegistry().getRegistryStore().isRoot());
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

    // lifecycle-hardening a-02 — the three module-domain stores
    // (MODULE_STORE + builder/factory stores) carry the core lifecycle
    // mutation gate installed inside ModuleManagerModule's ctor: once
    // the lifecycle latches FAILED every module mutation path — facade
    // typed/keyed writes, builder/factory registration and even the raw
    // store bypass — is denied while reads stay open
    @Test
    public void testModuleDomainStoresAreLifecycleGated() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "a-02 baseline.");

        try {
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.FAILED, "forced-failed.");

            assertFalse(ModuleManager.addModule(String.class, "a-02-value"), "typed add must be denied after FAILED.");
            assertFalse(ModuleManager.replaceModule(DebuggingModule.class, new DebuggingModule()), "typed replace must be denied after FAILED.");
            assertFalse(ModuleManager.removeModule(DebuggingModule.class), "typed remove must be denied after FAILED.");
            assertFalse(ModuleManager.addAdditionalModule("a-02-keyed", new Object()), "keyed add must be denied after FAILED.");
            assertFalse(ModuleManager.replaceAdditionalModule("a-02-keyed", new Object()), "keyed replace must be denied after FAILED.");
            assertFalse(ModuleManager.removeAdditionalModule("a-02-keyed"), "keyed remove must be denied after FAILED.");

            assertFalse(registry.getBuilderRegistry().addBuilder("a-02-builder", new LxBuildableInt<Object>() {
                @Override
                public ProcessingResult<Object> build() {
                    return ProcessingResult.success(LogStatus.INFO, "The a-02 test builder was invoked.");
                }
            }), "builder registration must be denied after FAILED — the builder store is module-domain.");

            assertFalse(registry.getModuleFactoryRegistry().addFactory("a-02-factory", new LxModuleFactoryInt<Object>() {
                @Override
                public ProcessingResult<Object> create() {
                    return ProcessingResult.success(LogStatus.INFO, "The a-02 test factory was invoked.");
                }
            }), "factory registration must be denied after FAILED — the factory store is module-domain.");

            // the raw MODULE_STORE bypass is covered by the same gate —
            // getRegistryStore() consumers cannot escape it
            ProcessingResult<Boolean> directStoreWrite = registry.getRegistryStore().register("a-02-owner", Long.class, 1L);
            assertFalse(directStoreWrite.getSuccess(), "a direct MODULE_STORE write must be denied after FAILED.");
            assertEquals(LogStatus.WARNING, directStoreWrite.getLogStatus());

            // reads stay open in the terminal state
            assertNotNull(ModuleManager.getMainModule());
            assertNotNull(registry.getBuilderRegistry().getBuilderKeys());
            assertTrue(registry.getRegistryStore().getRegisteredTypes().contains(MainModule.class));
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // additional-module facade honesty (a-02 follow-up): the three
    // keyed facade methods (addAdditionalModule/replaceAdditionalModule/
    // removeAdditionalModule) now run the SAME terminal-lifecycle
    // pre-check the typed setters run — post-terminal they return false
    // WITHOUT reaching the store (the store gate would deny anyway) and
    // leave the keyed entry untouched; isModuleRegistryWritable() is the
    // public predicate the config-reload consumers use to fail honestly
    // BEFORE attempting a swap the gate would deny
    @Test
    public void testAdditionalModuleFacadeRejectsOnTerminalLifecycle() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "a-02 baseline.");

        String key = "a02-additional-facade";
        Object first = new Object();
        Object second = new Object();

        try {
            assertTrue(ModuleManager.isModuleRegistryWritable(), "NOT_STARTED must permit module writes.");
            assertTrue(ModuleManager.addAdditionalModule(key, first));
            assertSame(first, ModuleManager.getAdditionalModules(key));

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "drain-window.");

            assertFalse(ModuleManager.isModuleRegistryWritable(), "SHUTTING_DOWN must deny module writes.");
            assertFalse(ModuleManager.addAdditionalModule(key, second), "keyed add must be facade-denied during SHUTTING_DOWN.");
            assertFalse(ModuleManager.replaceAdditionalModule(key, second), "keyed replace must be facade-denied during SHUTTING_DOWN.");
            assertFalse(ModuleManager.removeAdditionalModule(key), "keyed remove must be facade-denied during SHUTTING_DOWN.");
            assertSame(first, ModuleManager.getAdditionalModules(key), "denied keyed writes must leave the registered module untouched.");
            assertTrue(ModuleManager.existAdditionalModules(key), "keyed reads stay open during SHUTTING_DOWN.");
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // the public predicate mirrors the store gate's permitted-state
    // matrix exactly: NOT_STARTED/BASIC_STARTED/STARTED writable,
    // FAILED/SHUTTING_DOWN/TERMINATED denied — reloaders branching on
    // it can never disagree with the authoritative MUTATION_LOCK gate
    @Test
    public void testIsModuleRegistryWritableMirrorsTheLifecycleGate() {
        try {
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "writable.");
            assertTrue(ModuleManager.isModuleRegistryWritable());

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.BASIC_STARTED, "writable.");
            assertTrue(ModuleManager.isModuleRegistryWritable());

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.STARTED, "writable.");
            assertTrue(ModuleManager.isModuleRegistryWritable());

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.FAILED, "denied.");
            assertFalse(ModuleManager.isModuleRegistryWritable());

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "denied.");
            assertFalse(ModuleManager.isModuleRegistryWritable());

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "denied.");
            assertFalse(ModuleManager.isModuleRegistryWritable());
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // facade honesty (a-02): the facade fast-path is NOT the enforcement
    // point — the store gate is — but it must suppress the misleading
    // "was set" success event and skip the wasted store call once the
    // lifecycle has latched
    @Test
    public void testFacadeSettersEmitWarningAndSkipStoreAfterFailedLifecycle() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "a-02 baseline.");

        MainModule seededMainModule = ModuleManager.getMainModule();
        assertNotNull(seededMainModule);

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.FAILED, "forced-failed.");

        try {
            MainModule foreignMainModule = new MainModule();
            ModuleManager.setMainModule(foreignMainModule);
            assertSame(seededMainModule, ModuleManager.getMainModule(), "setMainModule must not store after FAILED.");
            assertNotSame(foreignMainModule, ModuleManager.getMainModule());

            ProcessingResult<LxVariablesInt> varResult = ModuleManager.setVariable("A_02_PROBE", "v");
            assertFalse(varResult.getSuccess(), "setVariable must report failure after FAILED.");
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // lazy inits share the same fast-path: post-terminal they must not
    // create the module, must not emit the "was initialized" INFO event,
    // and the lazy getters must tolerate the skipped init (null back)
    @Test
    public void testLazyInitRejectedAfterTerminalLifecycle() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "a-02 baseline.");
        TestSupport.uninstallFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY);
        assertNull(ModuleManager.getModule(LxNetworkClientInt.class));

        try {
            // pre-terminal control: the init works while writable
            ModuleManager.initNetworkClient();
            assertNotNull(ModuleManager.getModule(LxNetworkClientInt.class), "initNetworkClient must work before the lifecycle latches.");

            TestSupport.uninstallFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY);
            assertNull(ModuleManager.getModule(LxNetworkClientInt.class));

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "forced-terminal.");

            ModuleManager.initNetworkClient();
            assertNull(ModuleManager.getModule(LxNetworkClientInt.class), "initNetworkClient must not store after TERMINATED.");
            assertNull(ModuleManager.getNetworkClient(), "the lazy getter must tolerate the skipped init and return null.");
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // F1 consumer-store negative test: a RegistryModule registered via
    // registerConsumerRegistryStore carries NO lifecycle gate — writes
    // during the SHUTTING_DOWN drain window SUCCEED (mirroring the
    // drain-finalization inventory: workloadRegistry.remove,
    // TOKEN_STORE ops, SECRET_STORE useAndClear, COMMAND_REGISTRY ops);
    // terminal protection for consumer stores is exclusively the a-04
    // slot-3 terminateMutations sweep
    @Test
    public void testConsumerRegistryStoreCarriesNoLifecycleGate() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();
        StubRegistryManager stubManager = new StubRegistryManager();
        registry.storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, stubManager);

        try {
            RegistryModule consumerStore = new RegistryModule("a02-consumer-store", false);
            ProcessingResult<Boolean> registration = ModuleManager.tryRegisterConsumerRegistryStore(consumerStore);
            assertTrue(registration.getSuccess(), "the consumer store registration must succeed: " + registration.getMessage());
            assertSame(consumerStore, stubManager.getRegistry("a02-consumer-store"));

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "drain-window.");
            assertTrue(consumerStore.register("consumer-owner", "drain-key", "v").getSuccess(), "consumer store writes must stay legal during the drain window.");
            assertEquals("v", consumerStore.get("drain-key"));

            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "terminal.");
            assertTrue(consumerStore.replace("consumer-owner", "drain-key", "v2").getSuccess(), "consumer stores stay ungated until the a-04 sweep.");
            assertEquals("v2", consumerStore.get("drain-key"));
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // the discarded registryManager.registerRegistry result is now
    // propagated: a manager rejection surfaces as this method's error
    // result instead of a silent success (paired with the a-04 manager
    // gate which will produce such rejections post-COMPLETED/TERMINATED)
    @Test
    public void testTryRegisterConsumerRegistryStorePropagatesManagerRejection() {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();
        StubRegistryManager stubManager = new StubRegistryManager();
        registry.storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, stubManager);

        try {
            stubManager.NEXT_REGISTRATION_RESULT = ProcessingResult.error(LogStatus.WARNING, "stub manager rejection.");

            RegistryModule consumerStore = new RegistryModule("a02-rejected-consumer", false);
            ProcessingResult<Boolean> result = ModuleManager.tryRegisterConsumerRegistryStore(consumerStore);

            assertNotNull(result);
            assertFalse(result.getSuccess(), "the manager rejection must propagate instead of reporting success.");
            assertEquals("stub manager rejection.", result.getMessage());
            assertNull(stubManager.getRegistry("a02-rejected-consumer"), "the rejected store must not be registered.");
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // stores one module through a declared fixed-root pair, asserts both
    // the typed and the keyed entry hold it, then restores the pre-test
    // pair so later tests observe the original state
    private <T> void assertDeclaredFixedRootPairStores(
        Class<T> type,
        String key,
        T module
    ) {
        ModuleManagerModule registry = (ModuleManagerModule) ModuleManager.getModuleRegistry();
        T typedBefore = registry.getModule(type);
        Object keyedBefore = registry.getModule(key);

        registry.storeFixedRootModule(type, key, module);

        assertSame(module, registry.getModule(type), "The typed entry of the declared pair [" + type.getName() + " -> " + key + "] must hold the stored module.");
        assertSame(module, registry.getModule(key), "The keyed entry of the declared pair [" + type.getName() + " -> " + key + "] must hold the stored module.");

        if (typedBefore == null) {
            TestSupport.uninstallFixedRootModule(type, key);
        }
        else {
            registry.storeFixedRootModule(type, key, typedBefore);
            if (keyedBefore != null && keyedBefore != typedBefore)
                registry.storeFixedRootModule(key, keyedBefore);
        }
    }

    // minimal LxRegistryManagerInt stub for the a-02 consumer-store
    // tests: an insertion-ordered map behind the contract surface plus a
    // one-shot configurable registerRegistry outcome so rejection
    // propagation can be exercised without the real bootstrap manager
    private static final class StubRegistryManager implements LxRegistryManagerInt {

        private final java.util.Map<String, LxRegistryInt> REGISTRIES = new java.util.LinkedHashMap<>();
        private ProcessingResult<Boolean> NEXT_REGISTRATION_RESULT = null;

        @Override
        public ProcessingResult<Boolean> registerRegistry(
            LxRegistryInt registry
        ) {
            if (this.NEXT_REGISTRATION_RESULT != null) {
                ProcessingResult<Boolean> result = this.NEXT_REGISTRATION_RESULT;
                this.NEXT_REGISTRATION_RESULT = null;
                return result;
            }

            this.REGISTRIES.put(registry.getRegistryId(), registry);
            return ProcessingResult.success(LogStatus.INFO, "The registry was registered.", true);
        }

        @Override
        public ProcessingResult<Boolean> unregisterRegistry(
            String registryId
        ) {
            this.REGISTRIES.remove(registryId);
            return ProcessingResult.success(LogStatus.INFO, "The registry was unregistered.", true);
        }

        @Override
        public LxRegistryInt getRegistry(
            String registryId
        ) {
            return this.REGISTRIES.get(registryId);
        }

        @Override
        public ProcessingResult<LxRegistryInt> requireRegistry(
            String registryId
        ) {
            LxRegistryInt registry = getRegistry(registryId);
            if (registry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The registry [" + registryId + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The registry was retrieved.", registry);
        }

        @Override
        public Set<String> getRegistryIds() {
            return new java.util.LinkedHashSet<>(this.REGISTRIES.keySet());
        }

        @Override
        public LxRegistryInt getRootRegistry() {
            return null;
        }

        @Override
        public RegistryBootstrapPhase getBootstrapPhase() {
            return RegistryBootstrapPhase.COMPLETED;
        }

        @Override
        public ProcessingResult<RegistryBootstrapPhase> completeBootstrap() {
            return ProcessingResult.success(LogStatus.INFO, "The bootstrap phase is already completed.", RegistryBootstrapPhase.COMPLETED);
        }

        @Override
        public RootProtectionMode getProtectionMode() {
            return null;
        }
    }
}
