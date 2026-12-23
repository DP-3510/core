package io.github.dp3510.core.registry;
// java
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.core.RegistryBootstrapModule;
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening a-04: the registry phase matrix TERMINATED row and
// the per-registry entry-mutation freeze — RegistryBootstrapPhase
// .TERMINATED is latched by RegistryManagerModule
// .terminateRegistryManagement() (reachable from IN_PROGRESS and
// COMPLETED, idempotent), denies EVERY registry-set mutation inside
// REGISTRIES_LOCK (no TOCTOU), freezes every registered exact
// RegistryModule through terminateMutations ("terminal beats token",
// with the CoreLifecycleStatus + TERMINAL fixed-root whitelist mirroring
// CoreLifecycleMutationGateModule), and leaves reads plus lock-state
// transitions open
public class RegistryTerminationTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
    }

    @Test
    public void testTerminateFromCompletedPhaseIsLatchedAndIdempotent() {
        RegistryManagerModule manager = RegistryManagerModule.createWithRootRegistry("term-root").getData();
        assertTrue(manager.registerRegistry(new RegistryModule("worker", false)).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());
        assertEquals(RegistryBootstrapPhase.COMPLETED, manager.getBootstrapPhase());

        ProcessingResult<Boolean> terminated = manager.terminateRegistryManagement();
        assertTrue(terminated.getSuccess(), "Terminate failed: " + terminated.getMessage());
        assertEquals(LogStatus.INFO, terminated.getLogStatus());
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());

        // idempotent: a second call succeeds with WARNING and stays TERMINATED
        ProcessingResult<Boolean> second = manager.terminateRegistryManagement();
        assertTrue(second.getSuccess());
        assertEquals(LogStatus.WARNING, second.getLogStatus());
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());
    }

    @Test
    public void testTerminateFromInProgressPhase() {
        // failed-bootstrap shape: the phase never reached COMPLETED but
        // shutdown still terminates registry management
        RegistryManagerModule manager = new RegistryManagerModule();
        assertTrue(manager.registerRegistry(new RegistryModule("early-store", false)).getSuccess());
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, manager.getBootstrapPhase());

        assertTrue(manager.terminateRegistryManagement().getSuccess());
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());
    }

    @Test
    public void testPostTerminatedRegistrySetMutationsDeniedReadsOpen() {
        RegistryManagerModule manager = RegistryManagerModule.createWithRootRegistry("term-root").getData();
        RegistryModule worker = new RegistryModule("worker", false);
        assertTrue(manager.registerRegistry(worker).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());
        assertTrue(manager.terminateRegistryManagement().getSuccess());

        // EVERY registry-set mutation is denied — root AND non-root
        // registrations, and unregisters of both kinds
        ProcessingResult<Boolean> nonRoot = manager.registerRegistry(new RegistryModule("late-worker", false));
        assertFalse(nonRoot.getSuccess());
        assertEquals(LogStatus.WARNING, nonRoot.getLogStatus());

        ProcessingResult<Boolean> rootFlagged = manager.registerRegistry(new RegistryModule("late-root", true));
        assertFalse(rootFlagged.getSuccess());
        assertEquals(LogStatus.WARNING, rootFlagged.getLogStatus());

        assertFalse(manager.unregisterRegistry("worker").getSuccess());
        assertEquals(LogStatus.WARNING, manager.unregisterRegistry("worker").getLogStatus());
        assertFalse(manager.unregisterRegistry("term-root").getSuccess());
        assertEquals(LogStatus.WARNING, manager.unregisterRegistry("term-root").getLogStatus());

        // reads stay open
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());
        assertNotNull(manager.getRegistry("worker"));
        assertNotNull(manager.getRegistry("term-root"));
        assertTrue(manager.getRegistryIds().contains("worker"));
        assertSame(manager.getRegistry("term-root"), manager.getRootRegistry());

        // the latched phase can never be resurrected or reconfigured
        ProcessingResult<RegistryBootstrapPhase> bootstrap = manager.completeBootstrap();
        assertFalse(bootstrap.getSuccess());
        assertEquals(LogStatus.WARNING, bootstrap.getLogStatus());
        assertEquals(RegistryBootstrapPhase.TERMINATED, manager.getBootstrapPhase());

        assertFalse(manager.selectProtectionMode(RootProtectionMode.DYNAMIC_ACCESS).getSuccess());
        assertEquals(LogStatus.WARNING, manager.selectProtectionMode(RootProtectionMode.STRICT_PROTECTION).getLogStatus());
        assertNull(manager.getProtectionMode());

        // token issuance is denied unconditionally at TERMINATED
        assertFalse(manager.isRootTokenIssuancePermitted());
    }

    @Test
    public void testPostTerminatedEntryMutationsDeniedTokenNotwithstanding() {
        // a plain manager + open-policy root keeps the token path
        // structural-only (no RootRegistrySecurityPolicyModule), so the
        // batch reaches the apply* bodies and the terminate check is
        // what denies it
        RegistryManagerModule manager = new RegistryManagerModule();
        RegistryModule rootModule = new RegistryModule("term-root", true, RegistryLockState.LOCKED);
        RegistryModule worker = new RegistryModule("worker", false);
        assertTrue(manager.registerRegistry(rootModule).getSuccess());
        assertTrue(manager.registerRegistry(worker).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());
        assertTrue(manager.terminateRegistryManagement().getSuccess());

        LxRegistryInt root = manager.getRootRegistry();
        assertSame(rootModule, root);

        // every registered exact RegistryModule is frozen — root AND
        // non-root, typed AND keyed, direct AND batch
        assertTrue(worker.areMutationsTerminated());
        assertTrue(rootModule.areMutationsTerminated());

        assertFalse(worker.register("o", String.class, "v").getSuccess());
        assertEquals(LogStatus.WARNING, worker.register("o", String.class, "v").getLogStatus());
        assertFalse(worker.replace("o", String.class, "v2").getSuccess());
        assertFalse(worker.remove(String.class).getSuccess());
        assertFalse(worker.register("o", "key-a", "v").getSuccess());
        assertFalse(worker.replace("o", "key-a", "v2").getSuccess());
        assertFalse(worker.remove("key-a").getSuccess());

        // reads stay open on the frozen store
        assertNull(worker.get(String.class));
        assertTrue(worker.getEntries().isEmpty());

        // batch mutations are denied per-op on a non-root store
        RegistryMutationBatch deniedBatch = new RegistryMutationBatch();
        deniedBatch.addKeyedRegister("o", "k", "v");
        assertFalse(worker.mutateUnlocked(null, deniedBatch).getSuccess());
        assertNull(worker.get("k"));

        // lock-state transitions still work post-freeze
        assertTrue(worker.requestLock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, worker.getLockState());
        assertTrue(worker.requestUnlock().getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, worker.getLockState());

        // the ROOT registry denies entry mutations even with a VALID
        // unlock token — terminal beats token; the batch fails at the
        // first non-whitelisted op and rolls back
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("term-root");
        assertNotNull(token);

        RegistryMutationBatch rootBatch = new RegistryMutationBatch();
        rootBatch.addKeyedRegister("o", "root-key", "v");
        ProcessingResult<Boolean> rootBatchResult = rootModule.mutateUnlocked(token, rootBatch);
        assertFalse(rootBatchResult.getSuccess());
        assertEquals(LogStatus.WARNING, rootBatchResult.getLogStatus());
        assertNull(rootModule.get("root-key"));

        // direct root mutation is denied by the terminate check BEFORE
        // the root/privileged-batch rule — the denial reason is the
        // terminal freeze, not the root gate
        ProcessingResult<Boolean> direct = rootModule.register("o", String.class, "v");
        assertFalse(direct.getSuccess());
        assertEquals(LogStatus.WARNING, direct.getLogStatus());
        assertTrue(direct.getMessage().contains("entry mutations are terminated"), "Denial must come from the terminate freeze: " + direct.getMessage());
    }

    @Test
    public void testTerminateWhitelistKeepsLifecycleAndTerminalPairWritable() {
        RegistryModule store = new RegistryModule("whitelist-store", false);
        assertTrue(store.register("o", String.class, "before").getSuccess());

        assertTrue(store.terminateMutations().getSuccess());
        assertTrue(store.areMutationsTerminated());

        // second freeze is idempotent WARNING
        ProcessingResult<Boolean> second = store.terminateMutations();
        assertTrue(second.getSuccess());
        assertEquals(LogStatus.WARNING, second.getLogStatus());

        // CoreLifecycleStatus TYPED ops stay permitted — otherwise the
        // post-sequence markLifecycleStatus(TERMINATED) could never land
        // on a frozen store and the lifecycle machine would deadlock
        CoreLifecycleStatus status = new CoreLifecycleStatus(CoreLifecycleState.TERMINATED, "terminated");
        assertTrue(store.register("o", CoreLifecycleStatus.class, status).getSuccess());
        assertTrue(store.replace("o", CoreLifecycleStatus.class, status).getSuccess());
        assertSame(status, store.get(CoreLifecycleStatus.class));

        // the TERMINAL fixed-root pair stays permitted: typed
        // TerminalModule and keyed TERMINAL_KEY — keep-alive's
        // post-freeze terminal re-arm survives the sweep
        assertTrue(store.register("o", TerminalModule.class, new TerminalModule()).getSuccess());
        assertTrue(store.register("o", ModuleManagerModule.TERMINAL_KEY, new Object()).getSuccess());
        assertTrue(store.replace("o", ModuleManagerModule.TERMINAL_KEY, new Object()).getSuccess());

        // keyed ops and every other typed op stay denied
        assertFalse(store.register("o", String.class, "after").getSuccess());
        assertFalse(store.register("o", "other-key", "v").getSuccess());
        assertFalse(store.replace("o", Integer.class, 1).getSuccess());
        assertFalse(store.remove("other-key").getSuccess());

        // a CoreLifecycleStatus write inside a mutateUnlocked batch op
        // is also permitted (per-op whitelist)
        RegistryMutationBatch whitelistBatch = new RegistryMutationBatch();
        whitelistBatch.addTypedReplace("o", CoreLifecycleStatus.class, status);
        assertTrue(store.mutateUnlocked(null, whitelistBatch).getSuccess());

        // a batch WITHOUT whitelisted ops is still denied
        RegistryMutationBatch deniedBatch = new RegistryMutationBatch();
        deniedBatch.addKeyedRegister("o", "k", "v");
        assertFalse(store.mutateUnlocked(null, deniedBatch).getSuccess());
        assertNull(store.get("k"));
    }

    @Test
    public void testClearForTestsResetsMutationFreeze() {
        RegistryModule store = new RegistryModule("reset-store", false);
        assertTrue(store.terminateMutations().getSuccess());
        assertTrue(store.areMutationsTerminated());
        assertFalse(store.register("o", String.class, "v").getSuccess());

        // test-support semantics: clearForTests restores a clean,
        // mutable registry for resetForTests cycles
        store.clearForTests();
        assertFalse(store.areMutationsTerminated());
        assertTrue(store.register("o", String.class, "v").getSuccess());
    }

    @Test
    public void testForeignRegistrySkippedAndDeniedPostTerminate() {
        RegistryManagerModule manager = new RegistryManagerModule();
        ForeignRegistryStub foreign = new ForeignRegistryStub("foreign-store");
        RegistryModule own = new RegistryModule("own-store", false);

        assertTrue(manager.registerRegistry(foreign).getSuccess());
        assertTrue(manager.registerRegistry(own).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess());

        ProcessingResult<Boolean> terminated = manager.terminateRegistryManagement();
        assertTrue(terminated.getSuccess(), "Terminate failed: " + terminated.getMessage());
        // the sweep froze the exact RegistryModule and counted the
        // foreign handle as skipped — surfaced in the result message
        assertTrue(own.areMutationsTerminated());
        assertTrue(terminated.getMessage().contains("foreign skipped"), "Sweep detail missing: " + terminated.getMessage());

        // foreign register/unregister is still denied at TERMINATED —
        // the residual bound: foreign entries cannot be entry-frozen,
        // only registry-set mutations are denied
        assertFalse(manager.registerRegistry(new RegistryModule("another", false)).getSuccess());
        ProcessingResult<Boolean> foreignUnregister = manager.unregisterRegistry("foreign-store");
        assertFalse(foreignUnregister.getSuccess());
        assertEquals(LogStatus.WARNING, foreignUnregister.getLogStatus());
        assertSame(foreign, manager.getRegistry("foreign-store"));
    }

    @Test
    public void testIssueRootUnlockTokenDeniedAfterTerminate() {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);
        assertTrue(registryManager instanceof RegistryManagerModule);

        assertTrue(((RegistryManagerModule) registryManager).terminateRegistryManagement().getSuccess());
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());

        // issuance is denied at TERMINATED even though the manager,
        // token manager and root registry are all still present
        ProcessingResult<LxTokenInt> token = registryBootstrap.issueRootUnlockToken();
        assertFalse(token.getSuccess());
        assertEquals(LogStatus.SECURITY, token.getLogStatus());
    }

    @Test
    public void testTryRegisterConsumerRegistryStorePropagatesTerminateRejection() {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);
        assertTrue(registryManager instanceof RegistryManagerModule);
        assertTrue(((RegistryManagerModule) registryManager).terminateRegistryManagement().getSuccess());

        // the consumer-store self-registration propagates the manager's
        // TERMINATED rejection instead of reporting silent success
        RegistryModule consumerStore = new RegistryModule("consumer-store", false);
        ProcessingResult<Boolean> registration = ModuleManager.tryRegisterConsumerRegistryStore(consumerStore);
        assertFalse(registration.getSuccess(), "Post-TERMINATED consumer registration must surface the manager rejection.");
        assertNull(registryManager.getRegistry("consumer-store"));
    }

    // minimal foreign LxRegistryInt stub: every SPI returns a trivial
    // denial/empty shape; only identity methods carry state — exactly
    // the surface the manager's TERMINATED gate must cover without any
    // entry-freeze hook
    private static final class ForeignRegistryStub implements LxRegistryInt {

        private final String REGISTRY_ID;

        public ForeignRegistryStub(
            String registryId
        ) {
            this.REGISTRY_ID = registryId;
        }

        @Override
        public String getRegistryId() { return this.REGISTRY_ID; }

        @Override
        public boolean isRoot() { return false; }

        @Override
        public RegistryLockState getLockState() { return RegistryLockState.UNLOCKED; }

        @Override
        public ProcessingResult<RegistryLockState> requestUnlock() {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support requestUnlock.");
        }

        @Override
        public ProcessingResult<RegistryLockState> requestLock() {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support requestLock.");
        }

        @Override
        public <T> ProcessingResult<Boolean> register(String owner, Class<T> type, T entry) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support typed register.");
        }

        @Override
        public <T> ProcessingResult<Boolean> replace(String owner, Class<T> type, T entry) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support typed replace.");
        }

        @Override
        public <T> T get(Class<T> type) { return null; }

        @Override
        public ProcessingResult<Boolean> remove(Class<?> type) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support typed remove.");
        }

        @Override
        public boolean exists(Class<?> type) { return false; }

        @Override
        public <T> ProcessingResult<T> require(Class<T> type) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support typed require.");
        }

        @Override
        public Set<Class<?>> getRegisteredTypes() { return new LinkedHashSet<>(); }

        @Override
        public ProcessingResult<Boolean> register(String owner, String key, Object entry) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support keyed register.");
        }

        @Override
        public ProcessingResult<Boolean> replace(String owner, String key, Object entry) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support keyed replace.");
        }

        @Override
        public Object get(String key) { return null; }

        @Override
        public <T> T get(String key, Class<T> type) { return null; }

        @Override
        public ProcessingResult<Boolean> remove(String key) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support keyed remove.");
        }

        @Override
        public boolean exists(String key) { return false; }

        @Override
        public ProcessingResult<Object> require(String key) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support keyed require.");
        }

        @Override
        public <T> ProcessingResult<T> require(String key, Class<T> type) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support keyed typed require.");
        }

        @Override
        public Set<String> getRegisteredKeys() { return new LinkedHashSet<>(); }

        @Override
        public ProcessingResult<LxRegistryEntryInt> getEntry(Class<?> type) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support typed getEntry.");
        }

        @Override
        public ProcessingResult<LxRegistryEntryInt> getEntry(String key) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support keyed getEntry.");
        }

        @Override
        public Set<LxRegistryEntryInt> getEntries() { return new LinkedHashSet<>(); }

    }

}
