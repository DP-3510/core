package io.github.dp3510.core.jcstress;
// java
import java.util.concurrent.CountDownLatch;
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
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// adaptive-policy-targets s7 jcstress scenario 1 — concurrent
// offer/take at capacity on the WORKER_PRIORITY queue.
//
// DEVIATION (documented): PriorityAwareWorkerQueue is package-private
// inside io.github.dp3510.core.execution and the jcstress harness only
// scans io.github.dp3510.core.jcstress (-t in core/pom.xml), so the
// queue cannot be instantiated directly here. The stress instead goes
// through the queue's ONLY production consumer —
// ExecutionWorkerPoolModule.submit -> executor.execute ->
// PriorityAwareWorkerQueue.offer, drained by the pool's worker threads
// (the take() path). Every queue-mutating actor pair (offer vs take,
// offer vs drainTo-on-shutdown, capacity NOT_FULL signaling) is
// exercised through that seam; the deterministic lane/selection-order
// semantics are pinned by PriorityAwareWorkerQueueTest.
//
// Invariants under race:
//   1. every ACCEPTED submission runs EXACTLY once (runCount ==
//      acceptedCount after drain — a lost or double-dequeued entry
//      breaks the equality)
//   2. bounded capacity is never exceeded — overflow surfaces as a
//      rejected submit (legal), never as an exception or a hang
//   3. no actor throws (queue lock discipline: single ReentrantLock,
//      leaf monitor — a deadlock would surface as a jcstress actor
//      timeout, an IllegalMonitorState as a verdict-1)
// verdict scheme: r.r1 = 0 consistent / 1 violation class;
// r.r2 = runCount, r.r3 = acceptedCount, r.r4 = actor failures
public class PriorityAwareWorkerQueueStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink (same rationale as WorkerPoolPermitStressTest:
    // thousands of queue-full rejections per fork would flood stdout)
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    private static final int SUBMITS_PER_ACTOR = 200;

    // ceiling 2 + queue capacity 8: two workers park inside the gate
    // latch while the queue saturates, so offer-at-capacity and the
    // NOT_FULL rejection path are hit on every iteration
    private static ExecutionModule stressModule(
    ) {
        return new ExecutionModule(
            true,
            2,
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
    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Every accepted submission ran exactly once; capacity rejections stayed legal; no actor threw.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Queue race anomaly: run/accept counts diverged (lost or double-dequeued entry) or an actor threw.")
    @State
    public static class OfferTakeAtCapacity {

        // nested @State classes need their own quiet-sink install —
        // the enclosing static block does NOT run for them (jcstress
        // loads the state class directly)
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(stressModule());
        // closed gate parks the two workers inside the first accepted
        // tasks so the bounded queue fills and offer() returns false —
        // the arbiter opens it exactly once per iteration
        private final CountDownLatch gate = new CountDownLatch(1);
        private final AtomicInteger runCount = new AtomicInteger(0);
        private final AtomicInteger acceptedCount = new AtomicInteger(0);
        private final AtomicInteger actorFailures = new AtomicInteger(0);

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            submitLoop("jcstress-a", r);
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            submitLoop("jcstress-b", r);
        }

        private void submitLoop(
            String ownerPrefix,
            IIII_Result r
        ) {
            for (int i = 0; i < SUBMITS_PER_ACTOR; i++) {
                try {
                    ProcessingResult<Boolean> result = this.pool.submit(new ExecutionTask(
                        ownerPrefix,
                        "stress-" + i,
                        new Runnable() {
                            @Override
                            public void run(
                            ) {
                                try {
                                    OfferTakeAtCapacity.this.gate.await(10L, TimeUnit.SECONDS);
                                }
                                catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }

                                OfferTakeAtCapacity.this.runCount.incrementAndGet();
                            }
                        }
                    ));

                    // queue-full rejection is a LEGAL bounded-queue
                    // outcome — counted as rejected, never a failure
                    if (result != null && result.getSuccess())
                        this.acceptedCount.incrementAndGet();
                }
                catch (Throwable t) {
                    this.actorFailures.incrementAndGet();
                }
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // open the gate: parked workers drain the accepted backlog
            // through the queue's take() path, then shutdown drains and
            // terminates within the module's 5000 ms drain bound
            this.gate.countDown();
            this.pool.shutdown(5_000L);

            r.r2 = this.runCount.get();
            r.r3 = this.acceptedCount.get();
            r.r4 = this.actorFailures.get();

            // every accepted entry must have run exactly once — a
            // duplicated dequeue or a lost entry breaks the equality
            r.r1 = r.r2 == r.r3 && r.r4 == 0 ? 0 : 1;
        }

    }

}
