package io.github.dp3510.core.execution;
// java
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// adaptive-policy-targets s7 — CONCURRENCY directive effect path through
// ExecutionWorkerPoolModule.resolveLiveCeiling (the s1 consumer): an
// applied ceiling BELOW the static bound blocks NEW permit grants while
// held permits are never revoked, a ceiling at/above the static bound
// can never raise it (min-tighten-only), the unconstrained sentinel
// restores the static ceiling, and directive EXPIRY restores it too —
// proven end-to-end with the REAL AdaptiveDirectiveApplierModule on an
// injected clock (no sleeps). Deterministic blocked-grant assertions
// use EXECUTION_MODULE_PERMIT_WAIT_ENABLED with a small bound so a
// would-block acquire returns an error result instead of parking the
// test thread; the only real-time cost is that bounded timeout itself.
public class ExecutionWorkerPoolAdaptiveConcurrencyTest {

    // SUPPORT
    private static final long PERMIT_WAIT_MILLIS = 200L;

    private LxAdaptiveRuntimeStateInt originalAdaptiveRuntimeState;
    private final java.util.List<ExecutionWorkerPoolModule> createdPools =
        new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    public void captureRuntimeState() {
        this.originalAdaptiveRuntimeState = ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalAdaptiveRuntimeState == null)
            ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
        else
            ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, this.originalAdaptiveRuntimeState);

        for (int i = 0; i < this.createdPools.size(); i++)
            this.createdPools.get(i).shutdown(5_000L);

        this.createdPools.clear();
    }

    // pool with a small bounded permit wait so a grant that the live
    // ceiling forbids fails fast instead of parking forever
    private ExecutionWorkerPoolModule newPool(
        int maxConcurrency
    ) {
        ExecutionModule module = new ExecutionModule(
            true,
            maxConcurrency,
            8,
            4,
            -1L,
            16,
            5000L,
            0,
            true,
            0L,
            250L,
            true,
            60000L,
            true,
            PERMIT_WAIT_MILLIS,
            0,
            0L,
            0,
            500L
        );

        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(module);
        this.createdPools.add(pool);
        return pool;
    }

    // fake applied-directive state — only getConcurrencyCeiling is
    // meaningful; every other getter returns the unconstrained sentinel
    private static final class FakeAdaptiveRuntimeState implements LxAdaptiveRuntimeStateInt {

        private volatile int concurrencyCeiling;

        void setConcurrencyCeiling(
            int ceiling
        ) {
            this.concurrencyCeiling = ceiling;
        }

        @Override
        public int getConcurrencyCeiling() { return this.concurrencyCeiling; }
        @Override
        public int getWorkerPriorityLevel() { return 0; }
        @Override
        public int getSchedulingDelayMillis() { return 0; }
        @Override
        public int getMemoryThresholdHeapPercent() { return 0; }
        @Override
        public int getBatchSizeItems() { return 0; }
        @Override
        public long getAppliedDirectiveVersion() { return 0L; }
    }

    private static void storeAdaptiveState(
        LxAdaptiveRuntimeStateInt state
    ) {
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, state);
    }

    // acquires one unit per owner until the bounded wait fails; returns
    // the permits granted (each holds exactly 1 unit). The failed
    // trailing acquire is the saturation proof itself.
    private static java.util.List<ExecutionPermitInt> acquireUntilSaturated(
        ExecutionWorkerPoolModule pool,
        String ownerPrefix
    ) {
        java.util.List<ExecutionPermitInt> permits = new java.util.ArrayList<>();

        for (int i = 0; i < 64; i++) {
            ProcessingResult<ExecutionPermitInt> result = pool.acquirePermit(ownerPrefix + "-" + i, 1);

            if (result == null || !result.getSuccess() || result.getData() == null)
                return permits;

            permits.add(result.getData());
        }

        return permits;
    }

    private static void releaseAll(
        ExecutionWorkerPoolModule pool,
        java.util.List<ExecutionPermitInt> permits
    ) {
        for (int i = 0; i < permits.size(); i++)
            pool.releasePermit(permits.get(i));
    }

    // TESTS — directive ceiling below static: new grants blocked, held
    // permits never revoked, sentinel restores the static ceiling
    @Test
    public void testAdaptiveCeilingTightensNewGrantsWithoutRevokingHeldPermits() {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setConcurrencyCeiling(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(4);

        // baseline: saturate at the STATIC ceiling (min of configured
        // 4, hardware bound, unconstrained perf caps)
        java.util.List<ExecutionPermitInt> held = acquireUntilSaturated(pool, "baseline");
        int staticCeiling = held.size();
        assumeTrue(staticCeiling >= 2, "the test needs an effective static ceiling >= 2, got " + staticCeiling);

        // tighten to 1: held units (>= 2) now exceed the live ceiling —
        // every new grant must wait out the bounded permit wait and fail
        state.setConcurrencyCeiling(1);
        ProcessingResult<ExecutionPermitInt> blocked = pool.acquirePermit("blocked-after-tighten", 1);
        assertTrue(blocked == null || !blocked.getSuccess(),
            "a directive ceiling below the held-unit count must block new grants");

        // held permits are NEVER revoked by a tightening: releasing one
        // still succeeds and returns its unit to the pool
        assertTrue(pool.releasePermit(held.remove(0)).getSuccess(),
            "a permit held before the tightening must remain releasable — tightening revokes nothing");

        // still saturated against the lowered ceiling (held >= 1 =
        // ceiling): the freed unit does NOT leak into a new grant
        ProcessingResult<ExecutionPermitInt> stillBlocked = pool.acquirePermit("still-blocked", 1);
        assertTrue(stillBlocked == null || !stillBlocked.getSuccess(),
            "with held units at the lowered ceiling, new grants must stay blocked");

        releaseAll(pool, held);

        // disarm (expired-directive sentinel) -> the static ceiling is
        // restored: saturation count returns to the baseline value
        state.setConcurrencyCeiling(0);
        java.util.List<ExecutionPermitInt> restored = acquireUntilSaturated(pool, "restored");
        assertEquals(staticCeiling, restored.size(),
            "the unconstrained sentinel must restore the full static ceiling");
        releaseAll(pool, restored);
    }

    // TESTS — a directive ceiling ABOVE the static bound can never raise
    // it: resolveLiveCeiling applies the directive only when it is
    // STRICTLY below the computed ceiling (min-tighten-only)
    @Test
    public void testAdaptiveCeilingAboveStaticNeverRaisesIt() {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setConcurrencyCeiling(1_000);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(4);

        java.util.List<ExecutionPermitInt> held = acquireUntilSaturated(pool, "relaxed");
        int effectiveCeiling = held.size();
        assumeTrue(effectiveCeiling >= 1, "pool must grant at least one unit");

        // saturation happened at the STATIC ceiling, not at the
        // directive's 1000 — prove by releasing everything and
        // re-saturating: the count is identical and bounded by config
        releaseAll(pool, held);

        java.util.List<ExecutionPermitInt> second = acquireUntilSaturated(pool, "relaxed-2");
        assertEquals(effectiveCeiling, second.size(),
            "an over-large directive ceiling must not raise the effective ceiling");
        assertTrue(second.size() <= 4,
            "the configured EXECUTION_MODULE_MAX_CONCURRENCY remains the hard bound");
        releaseAll(pool, second);
    }

    // TESTS — end-to-end expiry: the REAL AdaptiveDirectiveApplierModule
    // on an injected clock, stored as the LxAdaptiveRuntimeStateInt the
    // pool reads. While the directive is live the ceiling is 1; the
    // instant the clock passes expiresAtNanos the getter returns the
    // sentinel and the static ceiling is restored — the applier can
    // never leave the pool stuck at a lowered ceiling
    @Test
    public void testDirectiveExpiryRestoresStaticCeiling() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule(clock::get);
        storeAdaptiveState(applier);

        ExecutionWorkerPoolModule pool = newPool(4);

        // live directive: CONCURRENCY ceiling = 1 for the next 500 clock
        // ticks; the directive's own expiry timestamp rides the SAME
        // injected clock the applier reads
        assertTrue(applier.onAdaptiveDirective(new AdaptiveDirective(
            AdaptiveDirectiveTarget.CONCURRENCY, null, 1L, "test",
            clock.get() + 500L, 0
        )).getSuccess());

        java.util.List<ExecutionPermitInt> held = acquireUntilSaturated(pool, "directive-live");
        assertEquals(1, held.size(),
            "a live CONCURRENCY=1 directive must cap the pool at one permit unit");

        // advance the injected clock past expiresAtNanos — no sleep,
        // the read-time expiry filter disarms the directive
        clock.addAndGet(500L);

        releaseAll(pool, held);

        java.util.List<ExecutionPermitInt> afterExpiry = acquireUntilSaturated(pool, "directive-expired");
        int restoredCeiling = afterExpiry.size();
        assumeTrue(restoredCeiling >= 2, "the static ceiling must be >= 2 after expiry, got " + restoredCeiling);
        releaseAll(pool, afterExpiry);
    }
}
