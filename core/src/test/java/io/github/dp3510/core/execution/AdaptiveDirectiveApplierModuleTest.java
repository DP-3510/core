package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// adaptive-policy-targets s1 tests — the directive application layer:
// per-target apply/clamp/expiry, rejection of structurally invalid
// directives, last-push-wins determinism, lazy self-healing consumer
// registration and the ModuleManager typed-slot wiring. All
// deterministic: expiry uses a short real TTL only where the contract
// under test IS wall-clock expiry; the registration throttle is reset
// via reflection instead of sleeping.
public class AdaptiveDirectiveApplierModuleTest {

    // SUPPORT
    private static final long FAR_FUTURE_NANOS = TimeUnit.DAYS.toNanos(1L);

    private LxAdaptivePolicyInt originalAdaptivePolicy;
    private LxAdaptiveRuntimeStateInt originalAdaptiveRuntimeState;
    private AdaptiveDirectiveApplierModule originalAdaptiveApplier;
    private WorkerPoolInt originalWorkerPool;
    private ExecutionWorkerPoolModule originalWorkerPoolModule;
    private LxPerformanceConstraintsInt originalPerformanceConstraints;

    @BeforeEach
    public void captureRuntimeState() {
        this.originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
        this.originalAdaptiveRuntimeState = ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);
        this.originalAdaptiveApplier = ModuleManager.getModule(AdaptiveDirectiveApplierModule.class);
        this.originalWorkerPool = ModuleManager.getModule(WorkerPoolInt.class);
        this.originalWorkerPoolModule = ModuleManager.getModule(ExecutionWorkerPoolModule.class);
        this.originalPerformanceConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxAdaptivePolicyInt.class, this.originalAdaptivePolicy);
        restoreTyped(LxAdaptiveRuntimeStateInt.class, this.originalAdaptiveRuntimeState);
        restoreTyped(AdaptiveDirectiveApplierModule.class, this.originalAdaptiveApplier);
        restoreTyped(WorkerPoolInt.class, this.originalWorkerPool);
        restoreTyped(ExecutionWorkerPoolModule.class, this.originalWorkerPoolModule);
        restoreTyped(LxPerformanceConstraintsInt.class, this.originalPerformanceConstraints);
    }

    private <T> void restoreTyped(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
    }

    private static AdaptiveDirective directive(
        AdaptiveDirectiveTarget target,
        long suggestedValue,
        long ttlNanos
    ) {
        return new AdaptiveDirective(
            target,
            null,
            suggestedValue,
            "test",
            System.nanoTime() + ttlNanos,
            0
        );
    }

    private static AdaptiveDirective expiredDirective(
        AdaptiveDirectiveTarget target,
        long suggestedValue
    ) {
        return new AdaptiveDirective(
            target,
            null,
            suggestedValue,
            "test",
            System.nanoTime() - 1L,
            0
        );
    }

    // resets the registration throttle so a policy-instance change or a
    // failed attempt can be retried deterministically — mirrors the
    // >=1 s wall-clock throttle without an arbitrary sleep
    private static void resetRegisterThrottle(
        AdaptiveDirectiveApplierModule applier
    ) throws Exception {
        Field field = AdaptiveDirectiveApplierModule.class.getDeclaredField("LAST_REGISTER_ATTEMPT_NANOS");
        field.setAccessible(true);
        field.setLong(applier, 0L);
    }

    // quiet fake policy — successWithoutOutput/errorWithoutOutput keep
    // repeated getter-driven registration attempts out of the log sinks
    // so the "getters emit no per-call work" assertion stays observable
    private static class FakeAdaptivePolicy implements LxAdaptivePolicyInt {

        private final List<LxAdaptiveDirectiveConsumerInt> REGISTERED_CONSUMERS = new ArrayList<>();
        private volatile boolean FAIL_REGISTRATION;

        @Override
        public ProcessingResult<Boolean> registerDirectiveConsumer(
            LxAdaptiveDirectiveConsumerInt consumer
        ) {
            if (this.FAIL_REGISTRATION)
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "registration failed");

            this.REGISTERED_CONSUMERS.add(consumer);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "registered", Boolean.TRUE);
        }

        @Override
        public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(
            String scopeId
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "none", new ArrayList<AdaptiveDirective>());
        }

        @Override
        public boolean isActive() {
            return true;
        }

        int registrationAttempts() {
            return this.REGISTERED_CONSUMERS.size();
        }
    }

    // TESTS — write path / per-target apply + clamp
    @Test
    public void testConcurrencyDirectiveAppliesAndOtherTargetsStayUnconstrained() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        ProcessingResult<Boolean> result = applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.CONCURRENCY, 4L, FAR_FUTURE_NANOS));

        assertTrue(result.getSuccess());
        assertEquals(4, applier.getConcurrencyCeiling());
        assertEquals(0, applier.getWorkerPriorityLevel());
        assertEquals(0, applier.getSchedulingDelayMillis());
        assertEquals(0, applier.getMemoryThresholdHeapPercent());
        assertEquals(0, applier.getBatchSizeItems());
        assertEquals(1L, applier.getAppliedDirectiveVersion());
    }

    @Test
    public void testWorkerPriorityClampsToThreadScale() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.WORKER_PRIORITY, 99L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(10, applier.getWorkerPriorityLevel());

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.WORKER_PRIORITY, -3L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(1, applier.getWorkerPriorityLevel());

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.WORKER_PRIORITY, 7L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(7, applier.getWorkerPriorityLevel());
    }

    @Test
    public void testMemoryThresholdClampsToHeapPercent() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.MEMORY_THRESHOLD, 250L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(100, applier.getMemoryThresholdHeapPercent());

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.MEMORY_THRESHOLD, 0L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(1, applier.getMemoryThresholdHeapPercent());

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.MEMORY_THRESHOLD, 82L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(82, applier.getMemoryThresholdHeapPercent());
    }

    @Test
    public void testSchedulingDelayClampsAndNegativeIsNoneSentinel() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.SCHEDULING_DELAY, 5_000L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(5_000, applier.getSchedulingDelayMillis());

        // out-of-range high clamps to the 30 s module bound
        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.SCHEDULING_DELAY, 999_999L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(30_000, applier.getSchedulingDelayMillis());

        // negative clamps to 0 -> the "no added delay" sentinel
        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.SCHEDULING_DELAY, -5L, FAR_FUTURE_NANOS)).getSuccess());
        assertTrue(applier.getSchedulingDelayMillis() <= 0);
    }

    // s6 K2 — the scheduling-delay bound is the LIVE
    // PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS read through
    // LxPerformanceConstraintsInt, not the fixed 30 s constant
    private static final class FakePerformanceConstraints implements LxPerformanceConstraintsInt {

        private final long adaptiveMaxSchedulingDelayMillis;

        private FakePerformanceConstraints(
            long adaptiveMaxSchedulingDelayMillis
        ) {
            this.adaptiveMaxSchedulingDelayMillis = adaptiveMaxSchedulingDelayMillis;
        }

        public int getMaxWorkerThreads() { return 0; }
        public int getMaxRealCores() { return 0; }
        public int getReservedCores() { return 0; }
        public int getDefaultWorkerPriority() { return 0; }
        public long getAdaptiveMaxSchedulingDelayMillis() { return this.adaptiveMaxSchedulingDelayMillis; }
    }

    @Test
    public void testSchedulingDelayCeilingFollowsLiveK2Knob() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        ModuleManager.getModuleRegistry().storeModule(
            LxPerformanceConstraintsInt.class, new FakePerformanceConstraints(5_000L)
        );

        // write path: a 30 s suggestion clamps to the live 5 s ceiling
        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.SCHEDULING_DELAY, 30_000L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(5_000, applier.getSchedulingDelayMillis());

        // read path: lowering the knob below the stored value tightens
        // the effective answer immediately without rewriting the slot
        ModuleManager.getModuleRegistry().storeModule(
            LxPerformanceConstraintsInt.class, new FakePerformanceConstraints(2_000L)
        );
        assertEquals(2_000, applier.getSchedulingDelayMillis());

        // 0 = unconstrained -> the built-in 30 s cap, never unbounded
        // (the stored 5000-clamped slot still reads min(5000, 30000))
        ModuleManager.getModuleRegistry().storeModule(
            LxPerformanceConstraintsInt.class, new FakePerformanceConstraints(0L)
        );
        assertEquals(5_000, applier.getSchedulingDelayMillis());

        // a fresh out-of-range directive under the disarmed ceiling
        // clamps to the built-in 30 s bound
        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.SCHEDULING_DELAY, 999_999L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(30_000, applier.getSchedulingDelayMillis());
    }

    @Test
    public void testBatchSizeStoredAndExposedThroughGetter() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.BATCH_SIZE, 128L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(128, applier.getBatchSizeItems());

        // <1 clamps up to 1 (stored hint, no core consumer this initiative)
        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.BATCH_SIZE, 0L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(1, applier.getBatchSizeItems());
    }

    @Test
    public void testConcurrencyZeroClampsToOne() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.CONCURRENCY, 0L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(1, applier.getConcurrencyCeiling());
    }

    // TESTS — rejection of structurally invalid directives
    @Test
    public void testInvalidDirectivesRejectedWithoutTouchingState() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        long versionBefore = applier.getAppliedDirectiveVersion();

        assertFalse(applier.onAdaptiveDirective(null).getSuccess());

        AdaptiveDirective nullTarget = new AdaptiveDirective(null, null, 4L, "test", System.nanoTime() + FAR_FUTURE_NANOS, 0);
        assertFalse(applier.onAdaptiveDirective(nullTarget).getSuccess());

        AdaptiveDirective scoped = new AdaptiveDirective(AdaptiveDirectiveTarget.CONCURRENCY, "scope-1", 4L, "test", System.nanoTime() + FAR_FUTURE_NANOS, 0);
        assertFalse(applier.onAdaptiveDirective(scoped).getSuccess());

        AdaptiveDirective emptyScope = new AdaptiveDirective(AdaptiveDirectiveTarget.CONCURRENCY, "", 4L, "test", System.nanoTime() + FAR_FUTURE_NANOS, 0);
        assertTrue(applier.onAdaptiveDirective(emptyScope).getSuccess());

        assertFalse(applier.onAdaptiveDirective(expiredDirective(AdaptiveDirectiveTarget.CONCURRENCY, 4L)).getSuccess());

        assertEquals(versionBefore + 1L, applier.getAppliedDirectiveVersion());
        assertEquals(4, applier.getConcurrencyCeiling());
    }

    // TESTS — determinism: duplicate/conflict/expiry
    @Test
    public void testDuplicatePushExtendsVersionAndKeepsValue() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.CONCURRENCY, 4L, FAR_FUTURE_NANOS)).getSuccess());
        long versionAfterFirst = applier.getAppliedDirectiveVersion();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.CONCURRENCY, 4L, FAR_FUTURE_NANOS)).getSuccess());

        assertEquals(versionAfterFirst + 1L, applier.getAppliedDirectiveVersion());
        assertEquals(4, applier.getConcurrencyCeiling());
    }

    @Test
    public void testConflictingPushesLastWins() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.CONCURRENCY, 8L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(8, applier.getConcurrencyCeiling());

        // RELAX legitimately follows REDUCE — no monotonicity enforcement
        assertTrue(applier.onAdaptiveDirective(directive(AdaptiveDirectiveTarget.CONCURRENCY, 2L, FAR_FUTURE_NANOS)).getSuccess());
        assertEquals(2, applier.getConcurrencyCeiling());
    }

    // s7 — deterministic expiry via the injected nanoTime seam (no
    // Thread.sleep): the clock is an AtomicLong the test advances
    // explicitly, pinning BOTH the expired-at-birth rejection boundary
    // and the read-time expiry filter
    @Test
    public void testExpiredSlotYieldsUnconstrainedSentinelAtReadTime() {
        java.util.concurrent.atomic.AtomicLong clock = new java.util.concurrent.atomic.AtomicLong(1_000_000L);
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule(clock::get);

        // expiresAt == now -> expired at birth (the guard is <=)
        AdaptiveDirective bornExpired = new AdaptiveDirective(
            AdaptiveDirectiveTarget.CONCURRENCY, null, 4L, "test",
            clock.get(), 0
        );
        assertFalse(applier.onAdaptiveDirective(bornExpired).getSuccess());

        // expiresAt == now + 1 -> live; advancing the clock to exactly
        // expiresAt expires it (read filter is <= too)
        AdaptiveDirective expiring = new AdaptiveDirective(
            AdaptiveDirectiveTarget.CONCURRENCY, null, 4L, "test",
            clock.get() + 1L, 0
        );
        assertTrue(applier.onAdaptiveDirective(expiring).getSuccess());
        assertEquals(4, applier.getConcurrencyCeiling());

        clock.incrementAndGet(); // now == expiresAtNanos -> expired

        assertTrue(applier.getConcurrencyCeiling() <= 0);
        // version does NOT roll back — expiry is a read-time filter
        assertEquals(1L, applier.getAppliedDirectiveVersion());
    }

    // s7 — TTL self-disarm across EVERY target: after the injected
    // clock passes a directive's expiry the getter returns the
    // unconstrained sentinel again, so the applier can never get stuck
    // in an adaptive value (the fail-safe the whole design rests on)
    @Test
    public void testEveryTargetSelfDisarmsAtExpiry() {
        java.util.concurrent.atomic.AtomicLong clock = new java.util.concurrent.atomic.AtomicLong(500L);
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule(clock::get);

        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(AdaptiveDirectiveTarget.WORKER_PRIORITY, null, 9L, "t", clock.get() + 100L, 0)).getSuccess());
        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(AdaptiveDirectiveTarget.SCHEDULING_DELAY, null, 2_000L, "t", clock.get() + 100L, 0)).getSuccess());
        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(AdaptiveDirectiveTarget.MEMORY_THRESHOLD, null, 70L, "t", clock.get() + 100L, 0)).getSuccess());
        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(AdaptiveDirectiveTarget.CONCURRENCY, null, 3L, "t", clock.get() + 100L, 0)).getSuccess());
        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(AdaptiveDirectiveTarget.BATCH_SIZE, null, 64L, "t", clock.get() + 100L, 0)).getSuccess());

        assertEquals(9, applier.getWorkerPriorityLevel());
        assertEquals(2_000, applier.getSchedulingDelayMillis());
        assertEquals(70, applier.getMemoryThresholdHeapPercent());
        assertEquals(3, applier.getConcurrencyCeiling());
        assertEquals(64, applier.getBatchSizeItems());

        clock.addAndGet(100L); // now == every expiresAtNanos

        assertTrue(applier.getWorkerPriorityLevel() <= 0);
        assertTrue(applier.getSchedulingDelayMillis() <= 0);
        assertTrue(applier.getMemoryThresholdHeapPercent() <= 0);
        assertTrue(applier.getConcurrencyCeiling() <= 0);
        assertTrue(applier.getBatchSizeItems() <= 0);
    }

    // TESTS — lazy self-healing consumer registration
    @Test
    public void testFirstGetterRegistersConsumerOnce() throws Exception {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        FakeAdaptivePolicy policy = new FakeAdaptivePolicy();
        ModuleManager.getModuleRegistry().storeModule(LxAdaptivePolicyInt.class, policy);

        assertEquals(0, applier.getConcurrencyCeiling());
        assertEquals(1, policy.registrationAttempts());
        assertSame(applier, policy.REGISTERED_CONSUMERS.get(0));

        // repeated reads on a stable policy instance do zero further work
        applier.getConcurrencyCeiling();
        applier.getWorkerPriorityLevel();
        applier.getSchedulingDelayMillis();
        applier.getMemoryThresholdHeapPercent();
        applier.getBatchSizeItems();
        applier.getAppliedDirectiveVersion();

        assertEquals(1, policy.registrationAttempts());
    }

    @Test
    public void testPolicyInstanceChangeTriggersReregistration() throws Exception {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        FakeAdaptivePolicy first = new FakeAdaptivePolicy();
        ModuleManager.getModuleRegistry().storeModule(LxAdaptivePolicyInt.class, first);

        applier.getConcurrencyCeiling();
        assertEquals(1, first.registrationAttempts());

        // perf-module rebuild upserts a NEW AdaptivePolicyEngineModule
        // whose consumer slot is null — the instance identity change is
        // the heal trigger (same-instance overwrite is unrecoverable by
        // design and out of scope)
        FakeAdaptivePolicy second = new FakeAdaptivePolicy();
        ModuleManager.getModuleRegistry().storeModule(LxAdaptivePolicyInt.class, second);
        resetRegisterThrottle(applier);

        applier.getConcurrencyCeiling();

        assertEquals(1, second.registrationAttempts());
        assertSame(applier, second.REGISTERED_CONSUMERS.get(0));
    }

    @Test
    public void testRegistrationFailureRetriedOnlyAfterThrottle() throws Exception {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        CountingFailingPolicy counting = new CountingFailingPolicy();
        ModuleManager.getModuleRegistry().storeModule(LxAdaptivePolicyInt.class, counting);

        applier.getConcurrencyCeiling();
        applier.getConcurrencyCeiling();
        applier.getConcurrencyCeiling();

        // throttled: at most one registration attempt per >=1 s window
        assertEquals(1, counting.attempts);

        resetRegisterThrottle(applier);
        applier.getConcurrencyCeiling();

        assertEquals(2, counting.attempts);
        assertTrue(applier.getConcurrencyCeiling() <= 0);
    }

    private static final class CountingFailingPolicy extends FakeAdaptivePolicy {

        private int attempts;

        @Override
        public ProcessingResult<Boolean> registerDirectiveConsumer(
            LxAdaptiveDirectiveConsumerInt consumer
        ) {
            this.attempts++;
            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "registration failed");
        }
    }

    @Test
    public void testAbsentPolicyModuleReturnsSentinelsWithoutThrowing() {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        ModuleManager.removeModule(LxAdaptivePolicyInt.class);

        assertTrue(applier.getConcurrencyCeiling() <= 0);
        assertTrue(applier.getWorkerPriorityLevel() <= 0);
        assertTrue(applier.getSchedulingDelayMillis() <= 0);
        assertTrue(applier.getMemoryThresholdHeapPercent() <= 0);
        assertTrue(applier.getBatchSizeItems() <= 0);
        assertEquals(0L, applier.getAppliedDirectiveVersion());
    }

    // TESTS — ModuleManager wiring
    @Test
    public void testInitWorkerPoolStoresBothTypedSlots() {
        // isolate from whatever the shared test JVM already registered —
        // initWorkerPool's guard keys on WorkerPoolInt, so all four
        // slots are removed and restored around the call
        ModuleManager.removeModule(WorkerPoolInt.class);
        ModuleManager.removeModule(ExecutionWorkerPoolModule.class);
        ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
        ModuleManager.removeModule(AdaptiveDirectiveApplierModule.class);

        try {
            ModuleManager.initWorkerPool();

            LxAdaptiveRuntimeStateInt state = ModuleManager.getAdaptiveRuntimeState();
            assertNotNull(state, "getAdaptiveRuntimeState() must return the applier after initWorkerPool()");
            assertTrue(ModuleManager.existModule(AdaptiveDirectiveApplierModule.class));
            assertSame(state, ModuleManager.getModule(AdaptiveDirectiveApplierModule.class));
            assertTrue(state instanceof AdaptiveDirectiveApplierModule);
        }
        finally {
            // the pool created by initWorkerPool is lazy (workers spawn on
            // first submit) — shut it down quietly before restoring so no
            // orphaned pool lingers; originals are restored by @AfterEach
            WorkerPoolInt created = ModuleManager.getModule(WorkerPoolInt.class);

            if (created != null)
                created.shutdown(500L);
        }
    }

    // prod-audit L-2 — a FOREIGN WorkerPoolInt pre-registered by an
    // embedding must not silently disarm the adaptive directive
    // pipeline: initWorkerPool used to early-return on the pool slot
    // alone, so the applier was never stored and every
    // LxAdaptiveRuntimeStateInt read stayed unconstrained. The pool
    // slot and the applier slot are now independent — the foreign
    // pool wins its slot untouched while the applier still lands.
    @Test
    public void testInitWorkerPoolStoresApplierDespiteForeignWorkerPool() {
        ForeignWorkerPool foreignPool = new ForeignWorkerPool();

        // isolate all four slots; originals are restored by @AfterEach
        ModuleManager.removeModule(WorkerPoolInt.class);
        ModuleManager.removeModule(ExecutionWorkerPoolModule.class);
        ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
        ModuleManager.removeModule(AdaptiveDirectiveApplierModule.class);
        ModuleManager.getModuleRegistry().storeModule(WorkerPoolInt.class, foreignPool);

        try {
            ModuleManager.initWorkerPool();

            // the foreign pool keeps its slot — initWorkerPool must
            // never replace a pre-registered WorkerPoolInt
            assertSame(foreignPool, ModuleManager.getModule(WorkerPoolInt.class),
                "a foreign WorkerPoolInt registration must win its slot");
            assertNull(ModuleManager.getModule(ExecutionWorkerPoolModule.class),
                "no core pool may be stored alongside a foreign WorkerPoolInt");

            // the adaptive applier is registered independently of the
            // pool slot — without it every directive read stays
            // unconstrained (the L-2 silent-disarm bug)
            LxAdaptiveRuntimeStateInt state = ModuleManager.getAdaptiveRuntimeState();
            assertNotNull(state, "the adaptive applier must register even when a foreign WorkerPoolInt owns the pool slot");
            assertTrue(state instanceof AdaptiveDirectiveApplierModule);
            assertSame(state, ModuleManager.getModule(AdaptiveDirectiveApplierModule.class));
        }
        finally {
            ModuleManager.removeModule(WorkerPoolInt.class);
        }
    }

    // minimal foreign WorkerPoolInt — every method is a quiet stub;
    // the test only needs the TYPE registration to occupy the slot
    private static final class ForeignWorkerPool implements WorkerPoolInt {

        public ProcessingResult<ExecutionPermitInt> acquirePermit(
            String ownerId,
            int maxConcurrency
        ) {
            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "foreign pool stub");
        }

        public ProcessingResult<Boolean> releasePermit(
            ExecutionPermitInt permit
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "released", Boolean.TRUE);
        }

        public ProcessingResult<Boolean> submit(
            ExecutionTask task
        ) {
            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "foreign pool stub");
        }

        public ProcessingResult<Integer> getActiveWorkerCount() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "zero", Integer.valueOf(0));
        }

        public ProcessingResult<Integer> getQueuedCount() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "zero", Integer.valueOf(0));
        }

        public ProcessingResult<Boolean> shutdown(
            long timeoutMillis
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stopped", Boolean.TRUE);
        }

        public ProcessingResult<Boolean> isShutdown() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "running", Boolean.FALSE);
        }
    }

    // TESTS — s7 hot-path guarantees
    // every LxAdaptiveRuntimeStateInt getter runs on the ~50 ms
    // permit-wait loop and on MemoryManagerModule.sampleTick: they must
    // be allocation-free AND log-free per call. A counting sink proves
    // zero log lines across thousands of reads (s1 deferred gap folded
    // in per the s7 spec); the policy module is removed so the
    // registration self-heal stays on its silent absent-module path
    @Test
    public void testGettersEmitNoLogOutputOnHotPath() {
        ModuleManager.removeModule(LxAdaptivePolicyInt.class);

        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        AtomicInteger logLines = new AtomicInteger(0);
        LxLogSinkInt countingSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                logLines.incrementAndGet();
            }
        };

        LogOutputModule.getInstance().setSink(countingSink);

        try {
            // warm-up reads establish any one-time state; the measured
            // window must then be completely silent
            applier.getConcurrencyCeiling();
            applier.getWorkerPriorityLevel();
            applier.getSchedulingDelayMillis();
            applier.getMemoryThresholdHeapPercent();
            applier.getBatchSizeItems();
            applier.getAppliedDirectiveVersion();
            int baseline = logLines.get();

            for (int i = 0; i < 500; i++) {
                applier.getConcurrencyCeiling();
                applier.getWorkerPriorityLevel();
                applier.getSchedulingDelayMillis();
                applier.getMemoryThresholdHeapPercent();
                applier.getBatchSizeItems();
                applier.getAppliedDirectiveVersion();
            }

            assertEquals(baseline, logLines.get(),
                "adaptive runtime-state getters must emit zero log lines per call — they run inside the permit-wait loop and the memory sampler");
        }
        finally {
            LogOutputModule.getInstance().resetSink();
        }
    }

    // TESTS — s7 concurrent delivery (jcstress scenario 2 at unit
    // scale): foreign-engine writers race onAdaptiveDirective while
    // readers race every getter. Invariants: no exception escapes, every
    // read returns either the sentinel or a value inside the target's
    // clamp table (never torn — slots are immutable snapshots), and the
    // applied-version counter ends at exactly the accepted-directive
    // count (monotonic non-decreasing by construction)
    @Test
    public void testConcurrentDirectiveDeliveryAndGetterReads() throws Exception {
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();

        int writerCount = 4;
        int directivesPerWriter = 200;
        int readerCount = 4;
        int readsPerReader = 2_000;

        ExecutorService pool = Executors.newFixedThreadPool(writerCount + readerCount);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger(0);
        AtomicInteger accepted = new AtomicInteger(0);
        // out-of-range probes included on purpose: the write path must
        // clamp, so readers can never observe an out-of-table value
        long[][] probeValues = {
            { AdaptiveDirectiveTarget.CONCURRENCY.ordinal(), 3L },
            { AdaptiveDirectiveTarget.WORKER_PRIORITY.ordinal(), 99L },
            { AdaptiveDirectiveTarget.SCHEDULING_DELAY.ordinal(), 45_000L },
            { AdaptiveDirectiveTarget.MEMORY_THRESHOLD.ordinal(), 0L },
            { AdaptiveDirectiveTarget.BATCH_SIZE.ordinal(), 128L }
        };

        for (int w = 0; w < writerCount; w++) {
            final int writerIndex = w;
            pool.submit(() -> {
                try {
                    startGate.await();

                    for (int i = 0; i < directivesPerWriter; i++) {
                        long[] probe = probeValues[(writerIndex + i) % probeValues.length];
                        AdaptiveDirectiveTarget target = AdaptiveDirectiveTarget.values()[(int) probe[0]];
                        AdaptiveDirective directive = new AdaptiveDirective(
                            target, null, probe[1], "concurrent", System.nanoTime() + FAR_FUTURE_NANOS, 0
                        );

                        ProcessingResult<Boolean> result = applier.onAdaptiveDirective(directive);

                        if (result != null && Boolean.TRUE.equals(result.getSuccess()))
                            accepted.incrementAndGet();
                    }
                }
                catch (Throwable t) {
                    failures.incrementAndGet();
                }
            });
        }

        for (int r = 0; r < readerCount; r++) {
            pool.submit(() -> {
                try {
                    startGate.await();

                    for (int i = 0; i < readsPerReader; i++) {
                        // every read must be sentinel or inside the
                        // apply clamp table — a torn/mutated slot would
                        // surface as an out-of-range value here
                        int concurrency = applier.getConcurrencyCeiling();
                        int priority = applier.getWorkerPriorityLevel();
                        int delay = applier.getSchedulingDelayMillis();
                        int memory = applier.getMemoryThresholdHeapPercent();
                        int batch = applier.getBatchSizeItems();
                        long version = applier.getAppliedDirectiveVersion();

                        if (concurrency != 0 && concurrency < 1)
                            throw new AssertionError("concurrency ceiling out of range: " + concurrency);
                        if (priority != 0 && (priority < 1 || priority > 10))
                            throw new AssertionError("worker priority out of range: " + priority);
                        if (delay != 0 && (delay < 0 || delay > 30_000))
                            throw new AssertionError("scheduling delay out of range: " + delay);
                        if (memory != 0 && (memory < 1 || memory > 100))
                            throw new AssertionError("memory threshold out of range: " + memory);
                        if (batch != 0 && batch < 1)
                            throw new AssertionError("batch size out of range: " + batch);
                        if (version < 0L)
                            throw new AssertionError("applied version went negative: " + version);
                    }
                }
                catch (Throwable t) {
                    failures.incrementAndGet();
                }
            });
        }

        startGate.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30L, TimeUnit.SECONDS), "concurrent directive/read test must terminate");

        assertEquals(0, failures.get(), "no exception may escape the write or read path under concurrency");
        assertEquals(writerCount * directivesPerWriter, accepted.get(),
            "every well-formed directive must be accepted (out-of-range values clamp, never reject)");
        // last-push-wins + monotonic version: the counter ends at the
        // accepted count and never decreased (readers observed only
        // non-negative, in-range snapshots throughout)
        assertEquals(accepted.get(), applier.getAppliedDirectiveVersion());
    }
}
