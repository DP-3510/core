package io.github.dp3510.core.execution;

// java
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.models.DataHandle;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// own

import static org.junit.jupiter.api.Assertions.*;

public class DataStrategyModulesTest {

    // FAKE SOURCE
    private static class FakeDataSource implements LxDataSourceInt {

        private final AtomicInteger loadCount = new AtomicInteger(0);
        private final AtomicInteger reloadCount = new AtomicInteger(0);
        private final AtomicInteger copyCount = new AtomicInteger(0);
        private final AtomicInteger validateCount = new AtomicInteger(0);
        private Object loadData;
        private boolean failLoad;
        private boolean validateOk = true;

        @Override
        public String getSourceId() {
            return "fake-source";
        }

        @Override
        public ProcessingResult<Object> load() {
            this.loadCount.incrementAndGet();

            if (this.failLoad)
                return ProcessingResult.error("Fake load failure.");

            if (this.loadData == null)
                this.loadData = new Object();

            return ProcessingResult.success(this.loadData);
        }

        @Override
        public ProcessingResult<Object> copyData(
            Object source
        ) {
            this.copyCount.incrementAndGet();
            return ProcessingResult.success(new Object());
        }

        @Override
        public ProcessingResult<Object> reload() {
            this.reloadCount.incrementAndGet();
            return ProcessingResult.success(new Object());
        }

        @Override
        public ProcessingResult<Boolean> validateSource(
            Object data
        ) {
            this.validateCount.incrementAndGet();
            return ProcessingResult.success(this.validateOk);
        }
    }

    // FAKE CONFIG
    private static class FakeDataConfiguration implements LxDataConfigurationInt {

        private DataStrategyType strategy;
        private LxDataSourceInt source;
        private boolean dataReusedAcrossTasks = true;

        FakeDataConfiguration(
            DataStrategyType strategy,
            LxDataSourceInt source
        ) {
            this.strategy = strategy;
            this.source = source;
        }

        @Override
        public DataStrategyType getDataStrategy() {
            return this.strategy;
        }

        @Override
        public String getSourceId() {
            return this.source != null ? this.source.getSourceId() : null;
        }

        @Override
        public LxDataSourceInt getSource() {
            return this.source;
        }

        @Override
        public boolean isReloadPerTask() {
            return false;
        }

        @Override
        public boolean isReloadPerCycle() {
            return false;
        }

        @Override
        public boolean isDataReusedAcrossTasks() {
            return this.dataReusedAcrossTasks;
        }

        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    // FAKE WORKLOAD CONTEXT
    private static class FakeWorkloadContext implements LxWorkloadContextInt {

        private final String workloadId;

        FakeWorkloadContext(
            String workloadId
        ) {
            this.workloadId = workloadId;
        }

        @Override
        public String getWorkloadId() {
            return this.workloadId;
        }

        @Override
        public LxCancellationTokenInt getCancellationToken() {
            return null;
        }

        @Override
        public LxCancellationTokenInt getWorkloadCancellationToken() {
            return null;
        }

        @Override
        public LxExecutionMetricsInt getMetrics() {
            return null;
        }

        @Override
        public LxProgressSessionInt getWorkloadProgress() {
            return null;
        }

        @Override
        public LxWorkloadConfigurationInt getConfiguration() {
            return null;
        }

        @Override
        public ProcessingResult<Boolean> requestWorkloadTermination(
            String reason
        ) {
            return ProcessingResult.success(true);
        }
    }

    // FAKE TASK CONTEXT
    private static class FakeExecutionContext extends FakeWorkloadContext implements LxExecutionContextInt {

        FakeExecutionContext(
            String workloadId
        ) {
            super(workloadId);
        }

        @Override
        public String getTaskId() {
            return "fake-task";
        }

        @Override
        public LxExecutionProfileInt getProfile() {
            return null;
        }

        @Override
        public LxProgressSessionInt getTaskProgress() {
            return null;
        }

        @Override
        public LxExecutionCycleInt getCurrentCycle() {
            return null;
        }

        @Override
        public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint() {
            return ProcessingResult.error("No checkpoint.");
        }

        @Override
        public ProcessingResult<Boolean> saveCheckpoint(
            LxExecutionCheckpointInt checkpoint
        ) {
            return ProcessingResult.success(true);
        }

        @Override
        public LxCancellationTokenInt getTaskCancellationToken() {
            return null;
        }
    }

    // SHARED READ ONLY
    @Test
    public void testSharedReadOnlyPreparesOnceAtWorkloadScope() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.SHARED_READ_ONLY, source);
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        SharedReadOnlyDataStrategyModule module = new SharedReadOnlyDataStrategyModule();

        assertEquals(DataStrategyType.SHARED_READ_ONLY, module.getType());

        ProcessingResult<LxDataHandleInt> handleResult = module.prepareSharedData(config, context);

        assertTrue(handleResult.getSuccess());
        assertEquals(1, source.loadCount.get());
        assertEquals(1, source.validateCount.get());

        LxDataHandleInt handle = handleResult.getData();

        assertEquals(1, handle.getPartitionCount());
        assertFalse(handle.isReloadRequired());

        ProcessingResult<Object> partitionResult = handle.fetchPartition(0);

        assertTrue(partitionResult.getSuccess());
        assertSame(source.loadData, partitionResult.getData());

        // out-of-range partition is an error, not an exception
        assertFalse(handle.fetchPartition(1).getSuccess());
        assertFalse(handle.fetchPartition(-1).getSuccess());
    }

    @Test
    public void testSharedReadOnlyRejectsTaskScope() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.SHARED_READ_ONLY, source);
        LxExecutionContextInt context = new FakeExecutionContext("wl-1");

        SharedReadOnlyDataStrategyModule module = new SharedReadOnlyDataStrategyModule();

        assertFalse(module.prepareTaskData(config, context).getSuccess());
        assertEquals(0, source.loadCount.get());
    }

    // SHARED MUTABLE
    @Test
    public void testSharedMutableFlagsHandleAndRejectsTaskScope() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.SHARED_MUTABLE, source);
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        SharedMutableDataStrategyModule module = new SharedMutableDataStrategyModule();

        assertEquals(DataStrategyType.SHARED_MUTABLE, module.getType());

        ProcessingResult<LxDataHandleInt> handleResult = module.prepareSharedData(config, context);

        assertTrue(handleResult.getSuccess());
        assertTrue(handleResult.getData() instanceof DataHandle);
        assertTrue(((DataHandle) handleResult.getData()).isMutable());

        LxExecutionContextInt taskContext = new FakeExecutionContext("wl-1");

        assertFalse(module.prepareTaskData(config, taskContext).getSuccess());
    }

    // COPY PER TASK
    @Test
    public void testCopyPerTaskCopiesPerTaskAndCachesBasePerWorkload() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.COPY_PER_TASK, source);
        CopyPerTaskDataStrategyModule module = new CopyPerTaskDataStrategyModule();
        LxExecutionContextInt taskContext = new FakeExecutionContext("wl-1");

        assertEquals(DataStrategyType.COPY_PER_TASK, module.getType());

        ProcessingResult<LxDataHandleInt> firstResult = module.prepareTaskData(config, taskContext);
        ProcessingResult<LxDataHandleInt> secondResult = module.prepareTaskData(config, taskContext);

        assertTrue(firstResult.getSuccess());
        assertTrue(secondResult.getSuccess());

        // base loaded once, copied once per task
        assertEquals(1, source.loadCount.get());
        assertEquals(2, source.copyCount.get());
        assertNotSame(firstResult.getData().fetchPartition(0).getData(), secondResult.getData().fetchPartition(0).getData());
        assertFalse(firstResult.getData().isReloadRequired());

        // releaseData evicts the cached base — next task loads again
        assertTrue(module.releaseData(firstResult.getData(), new FakeWorkloadContext("wl-1")).getSuccess());

        ProcessingResult<LxDataHandleInt> thirdResult = module.prepareTaskData(config, taskContext);

        assertTrue(thirdResult.getSuccess());
        assertEquals(2, source.loadCount.get());
        assertEquals(3, source.copyCount.get());
    }

    @Test
    public void testCopyPerTaskRejectsSharedScopeAndHonoursReuseFlag() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.COPY_PER_TASK, source);
        CopyPerTaskDataStrategyModule module = new CopyPerTaskDataStrategyModule();
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        assertFalse(module.prepareSharedData(config, context).getSuccess());

        // reuse disabled — every task loads its own base
        config.dataReusedAcrossTasks = false;
        LxExecutionContextInt taskContext = new FakeExecutionContext("wl-1");

        assertTrue(module.prepareTaskData(config, taskContext).getSuccess());
        assertTrue(module.prepareTaskData(config, taskContext).getSuccess());
        assertEquals(2, source.loadCount.get());
        assertEquals(2, source.copyCount.get());
    }

    // RELOAD PER TASK
    @Test
    public void testReloadPerTaskReloadsBeforeEachTask() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.RELOAD_PER_TASK, source);
        ReloadPerTaskDataStrategyModule module = new ReloadPerTaskDataStrategyModule();
        LxExecutionContextInt taskContext = new FakeExecutionContext("wl-1");

        assertEquals(DataStrategyType.RELOAD_PER_TASK, module.getType());

        ProcessingResult<LxDataHandleInt> firstResult = module.prepareTaskData(config, taskContext);
        ProcessingResult<LxDataHandleInt> secondResult = module.prepareTaskData(config, taskContext);

        assertTrue(firstResult.getSuccess());
        assertTrue(secondResult.getSuccess());

        // reload invoked before each task, load() never used
        assertEquals(2, source.reloadCount.get());
        assertEquals(0, source.loadCount.get());
        assertTrue(firstResult.getData().isReloadRequired());
        assertTrue(secondResult.getData().isReloadRequired());

        // releaseData succeeds on the no-op path (engine calls it on success AND failure)
        assertTrue(module.releaseData(firstResult.getData(), new FakeWorkloadContext("wl-1")).getSuccess());
    }

    @Test
    public void testReloadPerTaskRejectsSharedScope() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.RELOAD_PER_TASK, source);
        ReloadPerTaskDataStrategyModule module = new ReloadPerTaskDataStrategyModule();
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        assertFalse(module.prepareSharedData(config, context).getSuccess());
        assertEquals(0, source.reloadCount.get());
    }

    // GUARDS — wrong scope / strategy mismatch / missing source / failures
    @Test
    public void testStrategyMismatchAndNullStrategyAreErrors() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.RELOAD_PER_TASK, source);
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        // module type does not match the configured strategy — never silent fallback
        SharedReadOnlyDataStrategyModule module = new SharedReadOnlyDataStrategyModule();

        assertFalse(module.prepareSharedData(config, context).getSuccess());
        assertEquals(0, source.loadCount.get());

        // null strategy — unknown/unset is an error
        config.strategy = null;

        assertFalse(module.prepareSharedData(config, context).getSuccess());
    }

    @Test
    public void testMissingSourceIsError() {
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.SHARED_READ_ONLY, null);
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        SharedReadOnlyDataStrategyModule module = new SharedReadOnlyDataStrategyModule();

        assertFalse(module.prepareSharedData(config, context).getSuccess());
    }

    @Test
    public void testLoadAndValidateFailuresPropagateAsErrors() {
        FakeDataSource source = new FakeDataSource();
        source.failLoad = true;

        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.SHARED_READ_ONLY, source);
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        SharedReadOnlyDataStrategyModule module = new SharedReadOnlyDataStrategyModule();

        assertFalse(module.prepareSharedData(config, context).getSuccess());

        source.failLoad = false;
        source.validateOk = false;

        assertFalse(module.prepareSharedData(config, context).getSuccess());
    }

    @Test
    public void testNullArgsAreErrors() {
        FakeDataSource source = new FakeDataSource();
        FakeDataConfiguration config = new FakeDataConfiguration(DataStrategyType.SHARED_READ_ONLY, source);
        LxWorkloadContextInt context = new FakeWorkloadContext("wl-1");

        SharedReadOnlyDataStrategyModule module = new SharedReadOnlyDataStrategyModule();

        assertFalse(module.prepareSharedData(null, context).getSuccess());
        assertFalse(module.prepareSharedData(config, null).getSuccess());
    }
}
