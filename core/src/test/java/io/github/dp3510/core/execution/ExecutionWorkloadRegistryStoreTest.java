package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ur-18: store-level concurrency evidence for the ur-08a workload
// registry (review-ur-08a O4 test gap) — the migrated
// core-execution-workload-registry store's LOCKED-rejection propagation
// through registerWorkload/unregisterWorkload and the duplicate
// registration race resolved by the store's atomic putIfAbsent
//
// the ExecutionManagerModule is built with null run-time SPIs on
// purpose: the registration paths under test never dereference the
// worker pool, scheduler, cycle controller or resolver — they only
// touch the workload registry store, the shutdown flag and the
// active-runs sweep
@Tag("concurrency")
public class ExecutionWorkloadRegistryStoreTest {

    @Test
    public void testLockedStoreRejectsParallelRegisterAndUnregister() throws Exception {
        // review-ur-08a O4: with the consumer store LOCKED every
        // register/unregister must fail AND propagate the store's own
        // WARNING status through the dedicated rejection branches —
        // never misreported as a duplicate or a silent success, and the
        // still-ACTIVE workload entry must survive untouched
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        assertTrue(manager.registerWorkload(new FakeWorkload("ur18-wl-seed")).getSuccess());
        assertEquals(1, manager.getRegisteredWorkloadCount());

        assertTrue(manager.getRegistryStore().requestLock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, manager.getRegistryStore().getLockState());

        final int contenders = 8;
        final CountDownLatch start = new CountDownLatch(1);
        final List<ProcessingResult<?>> outcomes = new CopyOnWriteArrayList<>();
        final AtomicInteger unexpected = new AtomicInteger(0);

        Thread[] threads = new Thread[contenders];
        for (int t = 0; t < threads.length; t++) {
            final int index = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        ProcessingResult<?> outcome;
                        if (index % 2 == 0)
                            outcome = manager.registerWorkload(new FakeWorkload("ur18-wl-new-" + index));
                        else
                            outcome = manager.unregisterWorkload("ur18-wl-seed");

                        outcomes.add(outcome);

                        if (outcome.getSuccess() || outcome.getLogStatus() != LogStatus.WARNING)
                            unexpected.incrementAndGet();
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(contenders, outcomes.size(), "Every contender must have produced an outcome.");
        assertEquals(0, unexpected.get(), "Every call must fail with the store's WARNING rejection — no success, no ERROR/EXCEPTION.");

        int registerRejections = 0;
        int unregisterRejections = 0;
        for (int i = 0; i < outcomes.size(); i++) {
            ProcessingResult<?> outcome = outcomes.get(i);
            if (outcome.getMessage() != null && outcome.getMessage().contains("rejected the mutation"))
                registerRejections++;
            else if (outcome.getMessage() != null && outcome.getMessage().contains("rejected the removal"))
                unregisterRejections++;
        }

        assertEquals(contenders / 2, registerRejections, "Register rejections must come from the store-rejection branch.");
        assertEquals(contenders / 2, unregisterRejections, "Unregister rejections must come from the store-rejection branch.");

        // the LOCKED store kept the ACTIVE entry: nothing was registered,
        // nothing was removed, no partial state survived
        assertEquals(1, manager.getRegisteredWorkloadCount());
        assertTrue(manager.getRegistryStore().exists("ur18-wl-seed"));
    }

    @Test
    public void testConcurrentDuplicateRegistrationHasSingleWinner() throws Exception {
        // two threads register the SAME workload id through the public
        // path: the store's atomic register rejects the loser and the
        // module maps it to the "already registered" error — exactly one
        // success, exactly one ERROR failure, one stored entry
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        final CountDownLatch start = new CountDownLatch(1);
        final List<ProcessingResult<String>> outcomes = new CopyOnWriteArrayList<>();

        Thread[] threads = new Thread[2];
        for (int t = 0; t < threads.length; t++) {
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        outcomes.add(manager.registerWorkload(new FakeWorkload("ur18-wl-dup")));
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(2, outcomes.size());

        int successes = 0;
        int alreadyRegistered = 0;
        for (int i = 0; i < outcomes.size(); i++) {
            ProcessingResult<String> outcome = outcomes.get(i);
            if (outcome.getSuccess())
                successes++;
            else if (!outcome.getSuccess()
                && outcome.getLogStatus() == LogStatus.ERROR
                && outcome.getMessage() != null
                && outcome.getMessage().contains("already registered"))
                alreadyRegistered++;
        }

        assertEquals(1, successes, "Exactly one racer must win the registration.");
        assertEquals(1, alreadyRegistered, "The loser must be rejected as already registered.");
        assertEquals(1, manager.getRegisteredWorkloadCount());
        assertTrue(manager.getRegistryStore().exists("ur18-wl-dup"));
    }

    // INNER CLASSES
    // minimal LxWorkloadInt: registration only needs the id and a passing
    // validate(); fetchTasks is never invoked on these paths
    private static final class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;

        public FakeWorkload(
            String workloadId
        ) {
            this.workloadId = workloadId;
        }

        @Override
        public String getWorkloadId() {
            return this.workloadId;
        }

        @Override
        public String getWorkloadName() {
            return "Fake Workload " + this.workloadId;
        }

        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<LxTaskInt>());
        }

        @Override
        public LxWorkloadConfigurationInt getConfiguration() {
            return null;
        }

        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }

    }

}
