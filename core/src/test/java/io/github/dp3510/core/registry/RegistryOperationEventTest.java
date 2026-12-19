package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// ur-13: every registry mutation entry point must emit exactly ONE
// structured RegistryOperationEvent through the log event pipeline —
// the event data payload is the audit marker
// (event.getData() instanceof RegistryOperationEvent)
public class RegistryOperationEventTest {

    @Test
    public void testTypedEntryMutationsEmitStructuredEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-typed", false);

            assertTrue(registry.register("owner-a", String.class, "v1").getSuccess());
            RegistryOperationEvent registered = fetchSingleOperationEvent(capture, "ur13-typed", RegistryOperationKind.TYPED_REGISTER);
            assertOperationEvent(registered, "ur13-typed", RegistryOperationKind.TYPED_REGISTER, String.class.getName(), "owner-a", true, LogStatus.INFO, RegistryEntryState.ACTIVE, null);

            assertTrue(registry.replace("owner-b", String.class, "v2").getSuccess());
            RegistryOperationEvent replaced = fetchSingleOperationEvent(capture, "ur13-typed", RegistryOperationKind.TYPED_REPLACE);
            assertOperationEvent(replaced, "ur13-typed", RegistryOperationKind.TYPED_REPLACE, String.class.getName(), "owner-b", true, LogStatus.INFO, RegistryEntryState.ACTIVE, null);

            assertTrue(registry.remove(String.class).getSuccess());
            RegistryOperationEvent removed = fetchSingleOperationEvent(capture, "ur13-typed", RegistryOperationKind.TYPED_REMOVE);
            assertOperationEvent(removed, "ur13-typed", RegistryOperationKind.TYPED_REMOVE, String.class.getName(), null, true, LogStatus.INFO, RegistryEntryState.REMOVED, null);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testKeyedEntryMutationsEmitStructuredEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-keyed", false);

            assertTrue(registry.register("owner-a", "service-a", "endpoint").getSuccess());
            RegistryOperationEvent registered = fetchSingleOperationEvent(capture, "ur13-keyed", RegistryOperationKind.KEYED_REGISTER);
            assertOperationEvent(registered, "ur13-keyed", RegistryOperationKind.KEYED_REGISTER, "service-a", "owner-a", true, LogStatus.INFO, RegistryEntryState.ACTIVE, null);

            assertTrue(registry.replace("owner-b", "service-a", "endpoint-2").getSuccess());
            RegistryOperationEvent replaced = fetchSingleOperationEvent(capture, "ur13-keyed", RegistryOperationKind.KEYED_REPLACE);
            assertOperationEvent(replaced, "ur13-keyed", RegistryOperationKind.KEYED_REPLACE, "service-a", "owner-b", true, LogStatus.INFO, RegistryEntryState.ACTIVE, null);

            assertTrue(registry.remove("service-a").getSuccess());
            RegistryOperationEvent removed = fetchSingleOperationEvent(capture, "ur13-keyed", RegistryOperationKind.KEYED_REMOVE);
            assertOperationEvent(removed, "ur13-keyed", RegistryOperationKind.KEYED_REMOVE, "service-a", null, true, LogStatus.INFO, RegistryEntryState.REMOVED, null);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testDeniedMutationsEmitWarningOperationEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-denied", false);
            registry.register("owner", Long.class, 1L);

            assertTrue(registry.requestLock().getSuccess());
            capture.reset();

            // every mutation entry point emits exactly one WARNING event
            // while the registry is LOCKED — the denied-mutation audit
            ProcessingResult<Boolean> typedRegister = registry.register("owner", Integer.class, 1);
            assertFalse(typedRegister.getSuccess());
            RegistryOperationEvent deniedRegister = fetchSingleOperationEvent(capture, "ur13-denied", RegistryOperationKind.TYPED_REGISTER);
            assertOperationEvent(deniedRegister, "ur13-denied", RegistryOperationKind.TYPED_REGISTER, Integer.class.getName(), "owner", false, LogStatus.WARNING, null, null);

            assertFalse(registry.replace("owner", String.class, "v2").getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-denied", RegistryOperationKind.TYPED_REPLACE), "ur13-denied", RegistryOperationKind.TYPED_REPLACE, String.class.getName(), "owner", false, LogStatus.WARNING, null, null);

            assertFalse(registry.remove(Integer.class).getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-denied", RegistryOperationKind.TYPED_REMOVE), "ur13-denied", RegistryOperationKind.TYPED_REMOVE, Integer.class.getName(), null, false, LogStatus.WARNING, null, null);

            assertFalse(registry.register("owner", "other", "v").getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-denied", RegistryOperationKind.KEYED_REGISTER), "ur13-denied", RegistryOperationKind.KEYED_REGISTER, "other", "owner", false, LogStatus.WARNING, null, null);

            assertFalse(registry.replace("owner", "other", "v2").getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-denied", RegistryOperationKind.KEYED_REPLACE), "ur13-denied", RegistryOperationKind.KEYED_REPLACE, "other", "owner", false, LogStatus.WARNING, null, null);

            assertFalse(registry.remove("other").getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-denied", RegistryOperationKind.KEYED_REMOVE), "ur13-denied", RegistryOperationKind.KEYED_REMOVE, "other", null, false, LogStatus.WARNING, null, null);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testInvalidArgumentsEmitErrorOperationEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-invalid", false);

            // invalid args produce the validator's plain error lines plus
            // exactly ONE structured operation event for the entry point
            assertFalse(registry.register("owner", (Class<String>) null, "v").getSuccess());
            RegistryOperationEvent typedReject = fetchSingleOperationEvent(capture, "ur13-invalid", RegistryOperationKind.TYPED_REGISTER);
            assertOperationEvent(typedReject, "ur13-invalid", RegistryOperationKind.TYPED_REGISTER, null, "owner", false, LogStatus.ERROR, null, null);

            assertFalse(registry.register("owner", "", "v").getSuccess());
            RegistryOperationEvent keyedReject = fetchSingleOperationEvent(capture, "ur13-invalid", RegistryOperationKind.KEYED_REGISTER);
            assertOperationEvent(keyedReject, "ur13-invalid", RegistryOperationKind.KEYED_REGISTER, "", "owner", false, LogStatus.ERROR, null, null);

            assertFalse(registry.remove((Class<?>) null).getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-invalid", RegistryOperationKind.TYPED_REMOVE), "ur13-invalid", RegistryOperationKind.TYPED_REMOVE, null, null, false, LogStatus.ERROR, null, null);

            assertFalse(registry.remove((String) null).getSuccess());
            assertOperationEvent(fetchSingleOperationEvent(capture, "ur13-invalid", RegistryOperationKind.KEYED_REMOVE), "ur13-invalid", RegistryOperationKind.KEYED_REMOVE, null, null, false, LogStatus.ERROR, null, null);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testLockTransitionsEmitStructuredEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-transitions", false);

            assertTrue(registry.requestLock().getSuccess());
            RegistryOperationEvent locked = fetchSingleOperationEvent(capture, "ur13-transitions", RegistryOperationKind.REQUEST_LOCK);
            assertOperationEvent(locked, "ur13-transitions", RegistryOperationKind.REQUEST_LOCK, null, null, true, LogStatus.INFO, null, RegistryLockState.LOCKED);

            assertTrue(registry.requestUnlock().getSuccess());
            RegistryOperationEvent unlocked = fetchSingleOperationEvent(capture, "ur13-transitions", RegistryOperationKind.REQUEST_UNLOCK);
            assertOperationEvent(unlocked, "ur13-transitions", RegistryOperationKind.REQUEST_UNLOCK, null, null, true, LogStatus.INFO, null, RegistryLockState.UNLOCKED);

            // root protection: the no-arg UNLOCK is always denied with a
            // WARNING operation event; a foreign-scoped token is denied
            // the same way
            RegistryModule root = new RegistryModule("ur13-root", true, RegistryLockState.LOCKED);

            assertFalse(root.requestUnlock().getSuccess());
            RegistryOperationEvent deniedUnlock = fetchSingleOperationEvent(capture, "ur13-root", RegistryOperationKind.REQUEST_UNLOCK);
            assertOperationEvent(deniedUnlock, "ur13-root", RegistryOperationKind.REQUEST_UNLOCK, null, null, false, LogStatus.WARNING, null, null);
            assertEquals("root-unlock-requires-token", deniedUnlock.getDetail());

            assertFalse(root.requestUnlock(RegistryTokenAuthorizationTest.issueRegistryToken("other-registry")).getSuccess());
            RegistryOperationEvent foreignToken = fetchLastOperationEvent(capture, "ur13-root", RegistryOperationKind.REQUEST_UNLOCK);
            assertOperationEvent(foreignToken, "ur13-root", RegistryOperationKind.REQUEST_UNLOCK, null, null, false, LogStatus.WARNING, null, null);
            assertEquals("unlock-token-rejected", foreignToken.getDetail());

            // a token scoped to the root id unlocks it; root transitions
            // report WARNING (security event)
            LxTokenInt rootToken = RegistryTokenAuthorizationTest.issueRegistryToken("ur13-root");
            assertNotNull(rootToken);
            assertTrue(root.requestUnlock(rootToken).getSuccess());
            RegistryOperationEvent rootUnlock = fetchLastOperationEvent(capture, "ur13-root", RegistryOperationKind.REQUEST_UNLOCK);
            assertOperationEvent(rootUnlock, "ur13-root", RegistryOperationKind.REQUEST_UNLOCK, null, null, true, LogStatus.WARNING, null, RegistryLockState.UNLOCKED);

            assertTrue(root.requestLock().getSuccess());
            RegistryOperationEvent rootLock = fetchLastOperationEvent(capture, "ur13-root", RegistryOperationKind.REQUEST_LOCK);
            assertOperationEvent(rootLock, "ur13-root", RegistryOperationKind.REQUEST_LOCK, null, null, true, LogStatus.WARNING, null, RegistryLockState.LOCKED);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testMutationBatchEmitsSingleStructuredEvent() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-batch", false);
            RegistryMutationBatch batch = new RegistryMutationBatch();
            batch.addTypedRegister("owner", String.class, "v1");
            batch.addKeyedRegister("owner", "key-a", "v2");

            assertTrue(registry.mutateUnlocked(null, batch).getSuccess());

            // the whole batch is ONE mutation entry point -> exactly ONE
            // structured event, never one event per contained op
            List<RegistryOperationEvent> batchEvents = fetchOperationEvents(capture, "ur13-batch", RegistryOperationKind.MUTATION_BATCH);
            assertEquals(1, batchEvents.size());
            RegistryOperationEvent applied = batchEvents.get(0);
            assertOperationEvent(applied, "ur13-batch", RegistryOperationKind.MUTATION_BATCH, null, null, true, LogStatus.INFO, null, null);
            assertEquals("2 operation(s)", applied.getDetail());

            // empty batch is rejected with an ERROR operation event
            assertFalse(registry.mutateUnlocked(null, new RegistryMutationBatch()).getSuccess());
            List<RegistryOperationEvent> rejected = fetchOperationEvents(capture, "ur13-batch", RegistryOperationKind.MUTATION_BATCH);
            assertEquals(2, rejected.size());
            assertOperationEvent(rejected.get(1), "ur13-batch", RegistryOperationKind.MUTATION_BATCH, null, null, false, LogStatus.ERROR, null, null);
            assertEquals("empty-or-null-batch", rejected.get(1).getDetail());

            // root batch without a token is denied with WARNING
            RegistryModule root = new RegistryModule("ur13-batch-root", true, RegistryLockState.LOCKED);
            RegistryMutationBatch rootBatch = new RegistryMutationBatch();
            rootBatch.addTypedRegister("owner", String.class, "v");
            assertFalse(root.mutateUnlocked(null, rootBatch).getSuccess());
            RegistryOperationEvent denied = fetchSingleOperationEvent(capture, "ur13-batch-root", RegistryOperationKind.MUTATION_BATCH);
            assertOperationEvent(denied, "ur13-batch-root", RegistryOperationKind.MUTATION_BATCH, null, null, false, LogStatus.WARNING, null, null);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testManagerMutationsEmitStructuredEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryManagerModule manager = new RegistryManagerModule();
            RegistryModule worker = new RegistryModule("ur13-worker", false);

            assertTrue(manager.registerRegistry(worker).getSuccess());
            RegistryOperationEvent registered = fetchSingleOperationEvent(capture, null, RegistryOperationKind.REGISTRY_REGISTER);
            assertOperationEvent(registered, null, RegistryOperationKind.REGISTRY_REGISTER, "ur13-worker", null, true, LogStatus.INFO, null, null);
            assertNull(registered.getRegistryId());
            assertNull(registered.getDetail());

            // the root registry registration is flagged in the detail
            RegistryModule root = new RegistryModule("ur13-manager-root", true);
            assertTrue(manager.registerRegistry(root).getSuccess());
            List<RegistryOperationEvent> registerEvents = fetchOperationEvents(capture, null, RegistryOperationKind.REGISTRY_REGISTER);
            assertEquals("root-registry", registerEvents.get(registerEvents.size() - 1).getDetail());
            assertEquals("ur13-manager-root", registerEvents.get(registerEvents.size() - 1).getEntryId());

            assertTrue(manager.completeBootstrap().getSuccess());
            RegistryOperationEvent completed = fetchSingleOperationEvent(capture, null, RegistryOperationKind.BOOTSTRAP_COMPLETE);
            assertOperationEvent(completed, null, RegistryOperationKind.BOOTSTRAP_COMPLETE, null, null, true, LogStatus.CORE, null, null);

            // sec-03: the manager-side unlock-token mint is removed —
            // issuance moved to the token infrastructure, so no
            // UNLOCK_TOKEN_ISSUED registry event exists anymore
            assertTrue(manager.unregisterRegistry("ur13-worker").getSuccess());
            RegistryOperationEvent unregistered = fetchSingleOperationEvent(capture, null, RegistryOperationKind.REGISTRY_UNREGISTER);
            assertOperationEvent(unregistered, null, RegistryOperationKind.REGISTRY_UNREGISTER, "ur13-worker", null, true, LogStatus.INFO, null, null);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testManagerDeniedMutationsEmitWarningOperationEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryManagerModule manager = new RegistryManagerModule();
            RegistryModule root = new RegistryModule("ur13-mgr-root", true);
            assertTrue(manager.registerRegistry(root).getSuccess());
            assertTrue(manager.completeBootstrap().getSuccess());
            capture.reset();

            // duplicate id rejection
            assertFalse(manager.registerRegistry(new RegistryModule("ur13-mgr-root", false)).getSuccess());
            RegistryOperationEvent duplicate = fetchSingleOperationEvent(capture, null, RegistryOperationKind.REGISTRY_REGISTER);
            assertOperationEvent(duplicate, null, RegistryOperationKind.REGISTRY_REGISTER, "ur13-mgr-root", null, false, LogStatus.WARNING, null, null);

            // unknown unregister
            assertFalse(manager.unregisterRegistry("ur13-unknown").getSuccess());
            RegistryOperationEvent unknown = fetchSingleOperationEvent(capture, null, RegistryOperationKind.REGISTRY_UNREGISTER);
            assertOperationEvent(unknown, null, RegistryOperationKind.REGISTRY_UNREGISTER, "ur13-unknown", null, false, LogStatus.ERROR, null, null);

            // second bootstrap completion
            assertFalse(manager.completeBootstrap().getSuccess());
            RegistryOperationEvent rebootstrap = fetchSingleOperationEvent(capture, null, RegistryOperationKind.BOOTSTRAP_COMPLETE);
            assertOperationEvent(rebootstrap, null, RegistryOperationKind.BOOTSTRAP_COMPLETE, null, null, false, LogStatus.WARNING, null, null);

            // sec-03: the manager-side unlock-token mint is removed —
            // issuance moved to the token infrastructure
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testReadOperationsDoNotEmitOperationEvents() {
        OperationCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("ur13-reads", false);
            registry.register("owner", String.class, "v");
            registry.register("owner", "key-a", "v2");

            int before = countOperationEvents(capture, "ur13-reads");

            registry.get(String.class);
            registry.get("key-a");
            registry.get("key-a", String.class);
            registry.exists(String.class);
            registry.exists("key-a");
            registry.require(String.class);
            registry.require("key-a");
            registry.require("key-a", String.class);
            registry.getEntry(String.class);
            registry.getEntry("key-a");
            registry.getEntries();
            registry.getRegisteredTypes();
            registry.getRegisteredKeys();
            registry.getLockState();

            assertEquals(before, countOperationEvents(capture, "ur13-reads"), "Read operations must not emit registry-operation events.");
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testDeniedMutationCoreEventRespectsCoreEventOutPut() {
        DebuggingModule originalDebugging = ModuleManager.getDebuggingModule();
        RecordingSink sink = new RecordingSink();
        LogOutputModule.getInstance().setSink(sink);

        try {
            RegistryModule registry = new RegistryModule("ur13-warning-gate", false);
            registry.requestLock();
            sink.LINES.clear();

            // CORE-category console output needs BOTH the dedicated
            // CORE_EVENT_OUT_PUT toggle and the per-status WARNING_OUT_PUT —
            // with WARNING_OUT_PUT off the line must be muted
            ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, false, false, false, false, false));

            ProcessingResult<Boolean> statusMuted = registry.register("owner", String.class, "v");
            assertFalse(statusMuted.getSuccess());
            assertEquals(LogStatus.WARNING, statusMuted.getLogStatus());
            assertTrue(sink.LINES.isEmpty(), "The CORE-category WARNING registry-op line must not reach the sink while WARNING_OUT_PUT is false.");

            // WARNING_OUT_PUT on + CORE_EVENT_OUT_PUT on -> the line prints
            sink.LINES.clear();
            ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, false, false, true, false, false));

            ProcessingResult<Boolean> shown = registry.register("owner", String.class, "v");
            assertFalse(shown.getSuccess());
            assertEquals(LogStatus.WARNING, shown.getLogStatus());
            assertFalse(sink.LINES.isEmpty(), "The CORE-category WARNING registry-op line must reach the sink when both toggles are on.");
            assertTrue(sink.LINES.get(sink.LINES.size() - 1).contains("[WARNING]"));

            // CORE_EVENT_OUT_PUT = false mutes the dedicated channel
            sink.LINES.clear();
            ModuleManager.setDebuggingModule(new DebuggingModule(0, true, false, false, false, false, true, false, false));

            ProcessingResult<Boolean> gated = registry.register("owner", String.class, "v");
            assertFalse(gated.getSuccess());
            assertEquals(LogStatus.WARNING, gated.getLogStatus());
            assertTrue(sink.LINES.isEmpty(), "The CORE-category WARNING registry-op line must not reach the sink while CORE_EVENT_OUT_PUT is false.");
        }
        finally {
            ModuleManager.setDebuggingModule(originalDebugging);
            LogOutputModule.getInstance().resetSink();
        }
    }

    // INTERNAL TYPES
    private static OperationCapture attachCapture() {
        OperationCapture capture = new OperationCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);
        return capture;
    }

    private static void detachCapture(
        OperationCapture capture
    ) {
        LogOutputModule.getInstance().unregisterLogInterceptor(capture);
    }

    private static List<RegistryOperationEvent> fetchOperationEvents(
        OperationCapture capture,
        String registryId,
        RegistryOperationKind operation
    ) {
        List<RegistryOperationEvent> matched = new ArrayList<>();
        for (int i = 0; i < capture.EVENTS.size(); i++) {
            RegistryOperationEvent event = capture.EVENTS.get(i);
            if (operation != null && event.getOperation() != operation)
                continue;

            if (registryId != null && !registryId.equals(event.getRegistryId()))
                continue;

            if (registryId == null && event.getRegistryId() != null)
                continue;

            matched.add(event);
        }

        return matched;
    }

    private static RegistryOperationEvent fetchSingleOperationEvent(
        OperationCapture capture,
        String registryId,
        RegistryOperationKind operation
    ) {
        List<RegistryOperationEvent> matched = fetchOperationEvents(capture, registryId, operation);
        assertEquals(1, matched.size(), "Expected exactly one registry-operation event for [" + operation + "] on registry [" + registryId + "] but found [" + matched.size() + "].");
        return matched.get(0);
    }

    private static RegistryOperationEvent fetchLastOperationEvent(
        OperationCapture capture,
        String registryId,
        RegistryOperationKind operation
    ) {
        List<RegistryOperationEvent> matched = fetchOperationEvents(capture, registryId, operation);
        assertFalse(matched.isEmpty(), "Expected at least one registry-operation event for [" + operation + "] on registry [" + registryId + "].");
        return matched.get(matched.size() - 1);
    }

    private static int countOperationEvents(
        OperationCapture capture,
        String registryId
    ) {
        return fetchOperationEvents(capture, registryId, null).size();
    }

    private static void assertOperationEvent(
        RegistryOperationEvent event,
        String registryId,
        RegistryOperationKind operation,
        String entryId,
        String owner,
        boolean success,
        LogStatus logStatus,
        RegistryEntryState entryState,
        RegistryLockState lockState
    ) {
        assertNotNull(event);
        assertEquals(registryId, event.getRegistryId());
        assertEquals(operation, event.getOperation());
        assertEquals(entryId, event.getEntryId());
        assertEquals(owner, event.getOwner());
        assertEquals(success, event.isSuccess());
        assertEquals(logStatus, event.getLogStatus());
        assertEquals(entryState, event.getEntryState());
        assertEquals(lockState, event.getLockState());
    }

    private static final class OperationCapture implements LxLogInterceptorInt {

        private final List<RegistryOperationEvent> EVENTS;

        public OperationCapture() {
            this.EVENTS = new ArrayList<>();
        }

        public void reset() {
            this.EVENTS.clear();
        }

        @Override
        public String getInterceptorId() {
            return "ur13-operation-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getData() instanceof RegistryOperationEvent)
                this.EVENTS.add((RegistryOperationEvent) event.getData());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

    private static final class RecordingSink implements LxLogSinkInt {

        private final List<String> LINES = new ArrayList<>();

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(output);
        }

    }

}
