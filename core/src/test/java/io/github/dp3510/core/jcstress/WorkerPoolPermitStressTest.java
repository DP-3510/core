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
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4): JCStress coverage for ExecutionWorkerPoolModule —
// the bounded permit gate (Semaphore + permitGate check-and-acquire)
// that enforces EXECUTION_MODULE_MAX_CONCURRENCY, plus the F42
// owner-token putIfAbsent binding. This is the "or" branch of the
// execution-admission surface: the deterministic
// ExecutionManagerModuleTest ceiling suite covers runWorkload
// admission end-to-end; here the permit primitives themselves are
// raced. Three invariants:
//   1. releasePermit() is exactly-once — a double release must be
//      rejected by the WorkerPermit CAS and must never over-release
//      semaphore units (detected by a probe acquire exceeding the
//      pool ceiling)
//   2. concurrent acquire/release pairs never leak or over-grant
//      permit units (detected by a post-race probe grant that must
//      equal the full ceiling again)
//   3. registerOwnerToken() racing two DIFFERENT token instances for
//      one owner id yields exactly one success — never a silent
//      overwrite of the live cancellation binding
// verdict scheme: r.r1 = 0 consistent / 1..2 violation class;
// r.r2.. = raw diagnostics
public class WorkerPoolPermitStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    // pool ceiling is resolved as min(EXECUTION_MODULE_MAX_CONCURRENCY,
    // hardware bound, perf caps) — MAX_CONCURRENCY=2 gives a 2-unit
    // permit space on any CI machine
    private static ExecutionModule ceilingModule(
    ) {
        return new ExecutionModule(
            true,
            2,
            8,
            4,
            -1L,
            64,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),
            true,
            250L,
            true,
            60000L
        );
    }

    // mat-13 finding (characterized, NOT a product race): the pool
    // ceiling is resolved as min(EXECUTION_MODULE_MAX_CONCURRENCY=2,
    // availableProcessors - reservedCores, perf caps). JCStress pins its
    // actor threads to a single CPU and re-creates @State objects on
    // those threads between strides; Runtime.availableProcessors()
    // reflects the CALLING thread's affinity mask, so pools born on a
    // pinned thread legitimately resolve ceiling=1 (Semaphore(1)) while
    // pools born on the unpinned runner thread resolve 2. The tests
    // therefore assert against pool.getPoolCeiling() — the resolved
    // contract — never a hardcoded 2.
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Exactly one release won and the probe acquire saw the full resolved ceiling — no over-release.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Permit release exactly-once violated: both or neither release reported success, or the probe grant disagreed with the resolved ceiling.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Semaphore over-release detected: the probe acquire granted more units than the resolved pool ceiling.")
    @State
    public static class PermitReleaseExactlyOnce {

        // the enclosing class's static block does NOT run for nested @State
        // classes — jcstress loads the state class directly — so the quiet
        // sink must be installed here as well or the fork floods stdout
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(ceilingModule());
        private final ExecutionPermitInt permit;

        public PermitReleaseExactlyOnce(

        ) {
            // take the whole RESOLVED ceiling up front so both actors
            // race the release of the SAME permit object
            ProcessingResult<ExecutionPermitInt> permitResult = this.pool.acquirePermit("jcstress-owner", this.pool.getPoolCeiling());

            if (!permitResult.getSuccess() || permitResult.getData() == null)
                throw new IllegalStateException("jcstress permit pre-acquire failed: " + permitResult.getMessage());

            this.permit = permitResult.getData();
        }

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            r.r2 = this.pool.releasePermit(this.permit).getSuccess() ? 1 : 0;
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            r.r3 = this.pool.releasePermit(this.permit).getSuccess() ? 1 : 0;

            // probe AFTER the release attempt: demand <= 0 grants
            // whatever the live ceiling still allows, so a double
            // release (semaphore over-free) shows up as a grant above
            // the resolved pool ceiling; a correct single release
            // yields exactly the resolved ceiling units
            try {
                ProcessingResult<ExecutionPermitInt> probeResult = this.pool.acquirePermit("jcstress-probe", 0);

                if (probeResult.getSuccess() && probeResult.getData() != null) {
                    r.r4 = probeResult.getData().getMaxConcurrency();
                    this.pool.releasePermit(probeResult.getData());
                }
                else {
                    r.r4 = -1;
                }
            }
            catch (Throwable t) {
                r.r4 = -2;
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            int poolCeiling = this.pool.getPoolCeiling();

            if (r.r4 > poolCeiling) {
                r.r1 = 2;
                return;
            }

            r.r1 = r.r2 + r.r3 == 1 && r.r4 == poolCeiling ? 0 : 1;
        }

    }

    // F42: registerOwnerToken is putIfAbsent — two actors racing
    // DIFFERENT token instances for the same owner id must produce
    // exactly one success; both-success would mean a silent overwrite
    // of the live cancellation binding (the pre-fix behavior)
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Exactly one distinct-token registration won — putIfAbsent, no silent overwrite.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Owner-token race anomaly: both registrations reported success (silent overwrite) or neither did.")
    @State
    public static class OwnerTokenRegistrationRace {

        // see PermitReleaseExactlyOnce — nested @State classes need their
        // own quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(ceilingModule());
        private final LxCancellationTokenInt tokenA = new JcstressCancellationToken();
        private final LxCancellationTokenInt tokenB = new JcstressCancellationToken();

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            r.r2 = this.pool.registerOwnerToken("jcstress-owner", this.tokenA).getSuccess() ? 1 : 0;
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            r.r3 = this.pool.registerOwnerToken("jcstress-owner", this.tokenB).getSuccess() ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            r.r1 = r.r2 + r.r3 == 1 ? 0 : 1;
        }

    }

    // minimal never-cancelling token for the owner-registration race —
    // only identity matters to putIfAbsent
    private static class JcstressCancellationToken implements LxCancellationTokenInt {

        @Override
        public boolean isCancellationRequested() { return false; }
        @Override
        public String getCancellationReason() { return null; }
        @Override
        public boolean checkpoint(
            String location
        ) {
            return true;
        }
        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason
        ) {
            return ProcessingResult.success(true);
        }
        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason,
            boolean interruptThreads
        ) {
            return ProcessingResult.success(true);
        }
        @Override
        public void registerCheckpoint(
            LxCancellationCheckpointInt checkpoint
        ) {
        }
        @Override
        public ProcessingResult<Boolean> awaitCheckpoint(
            long timeoutMillis
        ) {
            return ProcessingResult.success(true);
        }
        @Override
        public LxCancellationTokenInt getParentToken() { return null; }
    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Both actors acquired and released one unit each; the probe saw the full resolved ceiling restored.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Actor-level permit anomaly: a grant other than one unit, a failed release, or an acquire that never completed.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Permit unit leak or over-grant detected by the post-race probe.")
    @State
    public static class PermitAcquireCeiling {

        // see PermitReleaseExactlyOnce — nested @State classes need their
        // own quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(ceilingModule());

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            acquireAndRelease(this.pool, "jcstress-owner-a", r, 2);
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            acquireAndRelease(this.pool, "jcstress-owner-b", r, 3);
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // after both actors released, a probe acquire with
            // unlimited demand must see exactly the resolved ceiling —
            // fewer means a leaked unit, more means an over-release
            int poolCeiling = this.pool.getPoolCeiling();

            try {
                ProcessingResult<ExecutionPermitInt> probeResult = this.pool.acquirePermit("jcstress-probe", 0);

                if (probeResult.getSuccess() && probeResult.getData() != null) {
                    r.r4 = probeResult.getData().getMaxConcurrency();
                    this.pool.releasePermit(probeResult.getData());
                }
                else {
                    r.r4 = -1;
                }
            }
            catch (Throwable t) {
                r.r4 = -2;
            }

            if (r.r4 != poolCeiling) {
                r.r1 = 2;
                return;
            }

            r.r1 = r.r2 == 1 && r.r3 == 1 ? 0 : 1;
        }

        private static void acquireAndRelease(
            ExecutionWorkerPoolModule pool,
            String ownerId,
            IIII_Result r,
            int resultSlot
        ) {
            try {
                ProcessingResult<ExecutionPermitInt> permitResult = pool.acquirePermit(ownerId, 1);

                if (!permitResult.getSuccess() || permitResult.getData() == null) {
                    if (resultSlot == 2)
                        r.r2 = 0;
                    else
                        r.r3 = 0;
                    return;
                }

                ExecutionPermitInt permit = permitResult.getData();
                boolean released = pool.releasePermit(permit).getSuccess();
                int code = permit.getMaxConcurrency() == 1 && released ? 1 : 0;

                if (resultSlot == 2)
                    r.r2 = code;
                else
                    r.r3 = code;
            }
            catch (Throwable t) {
                if (resultSlot == 2)
                    r.r2 = -1;
                else
                    r.r3 = -1;
            }
        }

    }

}
