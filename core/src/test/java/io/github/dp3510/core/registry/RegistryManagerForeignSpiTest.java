package io.github.dp3510.core.registry;
// java
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// sec-mgr-1 regression coverage: foreign LxRegistryInt SPI must never run
// inside REGISTRIES_LOCK — a hostile or buggy implementation whose
// isRoot()/getLockState() blocks must not park manager operations, and
// reentrant callbacks into the manager must not deadlock
public class RegistryManagerForeignSpiTest {

    @Test
    public void testBlockingForeignIsRootDoesNotParkManagerOperations() throws Exception {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("foreign-registry", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        // arm the block AFTER registration so only the unregister-time
        // isRoot() sample parks
        foreign.armIsRootBlock();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ProcessingResult<Boolean>> unregisterFuture = executor.submit(new UnregisterCallable(manager, "foreign-registry"));

            // the foreign isRoot() call is parked outside REGISTRIES_LOCK
            assertTrue(foreign.awaitIsRootEntered(10, TimeUnit.SECONDS));

            // every manager operation that needs REGISTRIES_LOCK must
            // still complete while the foreign SPI call is blocked
            assertTrue(manager.getRegistryIds().contains("foreign-registry"));
            assertSame(foreign, manager.getRegistry("foreign-registry"));
            assertTrue(manager.registerRegistry(new RegistryModule("probe", false)).getSuccess());
            assertTrue(manager.completeBootstrap().getSuccess());
            assertNull(manager.getRootRegistry());

            foreign.releaseIsRoot();

            ProcessingResult<Boolean> unregistered = unregisterFuture.get(10, TimeUnit.SECONDS);
            assertTrue(unregistered.getSuccess());
            assertNull(manager.getRegistry("foreign-registry"));
        }
        finally {
            foreign.releaseIsRoot();
            executor.shutdownNow();
        }
    }

    @Test
    public void testBlockingForeignGetRegistryIdDoesNotParkManagerOperations() throws Exception {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("foreign-id-blocked", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        ForeignRegistry second = new ForeignRegistry("second-foreign", false);
        second.armRegistryIdBlock();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // a foreign registration parks in the pre-lock
            // getRegistryId() sample; REGISTRIES_LOCK stays free
            Future<ProcessingResult<Boolean>> registerFuture = executor.submit(new RegisterCallable(manager, second));

            assertTrue(second.awaitRegistryIdEntered(10, TimeUnit.SECONDS));

            assertTrue(manager.getRegistryIds().contains("foreign-id-blocked"));
            assertTrue(manager.registerRegistry(new RegistryModule("probe", false)).getSuccess());

            second.releaseRegistryId();

            assertTrue(registerFuture.get(10, TimeUnit.SECONDS).getSuccess());
        }
        finally {
            second.releaseRegistryId();
            executor.shutdownNow();
        }
    }

    @Test
    public void testForeignIsRootReentrantManagerCallbackDoesNotDeadlock() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("reentrant-foreign", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        // the foreign isRoot() sample calls back into the manager while
        // the unregister is being evaluated; because the SPI read runs
        // outside REGISTRIES_LOCK the nested acquisition succeeds
        foreign.setIsRootCallback(new Runnable() {
            @Override
            public void run() {
                manager.getRegistryIds();
                manager.getRegistry("reentrant-foreign");
            }
        });

        ProcessingResult<Boolean> unregistered = manager.unregisterRegistry("reentrant-foreign");
        assertTrue(unregistered.getSuccess());
        assertNull(manager.getRegistry("reentrant-foreign"));
    }

    @Test
    public void testForeignIsRootManagerMutationDuringEvaluationDoesNotDeadlock() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("mutating-foreign", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        // lock-order check: the foreign callback attempts a manager
        // MUTATION (registerRegistry) while its isRoot() is being
        // evaluated for the unregister — no ABBA deadlock is possible
        // because no REGISTRIES_LOCK hold spans the foreign call
        foreign.setIsRootCallback(new Runnable() {
            @Override
            public void run() {
                manager.registerRegistry(new RegistryModule("nested-during-eval", false));
            }
        });

        ProcessingResult<Boolean> unregistered = manager.unregisterRegistry("mutating-foreign");
        assertTrue(unregistered.getSuccess());
        assertTrue(manager.getRegistry("nested-during-eval") instanceof RegistryModule);
    }

    @Test
    public void testForeignRootUnregisterGateAfterBootstrap() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry root = new ForeignRegistry("foreign-root", true);
        root.setLockState(RegistryLockState.LOCKED);

        assertTrue(manager.registerRegistry(root).getSuccess());
        assertSame(root, manager.getRootRegistry());

        assertTrue(manager.completeBootstrap().getSuccess());

        // root unregister while the foreign root reports LOCKED is
        // rejected with the same WARNING contract as RegistryModule
        ProcessingResult<Boolean> locked = manager.unregisterRegistry("foreign-root");
        assertFalse(locked.getSuccess());
        assertEquals(LogStatus.WARNING, locked.getLogStatus());
        assertSame(root, manager.getRootRegistry());

        // once the foreign root reports UNLOCKED the gate opens; the
        // UNLOCKED sample is not atomic with the removal for foreign
        // implementations (documented residual window)
        root.setLockState(RegistryLockState.UNLOCKED);
        assertTrue(manager.unregisterRegistry("foreign-root").getSuccess());
        assertNull(manager.getRootRegistry());
        assertNull(manager.getRegistry("foreign-root"));
    }

    @Test
    public void testForeignRootUnregisterAllowedDuringBootstrapWindow() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry root = new ForeignRegistry("foreign-bootstrap-root", true);
        root.setLockState(RegistryLockState.LOCKED);

        assertTrue(manager.registerRegistry(root).getSuccess());

        // IN_PROGRESS window: unregistration is allowed even while the
        // foreign root reports LOCKED
        assertTrue(manager.unregisterRegistry("foreign-bootstrap-root").getSuccess());
        assertNull(manager.getRootRegistry());
    }

    @Test
    public void testForeignIsRootExceptionReturnsErrorAndReleasesLock() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("throwing-foreign", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        foreign.setThrowOnIsRoot(true);

        // the foreign exception surfaces as an EXCEPTION operation
        // result; REGISTRIES_LOCK was already released when the SPI
        // call ran, so the manager stays fully operational
        ProcessingResult<Boolean> failed = manager.unregisterRegistry("throwing-foreign");
        assertFalse(failed.getSuccess());
        assertEquals(LogStatus.EXCEPTION, failed.getLogStatus());
        assertSame(foreign, manager.getRegistry("throwing-foreign"));

        assertTrue(manager.registerRegistry(new RegistryModule("after-exception", false)).getSuccess());
        assertTrue(manager.getRegistryIds().contains("throwing-foreign"));

        // a healthy retry still completes the unregistration
        foreign.setThrowOnIsRoot(false);
        assertTrue(manager.unregisterRegistry("throwing-foreign").getSuccess());
        assertNull(manager.getRegistry("throwing-foreign"));
    }

    @Test
    public void testForeignGetLockStateExceptionReturnsErrorAndReleasesLock() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry root = new ForeignRegistry("throwing-root", true);

        assertTrue(manager.registerRegistry(root).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());

        root.setThrowOnLockState(true);

        ProcessingResult<Boolean> failed = manager.unregisterRegistry("throwing-root");
        assertFalse(failed.getSuccess());
        assertEquals(LogStatus.EXCEPTION, failed.getLogStatus());
        assertSame(root, manager.getRootRegistry());

        root.setThrowOnLockState(false);
        root.setLockState(RegistryLockState.UNLOCKED);
        assertTrue(manager.unregisterRegistry("throwing-root").getSuccess());
    }

    // review-sec-mgr-1 Finding 1: RegistryModule is non-final with
    // non-final SPI methods, so a registered SUBCLASS overriding
    // isRoot()/lockIfUnlocked() is foreign code — the manager must
    // dispatch it to the two-phase path (exact-type check), never into
    // the in-lock atomic path
    @Test
    public void testRegistryModuleSubclassBlockingIsRootDoesNotParkManagerOperations() throws Exception {
        RegistryManagerModule manager = new RegistryManagerModule();
        BlockingRegistryModuleSubclass subclass = new BlockingRegistryModuleSubclass("module-subclass", false);

        assertTrue(manager.registerRegistry(subclass).getSuccess());

        subclass.armIsRootBlock();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ProcessingResult<Boolean>> unregisterFuture = executor.submit(new UnregisterCallable(manager, "module-subclass"));

            // the overridden isRoot() is parked OUTSIDE REGISTRIES_LOCK —
            // proof the subclass took the foreign two-phase path
            assertTrue(subclass.awaitIsRootEntered(10, TimeUnit.SECONDS));

            assertTrue(manager.getRegistryIds().contains("module-subclass"));
            assertSame(subclass, manager.getRegistry("module-subclass"));
            assertTrue(manager.registerRegistry(new RegistryModule("probe", false)).getSuccess());
            assertTrue(manager.completeBootstrap().getSuccess());

            subclass.releaseIsRoot();

            ProcessingResult<Boolean> unregistered = unregisterFuture.get(10, TimeUnit.SECONDS);
            assertTrue(unregistered.getSuccess());
            assertNull(manager.getRegistry("module-subclass"));
        }
        finally {
            subclass.releaseIsRoot();
            executor.shutdownNow();
        }
    }

    @Test
    public void testRegistryModuleSubclassRootUnregisterUsesTwoPhaseGate() {
        RegistryManagerModule manager = new RegistryManagerModule();
        BlockingRegistryModuleSubclass root = new BlockingRegistryModuleSubclass("subclass-root", true);

        assertTrue(manager.registerRegistry(root).getSuccess());
        assertSame(root, manager.getRootRegistry());

        assertTrue(manager.completeBootstrap().getSuccess());

        // the subclass reports UNLOCKED through the inherited
        // getLockState(); the two-phase foreign path samples it outside
        // REGISTRIES_LOCK and the root gate opens
        assertTrue(manager.unregisterRegistry("subclass-root").getSuccess());
        assertNull(manager.getRootRegistry());
        assertNull(manager.getRegistry("subclass-root"));
    }

    // sec-mgr-2 deterministic race coverage (research §5): the two-phase
    // foreign unregister re-verifies identity AND registration
    // generation, so remove+re-register interleavings can never silently
    // undo a live registration
    @Test
    public void testConcurrentForeignUnregisterSameIdExactlyOneSucceeds() throws Exception {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("contested-unregister", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());
        foreign.armIsRootBlock();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ProcessingResult<Boolean>> first = executor.submit(new UnregisterCallable(manager, "contested-unregister"));
            Future<ProcessingResult<Boolean>> second = executor.submit(new UnregisterCallable(manager, "contested-unregister"));

            // both foreign isRoot() samples park on the same release
            // latch; phase-2 then serializes on REGISTRIES_LOCK
            assertTrue(foreign.awaitIsRootEntered(10, TimeUnit.SECONDS));
            foreign.releaseIsRoot();

            ProcessingResult<Boolean> firstResult = first.get(10, TimeUnit.SECONDS);
            ProcessingResult<Boolean> secondResult = second.get(10, TimeUnit.SECONDS);

            int successes = (firstResult.getSuccess() ? 1 : 0) + (secondResult.getSuccess() ? 1 : 0);
            assertEquals(1, successes);
            assertTrue(manager.getRegistryIds().isEmpty());
            assertNull(manager.getRegistry("contested-unregister"));
        }
        finally {
            foreign.releaseIsRoot();
            executor.shutdownNow();
        }
    }

    @Test
    public void testForeignUnregisterDoesNotRemoveReplacementInstance() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("swap-target", false);
        ForeignRegistry replacement = new ForeignRegistry("swap-target", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        // during the foreign isRoot() evaluation the SAME id is
        // unregistered and re-registered as a DIFFERENT instance; the
        // outer unregister must reject and leave the replacement alive
        final AtomicBoolean fired = new AtomicBoolean(false);
        foreign.setIsRootCallback(new Runnable() {
            @Override
            public void run() {
                if (fired.compareAndSet(false, true)) {
                    manager.unregisterRegistry("swap-target");
                    manager.registerRegistry(replacement);
                }
            }
        });

        ProcessingResult<Boolean> unregistered = manager.unregisterRegistry("swap-target");
        assertFalse(unregistered.getSuccess());
        assertEquals(LogStatus.WARNING, unregistered.getLogStatus());
        assertSame(replacement, manager.getRegistry("swap-target"));
    }

    @Test
    public void testForeignUnregisterSameInstanceReRegisteredAba() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("aba-target", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());

        // ABA: during evaluation the same instance is removed and
        // re-registered under the same id — identity equality alone
        // cannot distinguish the registrations, so the generation check
        // must reject the stale unregister and keep the live registration
        final AtomicBoolean fired = new AtomicBoolean(false);
        foreign.setIsRootCallback(new Runnable() {
            @Override
            public void run() {
                if (fired.compareAndSet(false, true)) {
                    manager.unregisterRegistry("aba-target");
                    manager.registerRegistry(foreign);
                }
            }
        });

        ProcessingResult<Boolean> unregistered = manager.unregisterRegistry("aba-target");
        assertFalse(unregistered.getSuccess());
        assertEquals(LogStatus.WARNING, unregistered.getLogStatus());
        assertSame(foreign, manager.getRegistry("aba-target"));
        assertTrue(manager.getRegistryIds().contains("aba-target"));
    }

    @Test
    public void testForeignRootLockedTransitionDuringEvaluationPinsResidualWindow() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry root = new ForeignRegistry("residual-root", true);
        root.setLockState(RegistryLockState.UNLOCKED);

        assertTrue(manager.registerRegistry(root).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());

        // documented residual: the UNLOCKED sample is taken inside
        // getLockState() and the lock flips to LOCKED before the removal
        // hold — the manager still removes on the stale sample because
        // foreign lock transitions never synchronize on REGISTRIES_LOCK
        root.setLockStateCallback(new Runnable() {
            @Override
            public void run() {
                root.setLockState(RegistryLockState.LOCKED);
            }
        });

        ProcessingResult<Boolean> unregistered = manager.unregisterRegistry("residual-root");
        assertTrue(unregistered.getSuccess());
        assertNull(manager.getRegistry("residual-root"));
        assertNull(manager.getRootRegistry());
        // the foreign registry is left LOCKED — removal did not consume
        // the state, unlike the exact RegistryModule lockIfUnlocked path
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testConcurrentForeignUnregisterRootAndNonRoot() throws Exception {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry root = new ForeignRegistry("race-root", true);
        ForeignRegistry worker = new ForeignRegistry("race-worker", false);

        assertTrue(manager.registerRegistry(root).getSuccess());
        assertTrue(manager.registerRegistry(worker).getSuccess());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ProcessingResult<Boolean>> rootResult = executor.submit(new UnregisterCallable(manager, "race-root"));
            Future<ProcessingResult<Boolean>> workerResult = executor.submit(new UnregisterCallable(manager, "race-worker"));

            assertTrue(rootResult.get(10, TimeUnit.SECONDS).getSuccess());
            assertTrue(workerResult.get(10, TimeUnit.SECONDS).getSuccess());
        }
        finally {
            executor.shutdownNow();
        }

        assertTrue(manager.getRegistryIds().isEmpty());
        assertNull(manager.getRegistry("race-root"));
        assertNull(manager.getRegistry("race-worker"));
        assertNull(manager.getRootRegistry());
    }

    @Test
    public void testForeignUnregisterPhase2VerifiesCurrentBootstrapPhase() throws Exception {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry root = new ForeignRegistry("phase-root", true);
        root.setLockState(RegistryLockState.LOCKED);

        assertTrue(manager.registerRegistry(root).getSuccess());

        // park the foreign isRoot() sample, complete the bootstrap while
        // the unregister is in flight, then release: the second hold must
        // re-read BOOTSTRAP_PHASE and apply the now-active root gate —
        // the IN_PROGRESS snapshot taken before the park is not reused
        root.armIsRootBlock();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ProcessingResult<Boolean>> unregisterFuture = executor.submit(new UnregisterCallable(manager, "phase-root"));

            assertTrue(root.awaitIsRootEntered(10, TimeUnit.SECONDS));
            assertTrue(manager.completeBootstrap().getSuccess());

            root.releaseIsRoot();

            ProcessingResult<Boolean> unregistered = unregisterFuture.get(10, TimeUnit.SECONDS);
            assertFalse(unregistered.getSuccess());
            assertEquals(LogStatus.WARNING, unregistered.getLogStatus());
            assertSame(root, manager.getRegistry("phase-root"));
            assertSame(root, manager.getRootRegistry());
        }
        finally {
            root.releaseIsRoot();
            executor.shutdownNow();
        }
    }

    // lifecycle-hardening a-04 TERMINATED row: a foreign LxRegistryInt
    // cannot be entry-frozen (no internal hook) — the manager still
    // denies its unregister at TERMINATED inside the second
    // REGISTRIES_LOCK hold, before the generation re-verification and
    // root/lock evaluation, and counts it as "foreign skipped" in the
    // terminate sweep
    @Test
    public void testForeignUnregisterDeniedAfterTerminate() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistry foreign = new ForeignRegistry("terminated-foreign", false);
        RegistryModule own = new RegistryModule("own-store", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());
        assertTrue(manager.registerRegistry(own).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());
        assertTrue(manager.terminateRegistryManagement().getSuccess());

        // the exact RegistryModule was frozen; the foreign handle was
        // skipped by the sweep but its registry-set mutations deny
        assertTrue(own.areMutationsTerminated());

        ProcessingResult<Boolean> unregistered = manager.unregisterRegistry("terminated-foreign");
        assertFalse(unregistered.getSuccess());
        assertEquals(LogStatus.WARNING, unregistered.getLogStatus());
        assertSame(foreign, manager.getRegistry("terminated-foreign"));

        // and no NEW registration is possible either
        assertFalse(manager.registerRegistry(new RegistryModule("late", false)).getSuccess());
        assertEquals(LogStatus.WARNING, manager.registerRegistry(new RegistryModule("late-2", false)).getLogStatus());
    }

    // CALLABLES
    private static final class UnregisterCallable implements Callable<ProcessingResult<Boolean>> {

        private final RegistryManagerModule manager;
        private final String registryId;

        public UnregisterCallable(
            RegistryManagerModule manager,
            String registryId
        ) {
            this.manager = manager;
            this.registryId = registryId;
        }

        @Override
        public ProcessingResult<Boolean> call() {
            return this.manager.unregisterRegistry(this.registryId);
        }

    }

    private static final class RegisterCallable implements Callable<ProcessingResult<Boolean>> {

        private final RegistryManagerModule manager;
        private final LxRegistryInt registry;

        public RegisterCallable(
            RegistryManagerModule manager,
            LxRegistryInt registry
        ) {
            this.manager = manager;
            this.registry = registry;
        }

        @Override
        public ProcessingResult<Boolean> call() {
            return this.manager.registerRegistry(this.registry);
        }

    }

    // FOREIGN LxRegistryInt IMPLEMENTATION
    // minimal stand-in for a caller-registered non-RegistryModule
    // registry; only the identity/lock-state SPI is functional — entry
    // operations are unused by the manager and return inert results
    private static final class ForeignRegistry implements LxRegistryInt {

        // VARIABLES
        private final String REGISTRY_ID;
        private final boolean ROOT;

        private final CountDownLatch IS_ROOT_RELEASE = new CountDownLatch(1);
        private final CountDownLatch IS_ROOT_ENTERED = new CountDownLatch(1);
        private final CountDownLatch REGISTRY_ID_RELEASE = new CountDownLatch(1);
        private final CountDownLatch REGISTRY_ID_ENTERED = new CountDownLatch(1);

        private volatile boolean isRootBlocking;
        private volatile boolean registryIdBlocking;
        private volatile boolean throwOnIsRoot;
        private volatile boolean throwOnLockState;
        private volatile RegistryLockState LOCK_STATE = RegistryLockState.LOCKED;
        private volatile Runnable isRootCallback;
        private volatile Runnable lockStateCallback;

        // CONSTRUCTORS
        public ForeignRegistry(
            String registryId,
            boolean root
        ) {
            this.REGISTRY_ID = registryId;
            this.ROOT = root;
        }

        // TEST CONTROLS
        public void armIsRootBlock() {
            this.isRootBlocking = true;
        }

        public void releaseIsRoot() {
            this.IS_ROOT_RELEASE.countDown();
        }

        public boolean awaitIsRootEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.IS_ROOT_ENTERED.await(timeout, unit);
        }

        public void armRegistryIdBlock() {
            this.registryIdBlocking = true;
        }

        public void releaseRegistryId() {
            this.REGISTRY_ID_RELEASE.countDown();
        }

        public boolean awaitRegistryIdEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.REGISTRY_ID_ENTERED.await(timeout, unit);
        }

        public void setLockState(RegistryLockState lockState) {
            this.LOCK_STATE = lockState;
        }

        public void setThrowOnIsRoot(boolean throwOnIsRoot) {
            this.throwOnIsRoot = throwOnIsRoot;
        }

        public void setThrowOnLockState(boolean throwOnLockState) {
            this.throwOnLockState = throwOnLockState;
        }

        public void setIsRootCallback(Runnable isRootCallback) {
            this.isRootCallback = isRootCallback;
        }

        public void setLockStateCallback(Runnable lockStateCallback) {
            this.lockStateCallback = lockStateCallback;
        }

        // REGISTRY IDENTITY
        @Override
        public String getRegistryId() {
            if (this.registryIdBlocking) {
                this.REGISTRY_ID_ENTERED.countDown();
                try {
                    this.REGISTRY_ID_RELEASE.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return this.REGISTRY_ID;
        }

        @Override
        public boolean isRoot() {
            if (this.throwOnIsRoot)
                throw new IllegalStateException("foreign isRoot failure.");

            if (this.isRootBlocking) {
                this.IS_ROOT_ENTERED.countDown();
                try {
                    this.IS_ROOT_RELEASE.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            Runnable callback = this.isRootCallback;
            if (callback != null)
                callback.run();

            return this.ROOT;
        }

        // LOCK STATE & TRANSITIONS
        @Override
        public RegistryLockState getLockState() {
            if (this.throwOnLockState)
                throw new IllegalStateException("foreign getLockState failure.");

            // the sampled value is captured BEFORE the callback runs, so a
            // callback flipping LOCK_STATE models the documented residual
            // window: the manager removes on the stale UNLOCKED sample
            RegistryLockState state = this.LOCK_STATE;
            Runnable callback = this.lockStateCallback;
            if (callback != null)
                callback.run();

            return state;
        }

        @Override
        public ProcessingResult<RegistryLockState> requestUnlock() {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support requestUnlock.");
        }

        @Override
        public ProcessingResult<RegistryLockState> requestLock() {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support requestLock.");
        }

        // TYPED ENTRIES
        @Override
        public <T> ProcessingResult<Boolean> register(
            String owner,
            Class<T> type,
            T entry
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support typed register.");
        }

        @Override
        public <T> ProcessingResult<Boolean> replace(
            String owner,
            Class<T> type,
            T entry
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support typed replace.");
        }

        @Override
        public <T> T get(
            Class<T> type
        ) {
            return null;
        }

        @Override
        public ProcessingResult<Boolean> remove(
            Class<?> type
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support typed remove.");
        }

        @Override
        public boolean exists(
            Class<?> type
        ) {
            return false;
        }

        @Override
        public <T> ProcessingResult<T> require(
            Class<T> type
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support typed require.");
        }

        @Override
        public Set<Class<?>> getRegisteredTypes() {
            return new LinkedHashSet<>();
        }

        // KEYED ENTRIES
        @Override
        public ProcessingResult<Boolean> register(
            String owner,
            String key,
            Object entry
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support keyed register.");
        }

        @Override
        public ProcessingResult<Boolean> replace(
            String owner,
            String key,
            Object entry
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support keyed replace.");
        }

        @Override
        public Object get(
            String key
        ) {
            return null;
        }

        @Override
        public <T> T get(
            String key,
            Class<T> type
        ) {
            return null;
        }

        @Override
        public ProcessingResult<Boolean> remove(
            String key
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support keyed remove.");
        }

        @Override
        public boolean exists(
            String key
        ) {
            return false;
        }

        @Override
        public ProcessingResult<Object> require(
            String key
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support keyed require.");
        }

        @Override
        public <T> ProcessingResult<T> require(
            String key,
            Class<T> type
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support typed keyed require.");
        }

        @Override
        public Set<String> getRegisteredKeys() {
            return new LinkedHashSet<>();
        }

        // ENTRY METADATA
        @Override
        public ProcessingResult<LxRegistryEntryInt> getEntry(
            Class<?> type
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support typed getEntry.");
        }

        @Override
        public ProcessingResult<LxRegistryEntryInt> getEntry(
            String key
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign registry does not support keyed getEntry.");
        }

        @Override
        public Set<LxRegistryEntryInt> getEntries() {
            return new LinkedHashSet<>();
        }

    }

    // REGISTRYMODULE SUBCLASS
    // non-final public RegistryModule with overridable SPI: the blocking
    // isRoot() override simulates foreign code hiding behind the base
    // type; the manager must treat it exactly like a foreign
    // LxRegistryInt (two-phase path), never as own code under
    // REGISTRIES_LOCK
    private static final class BlockingRegistryModuleSubclass extends RegistryModule {

        // VARIABLES
        private final CountDownLatch IS_ROOT_RELEASE = new CountDownLatch(1);
        private final CountDownLatch IS_ROOT_ENTERED = new CountDownLatch(1);

        private volatile boolean isRootBlocking;

        // CONSTRUCTORS
        public BlockingRegistryModuleSubclass(
            String registryId,
            boolean root
        ) {
            super(registryId, root);
        }

        // TEST CONTROLS
        public void armIsRootBlock() {
            this.isRootBlocking = true;
        }

        public void releaseIsRoot() {
            this.IS_ROOT_RELEASE.countDown();
        }

        public boolean awaitIsRootEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.IS_ROOT_ENTERED.await(timeout, unit);
        }

        // REGISTRY IDENTITY — overridden foreign code path
        @Override
        public boolean isRoot() {
            if (this.isRootBlocking) {
                this.IS_ROOT_ENTERED.countDown();
                try {
                    this.IS_ROOT_RELEASE.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            return super.isRoot();
        }

    }

}
