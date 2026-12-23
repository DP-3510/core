package io.github.dp3510.core.execution;
// java
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// own

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening b-07 — LeakedPermitStressTest
// (AbandonReleaseRace): the b-05 leaked-permit accounting races a
// zombie's late permit release (the finally path) against
// noteOwnerAbandoned + the gauge update. Both sides serialize on the
// pool's permitGate monitor, so the invariants under test are:
//   - LEAKED_PERMIT_UNITS / the held-units gauge NEVER go negative and
//     NEVER double-decrement (releasePermit's markReleased CAS admits
//     exactly one release per permit)
//   - the final gauge equals the truth: every released unit of an
//     abandoned owner decrements the gauge exactly once, so after all
//     zombies drain the gauge self-heals to 0
//   - a grant to an already-abandoned owner is leaked from birth
//     (counted inside permitGate) and self-heals on its release
// Instance-level on ExecutionWorkerPoolModule internals per the plan
// feasibility note — the pool is constructed directly (precedent:
// ExecutionWorkerPoolAndSchedulerTest fixtures). Orchestrated with
// CountDownLatch start gates and bounded joins — no sleeps.
@Tag("concurrency")
public class LeakedPermitStressTest {

    // VARIABLES
    private static final int RACE_ITERATIONS = 1500;
    private static final int PERMIT_UNITS = 3;
    private static final long JOIN_BOUND_SECONDS = 20L;

    private WorkerPoolInt pool;

    // LIFECYCLE
    @BeforeEach
    public void createPool() {
        // small explicit ceiling keeps the fixture deterministic on any
        // hardware; PERMIT_UNITS stays well under it
        ExecutionModule executionModule = new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            64,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),
            true,
            0L,
            250L,
            true,
            60000L,
            false,
            30000L,
            1024,
            30000L,
            1024
        );

        this.pool = new ExecutionWorkerPoolModule("leak-stress-pool", executionModule);
    }

    @AfterEach
    public void shutdownPool() {
        if (this.pool != null)
            this.pool.shutdown(2000L);
    }

    // TESTS
    @Test
    public void testAbandonReleaseRaceNeverCorruptsLeakedGauge() throws Exception {
        ExecutionWorkerPoolModule concretePool = (ExecutionWorkerPoolModule) this.pool;
        AtomicBoolean negativeObserved = new AtomicBoolean(false);
        AtomicInteger raceFailures = new AtomicInteger(0);

        // background sampler: the gauge is an AtomicLong with a zero
        // clamp, so a negative read would mean the clamp itself was
        // bypassed — poll it for the whole race window
        Thread sampler = new Thread(new Runnable() {
            @Override
            public void run() {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120L);

                while (System.nanoTime() < deadline && !Thread.currentThread().isInterrupted()) {
                    if (concretePool.getLeakedPermitUnits() < 0)
                        negativeObserved.set(true);
                }
            }
        });
        sampler.setDaemon(true);
        sampler.start();

        try {
            for (int i = 0; i < RACE_ITERATIONS; i++) {
                String ownerId = "leak-owner-" + i;

                ProcessingResult<ExecutionPermitInt> permitResult = this.pool.acquirePermit(ownerId, PERMIT_UNITS);
                assertTrue(permitResult.getSuccess(), "permit acquisition failed at iteration [" + i + "]: " + permitResult.getMessage());
                ExecutionPermitInt permit = permitResult.getData();
                assertNotNull(permit);

                CountDownLatch start = new CountDownLatch(1);
                CountDownLatch done = new CountDownLatch(2);

                final WorkerPoolInt poolRef = this.pool;
                final ExecutionWorkerPoolModule poolModule = concretePool;
                final String owner = ownerId;
                final ExecutionPermitInt heldPermit = permit;

                Thread abandoner = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();
                            poolModule.noteOwnerAbandoned(owner);
                        }
                        catch (Exception e) {
                            raceFailures.incrementAndGet();
                        }
                        finally {
                            done.countDown();
                        }
                    }
                });

                Thread releaser = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();
                            ProcessingResult<Boolean> release = poolRef.releasePermit(heldPermit);
                            if (release == null || !Boolean.TRUE.equals(release.getSuccess()))
                                raceFailures.incrementAndGet();
                        }
                        catch (Exception e) {
                            raceFailures.incrementAndGet();
                        }
                        finally {
                            done.countDown();
                        }
                    }
                });

                abandoner.start();
                releaser.start();
                start.countDown();

                assertTrue(done.await(JOIN_BOUND_SECONDS, TimeUnit.SECONDS),
                    "the abandon/release race did not terminate within the bound at iteration [" + i + "].");

                assertEquals(0, concretePool.getLeakedPermitUnits(),
                    "leaked-permit gauge must self-heal to 0 after the owner's only permit released at iteration [" + i + "].");
            }
        }
        finally {
            sampler.interrupt();
            sampler.join(5000L);
        }

        assertFalse(negativeObserved.get(), "the leaked-permit gauge went negative during the race.");
        assertEquals(0, raceFailures.get(), "a race participant reported a failure.");
        assertEquals(0, concretePool.getLeakedPermitUnits(), "the leaked-permit gauge must be 0 after every owner released.");
    }

    @Test
    public void testGrantToAlreadyAbandonedOwnerIsLeakedFromBirthAndSelfHeals() {
        ExecutionWorkerPoolModule concretePool = (ExecutionWorkerPoolModule) this.pool;
        String ownerId = "leak-pre-abandoned";

        // mark the owner abandoned BEFORE any permit exists — the
        // abandon-time snapshot sees zero held units
        concretePool.noteOwnerAbandoned(ownerId);
        assertEquals(0, concretePool.getLeakedPermitUnits());

        // a grant to an already-abandoned owner is leaked from birth:
        // the units are counted inside permitGate atomically with the
        // semaphore acquisition
        ProcessingResult<ExecutionPermitInt> permitResult = this.pool.acquirePermit(ownerId, PERMIT_UNITS);
        assertTrue(permitResult.getSuccess());
        ExecutionPermitInt permit = permitResult.getData();
        int grantedUnits = permit.getMaxConcurrency();
        assertTrue(grantedUnits > 0);

        assertEquals(grantedUnits, concretePool.getLeakedPermitUnits(),
            "units granted to an already-abandoned owner must count toward the leaked gauge from birth.");

        // the zombie's late release self-heals the gauge by exactly the
        // granted amount — never more, never less
        assertTrue(this.pool.releasePermit(permit).getSuccess());
        assertEquals(0, concretePool.getLeakedPermitUnits(),
            "the leaked gauge must decrement by exactly the released units.");
    }

    @Test
    public void testDoubleReleaseNeverDoubleDecrementsLeakedGauge() {
        ExecutionWorkerPoolModule concretePool = (ExecutionWorkerPoolModule) this.pool;
        String ownerId = "leak-double-release";

        concretePool.noteOwnerAbandoned(ownerId);

        ProcessingResult<ExecutionPermitInt> permitResult = this.pool.acquirePermit(ownerId, PERMIT_UNITS);
        assertTrue(permitResult.getSuccess());
        ExecutionPermitInt permit = permitResult.getData();
        int grantedUnits = permit.getMaxConcurrency();

        assertTrue(this.pool.releasePermit(permit).getSuccess());
        assertEquals(0, concretePool.getLeakedPermitUnits());

        // the second release is rejected by markReleased BEFORE any
        // bookkeeping — the gauge must not move
        ProcessingResult<Boolean> secondRelease = this.pool.releasePermit(permit);
        assertNotNull(secondRelease);
        assertFalse(Boolean.TRUE.equals(secondRelease.getSuccess()), "the duplicate release must be rejected.");
        assertEquals(0, concretePool.getLeakedPermitUnits(),
            "a rejected duplicate release must never decrement the leaked gauge.");
    }

}
