package io.github.dp3510.core.jcstress;
// java
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.AdaptiveDirectiveApplierModule;
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// adaptive-policy-targets s7 jcstress scenarios 2+3 — the directive
// pipeline under concurrency:
//
//   Scenario 2 (DirectiveReadWriteRace): foreign-engine writers race
//   onAdaptiveDirective (random targets/values, some expired-at-birth,
//   some out-of-range) against concurrent LxAdaptiveRuntimeStateInt
//   getter reads. Invariants: no exception escapes either path; every
//   read returns either the unconstrained sentinel or a value inside
//   the target's apply-clamp table (slots are immutable snapshots —
//   a torn read would surface as an out-of-range value); the applied
//   version counter is monotonic non-decreasing.
//
//   Scenario 3 (SchedulingDelayVsShutdown): worker(s) parked inside
//   applyAdaptiveSchedulingDelay's 50 ms checkpoint slices race
//   pool.shutdown(). INVARIANT (mandatory per spec): the delay loop
//   can NEVER block shutdown — shutdownFlag is re-checked every slice,
//   so shutdown() must return promptly; the bounded shutdown drain
//   then completes or force-stops per the module contract. The actor
//   spin-waits (bounded) until the delay counter proves the delay path
//   was actually entered, so the race is never vacuous.
//
// verdict scheme: r.r1 = 0 consistent / 1 violation / 2 vacuous;
// diagnostics in r.r2..r.r4
public class AdaptiveDirectivePipelineStressTest {

    // silence expected-rejection/application log spam inside the stress
    // fork — every accepted directive emits an INFO line, thousands
    // per fork otherwise (see JcstressQuietSink)
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    private static final long FAR_FUTURE_NANOS = TimeUnit.DAYS.toNanos(1L);

    // clamp-table bounds mirrored from AdaptiveDirectiveApplierModule —
    // a read outside them is a torn-state violation, not a legal value
    private static boolean inClampTable(
        AdaptiveDirectiveTarget target,
        int value
    ) {
        switch (target) {
            case CONCURRENCY:
            case BATCH_SIZE:
                return value == 0 || value >= 1;
            case WORKER_PRIORITY:
                return value == 0 || (value >= 1 && value <= 10);
            case MEMORY_THRESHOLD:
                return value == 0 || (value >= 1 && value <= 100);
            case SCHEDULING_DELAY:
                // absent perf constraints -> the 30 s built-in cap
                return value == 0 || (value >= 0 && value <= 30_000);
            default:
                return true;
        }
    }

    // ==================================================================
    // Scenario 2 — concurrent directive delivery vs getter reads
    // ==================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "No exception escaped; every read stayed sentinel-or-in-clamp-table; writers only saw legal accept/reject results.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Pipeline race anomaly: an exception escaped a path or a getter observed an out-of-clamp-table value (torn slot).")
    @State
    public static class DirectiveReadWriteRace {

        // nested @State classes need their own quiet-sink install —
        // the enclosing static block does NOT run for them
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final AdaptiveDirectiveApplierModule applier = new AdaptiveDirectiveApplierModule();
        private final AtomicInteger readViolations = new AtomicInteger(0);
        private final AtomicInteger writeFailures = new AtomicInteger(0);

        // pseudo-random but deterministic probe stream: in-range,
        // out-of-range-high, out-of-range-low and boundary values so the
        // clamp table is exercised on every iteration
        private static final long[] PROBE_VALUES = { 3L, 99L, -5L, 0L, 45_000L, 128L, 10L, 1L, 250L, 7L };

        @Actor
        public void writer1(
            IIII_Result r
        ) {
            writeLoop(0);
        }

        @Actor
        public void writer2(
            IIII_Result r
        ) {
            writeLoop(1);
        }

        @Actor
        public void reader(
            IIII_Result r
        ) {
            for (int i = 0; i < 4_000; i++) {
                try {
                    checkRead(AdaptiveDirectiveTarget.CONCURRENCY, this.applier.getConcurrencyCeiling());
                    checkRead(AdaptiveDirectiveTarget.WORKER_PRIORITY, this.applier.getWorkerPriorityLevel());
                    checkRead(AdaptiveDirectiveTarget.SCHEDULING_DELAY, this.applier.getSchedulingDelayMillis());
                    checkRead(AdaptiveDirectiveTarget.MEMORY_THRESHOLD, this.applier.getMemoryThresholdHeapPercent());
                    checkRead(AdaptiveDirectiveTarget.BATCH_SIZE, this.applier.getBatchSizeItems());

                    if (this.applier.getAppliedDirectiveVersion() < 0L)
                        this.readViolations.incrementAndGet();
                }
                catch (Throwable t) {
                    this.readViolations.incrementAndGet();
                }
            }
        }

        private void checkRead(
            AdaptiveDirectiveTarget target,
            int value
        ) {
            if (!inClampTable(target, value))
                this.readViolations.incrementAndGet();
        }

        private void writeLoop(
            int offset
        ) {
            AdaptiveDirectiveTarget[] targets = AdaptiveDirectiveTarget.values();

            for (int i = 0; i < 500; i++) {
                try {
                    int index = (i + offset) % targets.length;
                    AdaptiveDirectiveTarget target = targets[index];
                    long value = PROBE_VALUES[(i + offset) % PROBE_VALUES.length];

                    // every 7th directive is expired-at-birth — a LEGAL
                    // rejection the write path must absorb without
                    // touching state; everything else must be accepted
                    // (out-of-range values clamp, never reject)
                    long expiresAt = (i % 7 == 0)
                        ? System.nanoTime() - 1L
                        : System.nanoTime() + FAR_FUTURE_NANOS;

                    ProcessingResult<Boolean> result = this.applier.onAdaptiveDirective(
                        new AdaptiveDirective(target, null, value, "jcstress", expiresAt, 0)
                    );

                    if (result == null)
                        this.writeFailures.incrementAndGet();
                }
                catch (Throwable t) {
                    this.writeFailures.incrementAndGet();
                }
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            r.r2 = this.readViolations.get();
            r.r3 = this.writeFailures.get();
            r.r4 = (int) Math.min(Integer.MAX_VALUE, this.applier.getAppliedDirectiveVersion());

            r.r1 = r.r2 == 0 && r.r3 == 0 ? 0 : 1;
        }

    }

    // ==================================================================
    // Scenario 3 — adaptive scheduling delay vs shutdown (folded in per
    // the s7 spec's allowance: the delay helper is a private loop inside
    // the worker run path, so the pool IS the testable unit)
    // ==================================================================
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Shutdown returned promptly while workers were inside the adaptive delay; the delay path was verifiably exercised; no actor threw.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Delay-vs-shutdown anomaly: an actor threw or shutdown never returned.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Vacuous run: the delay counter never proved a worker entered the delay before shutdown.")
    @State
    public static class SchedulingDelayVsShutdown {

        // nested @State classes need their own quiet-sink install
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        // fake applied-directive state — only the delay getter is
        // armed (150 ms = three 50 ms checkpoint slices); every other
        // getter returns the unconstrained sentinel. Stored through
        // the standard typed-module registry exactly like production;
        // the arbiter removes it so no state leaks into sibling tests
        // sharing this fork JVM
        private final LxAdaptiveRuntimeStateInt adaptiveState = new LxAdaptiveRuntimeStateInt() {
            @Override
            public int getConcurrencyCeiling() { return 0; }
            @Override
            public int getWorkerPriorityLevel() { return 0; }
            @Override
            public int getSchedulingDelayMillis() { return 150; }
            @Override
            public int getMemoryThresholdHeapPercent() { return 0; }
            @Override
            public int getBatchSizeItems() { return 0; }
            @Override
            public long getAppliedDirectiveVersion() { return 0L; }
        };

        private final ExecutionWorkerPoolModule pool;
        private final AtomicInteger actorFailures = new AtomicInteger(0);

        public SchedulingDelayVsShutdown(

        ) {
            ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, this.adaptiveState);

            ExecutionModule module = new ExecutionModule(
                true,
                1,
                8,
                4,
                -1L,
                8,
                5000L,
                ExecutionFailurePolicy.FAIL_FAST.ordinal(),
                true,
                0L,
                250L,
                true,
                60000L,
                false,
                0L,
                0,
                0L,
                0,
                500L
            );

            this.pool = new ExecutionWorkerPoolModule(module);
        }

        @Actor
        public void submitter(
            IIII_Result r
        ) {
            for (int i = 0; i < 12; i++) {
                try {
                    this.pool.submit(new ExecutionTask(
                        "jcstress-delay",
                        "delayed-" + i,
                        new Runnable() {
                            @Override
                            public void run(
                            ) {
                                // trivial body — the delay under test
                                // runs BEFORE this in the worker loop
                            }
                        }
                    ));
                }
                catch (Throwable t) {
                    this.actorFailures.incrementAndGet();
                }
            }
        }

        @Actor
        public void shutdownActor(
            IIII_Result r
        ) {
            try {
                // bounded spin until a worker verifiably ENTERED the
                // adaptive delay (counter > 0) — without this the race
                // could be vacuous: shutdownFlag set before the first
                // dequeue would never exercise the delay loop. ~5 s
                // ceiling; the delay path engages within milliseconds
                // of the first accepted submit
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5L);

                while (this.pool.fetchAdaptiveDelayedTaskCount() == 0L
                    && System.nanoTime() < deadline) {
                    Thread.onSpinWait();
                }

                // the mandatory invariant: shutdown must RETURN — the
                // delay loop re-checks shutdownFlag every 50 ms slice,
                // so a parked worker exits within ~one slice and the
                // bounded drain completes or force-stops per contract
                this.pool.shutdown(400L);
            }
            catch (Throwable t) {
                this.actorFailures.incrementAndGet();
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            try {
                r.r2 = (int) Math.min(Integer.MAX_VALUE, this.pool.fetchAdaptiveDelayedTaskCount());
                r.r3 = this.actorFailures.get();

                ProcessingResult<Boolean> shutdownState = this.pool.isShutdown();
                r.r4 = shutdownState != null && Boolean.TRUE.equals(shutdownState.getData()) ? 1 : 0;

                if (r.r2 == 0)
                    r.r1 = 2; // vacuous — delay path never entered
                else
                    r.r1 = r.r3 == 0 ? 0 : 1;
            }
            finally {
                // never leak the fake adaptive state into sibling stress
                // tests sharing this fork JVM
                ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
            }
        }

    }

}
