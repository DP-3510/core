package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.CoreRuntimeStatus;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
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

    // audit F39 — registerConsumerRegistryStore id collision: a DIFFERENT
    // instance already occupying the store id must surface a SECURITY log
    // line (the facade stays void for BC) while the registered store
    // wins; re-registering the SAME instance stays an idempotent no-op
    @Test
    public void testRegisterConsumerRegistryStoreDifferentInstanceCollision() {
        ModuleManager.resetForTests();

        RegistryManagerModule manager = new RegistryManagerModule();
        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, manager);

        RegistryModule store = new RegistryModule("mat07-collision-store", false);
        ModuleManager.registerConsumerRegistryStore(store);
        assertSame(store, manager.getRegistry("mat07-collision-store"));

        CollisionCapture capture = new CollisionCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);

        try {
            // a different instance under the same id is a collision: the
            // facade keeps the registered store and reports SECURITY
            ModuleManager.registerConsumerRegistryStore(new RegistryModule("mat07-collision-store", false));
            assertSame(store, manager.getRegistry("mat07-collision-store"));
            assertEquals(1, manager.getRegistryIds().size());

            assertEquals(1, capture.getCollisionLines().size());
            assertTrue(capture.getCollisionLines().get(0).contains("mat07-collision-store"));

            // the same instance re-registering is idempotent — no new
            // SECURITY collision line
            capture.reset();
            ModuleManager.registerConsumerRegistryStore(store);
            assertTrue(capture.getCollisionLines().isEmpty());
            assertSame(store, manager.getRegistry("mat07-collision-store"));
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(capture);
        }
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

    // audit F44 — the degraded-mode flag is a one-way latch: the public
    // setter ignores false writes so no in-process caller can silently
    // un-degrade the shed guards; only the test seams can clear it
    @Test
    public void testOutOfMemoryDetectedSetterIsMarkOnly() {
        ModuleManager.resetOutOfMemoryDetectedForTests();
        assertFalse(ModuleManager.isOutOfMemoryDetected());

        ModuleManager.setOutOfMemoryDetected(false);
        assertFalse(ModuleManager.isOutOfMemoryDetected(), "a false write must be ignored — the flag cannot be unset through the public setter");

        ModuleManager.setOutOfMemoryDetected(true);
        assertTrue(ModuleManager.isOutOfMemoryDetected());

        ModuleManager.setOutOfMemoryDetected(false);
        assertTrue(ModuleManager.isOutOfMemoryDetected(), "the flag must stay latched once detected");

        ModuleManager.resetOutOfMemoryDetectedForTests();
        assertFalse(ModuleManager.isOutOfMemoryDetected(), "the test seam must still be able to clear the flag");
    }

    // audit F45 — lifecycle transition validation: forward-only progress
    // states, FAILED/TERMINATED terminal latch, SHUTTING_DOWN -> TERMINATED
    @Test
    public void testCoreLifecycleStatusRejectsIllegalTransitions() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "test baseline.");
        assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        // legit forward transitions
        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.BASIC_STARTED, "basic bootstrap done.");
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "bootstrap done.");
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        // backward progress transition is rejected and does not store
        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.BASIC_STARTED, "illegal rollback.");
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());
        assertEquals("bootstrap done.", ModuleManager.getCoreLifecycleStatus().getMessage(), "a rejected transition must not overwrite the stored status");

        // FAILED is reachable from a pre-terminal state
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.STARTED, "bootstrap done.");
        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "bootstrap failed.");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        // FAILED latches: no outgoing transitions at all, including a
        // bootstrap retry back to STARTED and a shutdown entry
        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "retry bootstrap.");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.SHUTTING_DOWN, "shutdown during failed state.");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.TERMINATED, "terminate during failed state.");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        // the shutdown path: SHUTTING_DOWN -> TERMINATED is the only
        // permitted exit, and TERMINATED then latches the same way
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.STARTED, "bootstrap done.");
        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.SHUTTING_DOWN, "shutdown started.");
        assertEquals(CoreLifecycleState.SHUTTING_DOWN, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "illegal resume.");
        assertEquals(CoreLifecycleState.SHUTTING_DOWN, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.TERMINATED, "shutdown done.");
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "illegal restart.");
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.SHUTTING_DOWN, "illegal re-shutdown.");
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // audit F45 — same-state re-mark on a non-terminal state is an
    // idempotent write, not a transition; the test seam bypasses
    // validation for arbitrary restores
    @Test
    public void testCoreLifecycleStatusSameStateRemarkAndTestSeam() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.STARTED, "first mark.");

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "second mark.");
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());
        assertEquals("second mark.", ModuleManager.getCoreLifecycleStatus().getMessage(), "an idempotent same-state write must still update the message");

        // the test seam writes backward/terminal states the production
        // setter would reject — restores stay possible for tests
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "restored baseline.");
        assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState());
        assertEquals("restored baseline.", ModuleManager.getCoreLifecycleStatus().getMessage());
    }

    // audit F45 / review-mm-1 B1 — CORE_LIFECYCLE_LOCK must make the
    // read-check-write pair atomic: racing writers can only store
    // transitions the table permits. The lifecycle write capture counts
    // every permitted store (typed-entry INFO line) and every guard
    // rejection (transition ERROR line), so each concurrent write is
    // accounted for exactly once
    @Test
    public void testConcurrentLifecycleWritesSerializeUnderLifecycleLock() throws Exception {
        final int WRITER_COUNT = 12;

        LifecycleWriteCapture capture = new LifecycleWriteCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);

        try {
            // terminal-latch race: from SHUTTING_DOWN only TERMINATED is
            // permitted; racing writers also attempt STARTED, FAILED and
            // BASIC_STARTED — with the lock exactly one TERMINATED write
            // stores and every other write, legal-target duplicates
            // included, hits the guard
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "race baseline: shutting down.");
            capture.reset();

            runLifecycleWriters(WRITER_COUNT, new CoreLifecycleState[] {
                CoreLifecycleState.TERMINATED,
                CoreLifecycleState.STARTED,
                CoreLifecycleState.FAILED,
                CoreLifecycleState.BASIC_STARTED
            }, "latch-");

            assertEquals(1, capture.getStoreCount(), "exactly one concurrent TERMINATED write may reach the store");
            assertEquals(WRITER_COUNT - 1, capture.getRejectCount(), "every losing writer must hit the transition guard");
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());

            // mixed race: writers attempt forward, backward and terminal
            // writes at once from NOT_STARTED — every call must produce
            // exactly one store-or-reject log line and the stored state
            // must stay a legal outcome of the transition table
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "race baseline: not started.");
            capture.reset();

            runLifecycleWriters(WRITER_COUNT, new CoreLifecycleState[] {
                CoreLifecycleState.BASIC_STARTED,
                CoreLifecycleState.STARTED,
                CoreLifecycleState.FAILED,
                CoreLifecycleState.SHUTTING_DOWN,
                CoreLifecycleState.TERMINATED
            }, "mixed-");

            assertTrue(capture.getStoreCount() >= 1, "at least one racing write must be permitted");
            assertEquals(WRITER_COUNT, capture.getStoreCount() + capture.getRejectCount(),
                "every concurrent lifecycle write must be accounted for by a store or a transition-guard rejection");

            CoreLifecycleState finalState = ModuleManager.getCoreLifecycleStatus().getState();
            assertTrue(finalState == CoreLifecycleState.BASIC_STARTED
                    || finalState == CoreLifecycleState.STARTED
                    || finalState == CoreLifecycleState.FAILED
                    || finalState == CoreLifecycleState.SHUTTING_DOWN
                    || finalState == CoreLifecycleState.TERMINATED,
                "the stored lifecycle state [" + finalState + "] is not a legal outcome of the racing writes");
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(capture);
        }
    }

    // starts writerCount threads that all attempt setCoreLifecycleStatus
    // with targets[writerIndex % targets.length] on a shared start gate,
    // then joins them — the race window is the read-check-write pair
    // inside CORE_LIFECYCLE_LOCK
    private static void runLifecycleWriters(
        int writerCount,
        CoreLifecycleState[] targets,
        String messagePrefix
    ) throws InterruptedException {
        final CountDownLatch ready = new CountDownLatch(writerCount);
        final CountDownLatch start = new CountDownLatch(1);
        final List<Thread> writers = new ArrayList<>();

        for (int i = 0; i < writerCount; i++) {
            final int writerIndex = i;
            Thread writer = new Thread(new Runnable() {
                @Override
                public void run() {
                    ready.countDown();

                    try {
                        start.await();
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    ModuleManager.setCoreLifecycleStatus(
                        targets[writerIndex % targets.length],
                        messagePrefix + writerIndex + "-" + targets[writerIndex % targets.length].name()
                    );
                }
            });
            writers.add(writer);
            writer.start();
        }

        ready.await();
        start.countDown();

        for (int i = 0; i < writers.size(); i++)
            writers.get(i).join();
    }

    // captures SECURITY log lines whose message reports a registry id
    // collision — the observable surface of the void
    // registerConsumerRegistryStore facade (audit F39)
    private static final class CollisionCapture implements LxLogInterceptorInt {

        private final List<String> COLLISION_LINES = new ArrayList<>();

        public void reset() {
            this.COLLISION_LINES.clear();
        }

        public List<String> getCollisionLines() {
            return this.COLLISION_LINES;
        }

        @Override
        public String getInterceptorId() {
            return "mat07-collision-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getLogStatus() == LogStatus.SECURITY
                && event.getMessage() != null
                && event.getMessage().contains("collision"))
                this.COLLISION_LINES.add(event.getMessage());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

    // counts lifecycle write outcomes observed in the log stream: every
    // permitted setCoreLifecycleStatus store emits one typed-entry INFO
    // line naming CoreLifecycleStatus and every guard rejection emits
    // one transition ERROR line — thread-safe because the racing writer
    // threads produce the events concurrently (review-mm-1 B1)
    private static final class LifecycleWriteCapture implements LxLogInterceptorInt {

        private final AtomicInteger STORE_COUNT = new AtomicInteger();
        private final AtomicInteger REJECT_COUNT = new AtomicInteger();

        public void reset() {
            this.STORE_COUNT.set(0);
            this.REJECT_COUNT.set(0);
        }

        public int getStoreCount() {
            return this.STORE_COUNT.get();
        }

        public int getRejectCount() {
            return this.REJECT_COUNT.get();
        }

        @Override
        public String getInterceptorId() {
            return "mm-runtime-lifecycle-write-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            String message = event.getMessage();

            if (message != null && message.contains(CoreLifecycleStatus.class.getName()))
                this.STORE_COUNT.incrementAndGet();
            else if (message != null && message.contains("Cannot transition the core lifecycle"))
                this.REJECT_COUNT.incrementAndGet();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

    private static class TestTypedModule {

    }
}
