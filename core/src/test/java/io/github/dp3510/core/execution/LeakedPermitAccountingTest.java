package io.github.dp3510.core.execution;
// java
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// b-05 — leaked-permit accounting: semaphore units are released only
// when a worker's task.run() returns, so a permanently-blocked zombie
// holds its unit forever and silently reduces the pool ceiling.
// ExecutionWorkerPoolModule now tracks granted-not-yet-released units
// per owner; noteOwnerAbandoned (driven by forceFinalizeRun) moves the
// owner's still-held units into the leakedPermitUnits gauge, which
// self-heals as stragglers finally release — making the ceiling
// degradation both visible and recoverable-observable
public class LeakedPermitAccountingTest {

    private final java.util.List<ExecutionWorkerPoolModule> createdPools = new java.util.concurrent.CopyOnWriteArrayList<>();

    @AfterEach
    public void shutdownPools() {
        for (int i = 0; i < this.createdPools.size(); i++)
            this.createdPools.get(i).shutdown(500L);

        this.createdPools.clear();
    }

    // held -> abandoned -> leaked gauge rises; each zombie release drops
    // it back — the ceiling degradation is measurable AND self-healing
    @Test
    public void testAbandonedOwnerUnitsCountAsLeakedAndSelfHeal() {
        ExecutionWorkerPoolModule pool = newPool("leak-basic", moduleWithCeiling(2, false, 0L));

        ProcessingResult<ExecutionPermitInt> permitOne = pool.acquirePermit("owner-1", 1);
        ProcessingResult<ExecutionPermitInt> permitTwo = pool.acquirePermit("owner-2", 1);

        assertTrue(permitOne.getSuccess());
        assertTrue(permitTwo.getSuccess());
        assertEquals(0L, pool.getLeakedPermitUnits(), "live permits are not leaks before abandon");

        pool.noteOwnerAbandoned("owner-1");
        assertEquals(1L, pool.getLeakedPermitUnits());
        assertEquals(1, pool.getTrackedAbandonedOwnerCount());

        pool.noteOwnerAbandoned("owner-2");
        assertEquals(2L, pool.getLeakedPermitUnits());
        assertEquals(2, pool.getTrackedAbandonedOwnerCount());

        // idempotent re-mark must not double-count
        pool.noteOwnerAbandoned("owner-1");
        assertEquals(2L, pool.getLeakedPermitUnits());

        // zombie-1 finally releases — the gauge self-heals by exactly
        // the released units
        assertTrue(pool.releasePermit(permitOne.getData()).getSuccess());
        assertEquals(1L, pool.getLeakedPermitUnits());

        assertTrue(pool.releasePermit(permitTwo.getData()).getSuccess());
        assertEquals(0L, pool.getLeakedPermitUnits(), "every leaked unit released — gauge back to zero");
        assertEquals(2, pool.getTrackedAbandonedOwnerCount(),
            "the abandoned-owner marks stay (bounded registry), only the unit gauge drains");
    }

    // ceiling degradation made visible: with ceiling 1 and the only
    // permit held by an abandoned owner, a second owner's bounded wait
    // must time out; releasing the zombie permit restores availability
    @Test
    public void testLeakedPermitReducesEffectiveCeiling() {
        ExecutionWorkerPoolModule pool = newPool("leak-ceiling", moduleWithCeiling(1, true, 200L));

        ProcessingResult<ExecutionPermitInt> zombiePermit = pool.acquirePermit("zombie-owner", 1);
        assertTrue(zombiePermit.getSuccess());

        pool.noteOwnerAbandoned("zombie-owner");
        assertEquals(1L, pool.getLeakedPermitUnits());

        // the pool ceiling is 1 and the zombie still holds its unit —
        // a new acquirer cannot get a permit within the bounded wait
        ProcessingResult<ExecutionPermitInt> blocked = pool.acquirePermit("new-owner", 1);
        assertFalse(blocked.getSuccess(), "the leaked unit must keep the effective ceiling reduced");

        // the zombie finally releases — the same acquisition now succeeds
        assertTrue(pool.releasePermit(zombiePermit.getData()).getSuccess());
        assertEquals(0L, pool.getLeakedPermitUnits());

        ProcessingResult<ExecutionPermitInt> recovered = pool.acquirePermit("new-owner", 1);
        assertTrue(recovered.getSuccess(), "releasing the leaked unit must restore the ceiling");
        assertTrue(pool.releasePermit(recovered.getData()).getSuccess());
    }

    // multi-unit permits: a permit granted with N units leaks N units
    // and releases N units
    @Test
    public void testMultiUnitPermitLeakAccounting() {
        ExecutionWorkerPoolModule pool = newPool("leak-units", moduleWithCeiling(4, false, 0L));

        ProcessingResult<ExecutionPermitInt> permit = pool.acquirePermit("bulk-owner", 3);
        assertTrue(permit.getSuccess());
        assertEquals(3, permit.getData().getMaxConcurrency());

        pool.noteOwnerAbandoned("bulk-owner");
        assertEquals(3L, pool.getLeakedPermitUnits());

        assertTrue(pool.releasePermit(permit.getData()).getSuccess());
        assertEquals(0L, pool.getLeakedPermitUnits());
    }

    // concurrency: abandon marking racing permit acquire/release must
    // never lose or double-count units — final state is always consistent
    @Test
    public void testConcurrentAbandonAndPermitChurn() throws Exception {
        ExecutionWorkerPoolModule pool = newPool("leak-race", moduleWithCeiling(2, false, 0L));

        int workers = 4;
        int iterations = 60;
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger(0);

        try {
            for (int w = 0; w < workers; w++) {
                final int workerIndex = w;
                executor.submit(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startLatch.await();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }

                        for (int i = 0; i < iterations; i++) {
                            ProcessingResult<ExecutionPermitInt> acquired = pool.acquirePermit("race-owner-" + workerIndex, 1);

                            if (acquired.getSuccess()) {
                                try {
                                    Thread.sleep(0L, 50000);
                                }
                                catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }

                                if (!pool.releasePermit(acquired.getData()).getSuccess())
                                    failures.incrementAndGet();
                            }
                        }
                    }
                });
            }

            // abandon marks race the churn — owners are per-worker so each
            // mark lands while that worker may hold 0..1 units
            executor.submit(new Runnable() {
                @Override
                public void run() {
                    try {
                        startLatch.await();
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    for (int i = 0; i < workers; i++)
                        pool.noteOwnerAbandoned("race-owner-" + i);
                }
            });

            startLatch.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(30L, TimeUnit.SECONDS), "permit churn did not finish");
        }
        finally {
            executor.shutdownNow();
        }

        assertEquals(0, failures.get(), "no permit release may fail");

        // every permit was released inside the loop — after the churn
        // drains, no held units may remain for any owner, so the leaked
        // gauge must be back at zero regardless of interleaving
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
        while (pool.getLeakedPermitUnits() != 0L && System.nanoTime() < deadline)
            Thread.sleep(10L);

        assertEquals(0L, pool.getLeakedPermitUnits(),
            "all permits released — the leaked gauge must drain to zero under any interleaving");
    }

    // HELPERS
    private ExecutionWorkerPoolModule newPool(
        String poolId,
        ExecutionModule module
    ) {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(poolId, module);
        this.createdPools.add(pool);
        return pool;
    }

    private static ExecutionModule moduleWithCeiling(
        int maxConcurrency,
        boolean permitWaitEnabled,
        long permitWaitMillis
    ) {
        return new ExecutionModule(
            true,
            maxConcurrency,
            8,
            4,
            -1L,
            64,
            5000L,
            0,
            true,
            0L,
            250L,
            true,
            60000L,
            permitWaitEnabled,
            permitWaitMillis
        );
    }
}
