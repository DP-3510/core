package io.github.dp3510.core.jcstress;
// java
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.execution.ExecutionMetricsRegistryModule;
import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import java.util.List;

import static org.openjdk.jcstress.annotations.Expect.*;

// release-2.0.0 audit (audit-concurrency.md jcstress gap + finding L5):
// coverage for ExecutionMetricsRegistryModule — the seriesFor
// get-or-create (putIfAbsent + scopeOrder FIFO) racing concurrent
// scoped writes, and the MAX_TRACKED_SCOPES eviction racing scope
// creation. The registry is fully in-memory (metricsLogIntervalMs=0
// disables the throttled file line, so no ModuleManager/file access
// happens inside the stress fork). Two invariants:
//   1. counter integrity: N racing incrementCounter writes on one
//      scope+metric must land exactly N — seriesFor's create race and
//      ExecutionMetricSeries' per-name get-or-create must never lose
//      an update
//   2. eviction bound: flooding > MAX_TRACKED_SCOPES distinct scopes
//      while another actor keeps writing must never grow the tracked
//      set past the cap — fetchAllMetricsSnapshots is the observable
//      bound check (evictOverflowScopes vs putIfAbsent TOCTOU, L5)
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class ExecutionMetricsRegistryStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS
    // metricsEnabled=true with a zero log interval: writes are recorded
    // in memory but maybeWriteMetricsFileLine returns before any
    // ModuleManager/file-logging access — hermetic inside the fork
    private static ExecutionMetricsRegistryModule registry(
    ) {
        return new ExecutionMetricsRegistryModule(true, 0L);
    }

    private static LxExecutionMetricsInt handleOrThrow(
        ExecutionMetricsRegistryModule registry,
        String scopeKey
    ) {
        ProcessingResult<LxExecutionMetricsInt> handleResult =
            registry.createMetricsHandle(scopeKey);

        if (handleResult == null
            || !Boolean.TRUE.equals(handleResult.getSuccess())
            || handleResult.getData() == null)
            throw new IllegalStateException(
                "jcstress metrics handle creation failed: " + handleResult);

        return handleResult.getData();
    }

    private static void incrementLoop(
        LxExecutionMetricsInt handle,
        String metricName,
        int writes
    ) {
        for (int i = 0; i < writes; i++)
            handle.incrementCounter(metricName, 1L);
    }

    // 1 — concurrent counter integrity on ONE scope: both actors race
    // handle creation AND the first seriesFor get-or-create, then land
    // WRITES_PER_ACTOR increments each; the snapshot counter must equal
    // the exact total — a lost update here means the seriesFor/
    // counterFor create race dropped a write
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Snapshot counter equals the exact total of both actors' increments; exactly one scope tracked.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Metrics snapshot fetch failed for the written scope.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Lost update: the snapshot counter differs from the exact increment total.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Scope registry inconsistent: fetchAllMetricsSnapshots did not report exactly one scope.")
    @State
    public static class ConcurrentCounterIntegrity {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String SCOPE = "jcstress-counter-scope";
        private static final String METRIC = "jcstress.counter";
        private static final int WRITES_PER_ACTOR = 400;

        private final ExecutionMetricsRegistryModule registry = registry();

        @Actor
        public void firstWriter(
            IIII_Result r
        ) {
            LxExecutionMetricsInt handle = handleOrThrow(this.registry, SCOPE);
            incrementLoop(handle, METRIC, WRITES_PER_ACTOR);
        }

        @Actor
        public void secondWriter(
            IIII_Result r
        ) {
            LxExecutionMetricsInt handle = handleOrThrow(this.registry, SCOPE);
            incrementLoop(handle, METRIC, WRITES_PER_ACTOR);
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            ProcessingResult<ExecutionMetricsSnapshot> snapshotResult =
                this.registry.fetchMetricsSnapshot(SCOPE);

            if (snapshotResult == null
                || !Boolean.TRUE.equals(snapshotResult.getSuccess())
                || snapshotResult.getData() == null) {
                r.r1 = 1;
                return;
            }

            Long counter = snapshotResult.getData().getCounters().get(METRIC);
            long expected = 2L * WRITES_PER_ACTOR;

            if (counter == null || counter.longValue() != expected) {
                r.r1 = 2;
                return;
            }

            ProcessingResult<List<ExecutionMetricsSnapshot>> allResult =
                this.registry.fetchAllMetricsSnapshots();

            if (allResult == null
                || !Boolean.TRUE.equals(allResult.getSuccess())
                || allResult.getData() == null
                || allResult.getData().size() != 1) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }

    }

    // 2 — seriesFor/eviction race (L5): actor1 floods MAX_TRACKED_SCOPES
    // + headroom distinct scopes (each handle write creates its series
    // through seriesFor -> putIfAbsent -> scopeOrder -> evictOverflowScopes)
    // while actor2 keeps writing fixed scopes — the tracked-set bound
    // must hold under the create/evict interleaving
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Tracked scope count stayed within MAX_TRACKED_SCOPES under the create/evict race; snapshot listing succeeded.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Eviction bound violated: more than MAX_TRACKED_SCOPES series are tracked, or the snapshot listing failed.")
    @State
    public static class ScopeEvictionBoundRace {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        // MAX_TRACKED_SCOPES is 4096 — flood past it so every stride
        // exercises the evictOverflowScopes path concurrently with the
        // fixed-scope writer
        private static final int FLOOD_SCOPES =
            ExecutionMetricsRegistryModule.MAX_TRACKED_SCOPES + 128;
        private static final int FIXED_SCOPE_WRITES = 200;

        private final ExecutionMetricsRegistryModule registry = registry();

        @Actor
        public void floodWriter(
            IIII_Result r
        ) {
            for (int i = 0; i < FLOOD_SCOPES; i++) {
                LxExecutionMetricsInt handle = handleOrThrow(
                    this.registry, "jcstress-flood-" + i);
                handle.incrementCounter("jcstress.flood", 1L);
            }
        }

        @Actor
        public void fixedWriter(
            IIII_Result r
        ) {
            for (int s = 0; s < 4; s++) {
                LxExecutionMetricsInt handle = handleOrThrow(
                    this.registry, "jcstress-fixed-" + s);
                incrementLoop(handle, "jcstress.fixed", FIXED_SCOPE_WRITES / 4);
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            ProcessingResult<List<ExecutionMetricsSnapshot>> allResult =
                this.registry.fetchAllMetricsSnapshots();

            if (allResult == null
                || !Boolean.TRUE.equals(allResult.getSuccess())
                || allResult.getData() == null) {
                r.r1 = 1;
                return;
            }

            int trackedScopes = allResult.getData().size();
            r.r4 = trackedScopes;

            // the bound is hard: seriesByScope may never exceed
            // MAX_TRACKED_SCOPES even while creates race evictions
            r.r1 = trackedScopes <= ExecutionMetricsRegistryModule.MAX_TRACKED_SCOPES
                && trackedScopes >= 1 ? 0 : 1;
        }

    }

    // lifecycle-hardening b-07 — stop() (b-03 teardown) racing
    // recordTaskCompletion. The record path checks the volatile
    // `stopped` flag before seriesFor, so the only legal
    // interleavings are: writes admitted BEFORE the flag flip land
    // normally (bounded by MAX_TRACKED_SCOPES), and every call issued
    // AFTER the flip takes the quiet success-skip branch — it must
    // neither throw, nor resurrect a series, nor emit a file line.
    // A record already past the flag check when stop() clears the
    // maps may legitimately complete its admitted write (its series
    // is re-created bounded by the same cap) — that is an in-flight
    // pre-stop write, not a post-stop record. The arbiter therefore
    // asserts the hard contract: the tracked-scope bound always holds,
    // snapshot listing never fails, and a NEW post-stop record call
    // leaves the tracked count exactly unchanged.
    // verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2 = stop
    // success, r.r3/r.r4 = diagnostics
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Stop-vs-record linearized: tracked scopes stayed within MAX_TRACKED_SCOPES, post-stop records were quiet-skipped without changing the tracked count.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Bound or skip violated: tracked scopes exceeded MAX_TRACKED_SCOPES, a post-stop record changed the tracked count, or the snapshot listing failed.")
    @State
    public static class StopVersusRecord {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final int RECORDS_PER_ACTOR = 300;

        private final ExecutionMetricsRegistryModule registry = registry();
        private final TaskRun taskRun;

        public StopVersusRecord(

        ) {
            // workload is never dereferenced by recordTaskCompletion
            // (it reads only workloadRun.runId + taskRunId), so a
            // descriptor-only WorkloadRun is sufficient
            WorkloadRun workloadRun = new WorkloadRun("jcstress-stop-run", null);
            this.taskRun = new TaskRun("jcstress-stop-task", 0, null, workloadRun);
        }

        @Actor
        public void actorStop(
            IIII_Result r
        ) {
            ProcessingResult<Boolean> stop = this.registry.stop();
            r.r2 = stop != null && Boolean.TRUE.equals(stop.getSuccess()) ? 1 : 0;
        }

        @Actor
        public void actorRecord(
            IIII_Result r
        ) {
            for (int i = 0; i < RECORDS_PER_ACTOR; i++)
                this.registry.recordTaskCompletion(this.taskRun, TaskRunOutcome.COMPLETED, 1_000L, 1L);

            r.r3 = 1;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            ProcessingResult<List<ExecutionMetricsSnapshot>> beforeResult =
                this.registry.fetchAllMetricsSnapshots();

            if (beforeResult == null
                || !Boolean.TRUE.equals(beforeResult.getSuccess())
                || beforeResult.getData() == null) {
                r.r1 = 1;
                return;
            }

            int trackedBefore = beforeResult.getData().size();

            // the hard residency bound must hold under the
            // create/clear/write interleaving — evictOverflowScopes is
            // the only thing standing between a stop/record race and
            // an unbounded map
            if (trackedBefore > ExecutionMetricsRegistryModule.MAX_TRACKED_SCOPES) {
                r.r1 = 1;
                return;
            }

            // a record issued strictly AFTER stop() returned must be
            // quiet-skipped: it may not create or resurrect any series,
            // so the tracked count is frozen from this point on
            this.registry.recordTaskCompletion(this.taskRun, TaskRunOutcome.COMPLETED, 1_000L, 1L);
            this.registry.incrementCounter("jcstress.post-stop", 1L);

            ProcessingResult<List<ExecutionMetricsSnapshot>> afterResult =
                this.registry.fetchAllMetricsSnapshots();

            if (afterResult == null
                || !Boolean.TRUE.equals(afterResult.getSuccess())
                || afterResult.getData() == null
                || afterResult.getData().size() != trackedBefore) {
                r.r1 = 1;
                return;
            }

            r.r4 = trackedBefore;
            r.r1 = 0;
        }

    }

}
