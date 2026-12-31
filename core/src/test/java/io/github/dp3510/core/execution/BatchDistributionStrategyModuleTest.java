package io.github.dp3510.core.execution;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.variables.modules.ExecutionModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.spi.BatchDistributorInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class BatchDistributionStrategyModuleTest {

    @Test
    public void testBatchQueueIsBoundedAndOfferTimesOutWhenWorkersDoNotDrain() {
        BatchDistributionStrategyModule strategy = new BatchDistributionStrategyModule(null);
        BatchDistributorInt distributor = strategy.createBatchDistributor(2, 100L);
        assertNotNull(distributor);

        // capacity 2: the first two offers succeed instantly
        assertTrue(distributor.offerBatch("batch-1").getSuccess());
        assertTrue(distributor.offerBatch("batch-2").getSuccess());

        // the queue is full and no worker drains: the third offer must
        // fail fast on the declared timeout instead of growing the backlog
        long offerStartNanos = System.nanoTime();
        ProcessingResult<Boolean> overflowOffer = distributor.offerBatch("batch-3");
        long offerElapsedMillis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - offerStartNanos);

        assertFalse(overflowOffer.getSuccess());
        assertTrue(offerElapsedMillis >= 50, "Offer should have waited for the configured timeout; took [" + offerElapsedMillis + "] ms.");
        assertTrue(offerElapsedMillis < 5000, "Offer must fail fast on timeout, not block forever; took [" + offerElapsedMillis + "] ms.");

        // draining frees space and the producer can offer again
        assertTrue(distributor.takeBatch(1000L).getSuccess());
        assertTrue(distributor.offerBatch("batch-3").getSuccess());

        distributor.finish();
    }

    @Test
    public void testFinishedDistributorStillRejectsOffersAndReportsDrained() {
        BatchDistributionStrategyModule strategy = new BatchDistributionStrategyModule(null);
        BatchDistributorInt distributor = strategy.createBatchDistributor(4, 50L);
        assertNotNull(distributor);

        assertTrue(distributor.offerBatch("batch-1").getSuccess());
        assertTrue(distributor.finish().getSuccess());

        assertFalse(distributor.offerBatch("batch-2").getSuccess());

        // the queued batch is still delivered after finish, then the
        // terminal drained error is reported
        assertTrue(distributor.takeBatch(1000L).getSuccess());
        assertFalse(distributor.takeBatch(100L).getSuccess());
    }

    // the public no-arg factory resolves the bounds from the registered
    // ExecutionModule (formalized knobs), not a live var read — a custom
    // module must shrink the distributor queue and timeout accordingly
    @Test
    public void testNoArgFactoryHonorsExecutionModuleBatchBounds() {
        ExecutionModule originalModule = ModuleManager.getExecutionModule();

        try {
            Map<String, String> var = new HashMap<>();
            var.put("EXECUTION_MODULE_BATCH_QUEUE_CAPACITY", "1");
            var.put("EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS", "50");

            ProcessingResult<ExecutionModule> buildResult =
                new ExecutionModuleBuilder(VariablesModule.of(var)).build();
            assertTrue(buildResult.getSuccess());
            ModuleManager.setExecutionModule(buildResult.getData());

            BatchDistributionStrategyModule strategy = new BatchDistributionStrategyModule(null);
            BatchDistributorInt distributor = strategy.createBatchDistributor();
            assertNotNull(distributor);

            assertTrue(distributor.offerBatch("batch-1").getSuccess());

            // capacity 1 is already full: the second offer must fail on
            // the module-configured 50 ms timeout
            long offerStartNanos = System.nanoTime();
            ProcessingResult<Boolean> overflowOffer = distributor.offerBatch("batch-2");
            long offerElapsedMillis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - offerStartNanos);

            assertFalse(overflowOffer.getSuccess());
            assertTrue(offerElapsedMillis < 5000, "Offer must fail fast on the module-configured timeout; took [" + offerElapsedMillis + "] ms.");

            distributor.finish();
        }
        finally {
            ModuleManager.setExecutionModule(
                originalModule != null ? originalModule : new ExecutionModule());
        }
    }
}
