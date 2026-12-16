package io.github.dp3510.core.fault.modules;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
// own
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mat-09a fault-injection harness — LxMemoryManagementInt fake for
// module-boundary tests (mat-09e memory-pressure legs, perf consumers).
// Returns canned MemorySample/MemoryPressureState, records scope and
// cleanup calls, and supports a throwable fault injected at every
// method entry (unchecked throwables only — RuntimeException/Error;
// use FaultPolicy.asRuntimeException/asError).
public final class FakeMemoryManagement implements LxMemoryManagementInt {

    // VARIABLES
    private volatile MemorySample SAMPLE;
    private volatile MemoryPressureState PRESSURE_STATE;
    private volatile boolean ACTIVE;
    private volatile boolean EXPLICIT_GC_DISABLED;
    private volatile Throwable FAILURE;

    private final List<String> OPENED_SCOPES;
    private final List<String> CLOSED_SCOPES;
    private final List<CleanupPoint> CLEANUP_POINTS;
    private final List<String> TEMP_RESOURCES;

    // CONSTRUCTORS
    public FakeMemoryManagement(

    ) {
        this(null, MemoryPressureState.NORMAL);
    }

    public FakeMemoryManagement(
        MemorySample sample,
        MemoryPressureState pressureState
    ) {
        this.SAMPLE = sample;
        this.PRESSURE_STATE = pressureState;
        this.ACTIVE = true;
        this.OPENED_SCOPES = new CopyOnWriteArrayList<>();
        this.CLOSED_SCOPES = new CopyOnWriteArrayList<>();
        this.CLEANUP_POINTS = new CopyOnWriteArrayList<>();
        this.TEMP_RESOURCES = new CopyOnWriteArrayList<>();
    }

    // CONFIGURATION
    public void setSample(
        MemorySample sample
    ) {
        this.SAMPLE = sample;
    }

    public void setPressureState(
        MemoryPressureState pressureState
    ) {
        this.PRESSURE_STATE = pressureState;
    }

    public void setActive(
        boolean active
    ) {
        this.ACTIVE = active;
    }

    public void setExplicitGcDisabled(
        boolean explicitGcDisabled
    ) {
        this.EXPLICIT_GC_DISABLED = explicitGcDisabled;
    }

    public void setFailure(
        Throwable failure
    ) {
        if (failure != null
            && !(failure instanceof RuntimeException)
            && !(failure instanceof Error))
            throw new IllegalArgumentException("setFailure requires an unchecked throwable, got [" + failure.getClass().getName() + "].");

        this.FAILURE = failure;
    }

    // RECORDING
    public List<String> getOpenedScopes() {
        return this.OPENED_SCOPES;
    }

    public List<String> getClosedScopes() {
        return this.CLOSED_SCOPES;
    }

    public List<CleanupPoint> getCleanupPoints() {
        return this.CLEANUP_POINTS;
    }

    public List<String> getTempResources() {
        return this.TEMP_RESOURCES;
    }

    // LxMemoryManagementInt
    @Override
    public ProcessingResult<MemoryPressureState> fetchPressureState() {
        checkFailure();

        if (!this.ACTIVE)
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "fake memory management is inactive.");

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake pressure state.", this.PRESSURE_STATE);
    }

    @Override
    public ProcessingResult<MemorySample> fetchLatestSample() {
        checkFailure();

        if (this.SAMPLE == null)
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "fake memory management has no sample.");

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake latest sample.", this.SAMPLE);
    }

    @Override
    public boolean isExplicitGcDisabled() {
        checkFailure();
        return this.EXPLICIT_GC_DISABLED;
    }

    @Override
    public ProcessingResult<Boolean> beginScope(
        String scopeId,
        long threadId
    ) {
        checkFailure();
        this.OPENED_SCOPES.add(scopeId);
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake beginScope.", true);
    }

    @Override
    public ProcessingResult<Boolean> endScope(
        String scopeId
    ) {
        checkFailure();
        this.CLOSED_SCOPES.add(scopeId);
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake endScope.", true);
    }

    @Override
    public ProcessingResult<Boolean> requestCleanup(
        CleanupPoint cleanupPoint,
        String scopeId
    ) {
        checkFailure();
        this.CLEANUP_POINTS.add(cleanupPoint);
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake requestCleanup.", true);
    }

    @Override
    public ProcessingResult<Boolean> registerTempResource(
        String resourceId,
        String ownerScopeId,
        long estimatedBytes,
        Runnable releasableAction
    ) {
        checkFailure();
        this.TEMP_RESOURCES.add(resourceId);
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake registerTempResource.", true);
    }

    @Override
    public ProcessingResult<Boolean> releaseTempResource(
        String resourceId
    ) {
        checkFailure();
        this.TEMP_RESOURCES.remove(resourceId);
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake releaseTempResource.", true);
    }

    @Override
    public ProcessingResult<Boolean> sweepTempResources() {
        checkFailure();
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake sweepTempResources.", true);
    }

    @Override
    public ProcessingResult<Boolean> sweepTempResources(
        String scopeId
    ) {
        checkFailure();
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake sweepTempResources(scope).", true);
    }

    @Override
    public boolean isActive() {
        return this.ACTIVE;
    }

    // TOOLS
    private void checkFailure(

    ) {
        Throwable failure = this.FAILURE;
        if (failure != null)
            FaultPolicy.sneakyThrow(failure);
    }
}
