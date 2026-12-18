package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// per-workload/task scope registry (sections/08 §1.3) — the engine calls
// beginScope(scopeId, threadId) / endScope(scopeId) around one unit of
// work; the registry brackets the worker thread's cumulative
// ThreadMXBean.getThreadAllocatedBytes counter (via the
// MemoryAllocationProbeInt seam) and reports the delta as APPROXIMATE
// task allocation. This is allocation, not live-heap retention — GC
// moves objects and the counters are cumulative per thread, so scoped
// usage is advisory only (documented JVM limit, §1.3). ScopeSamples are
// kept per scopeId across repeated begin/end cycles (cumulative bytes,
// sample count, last-sample timestamp); the registry also tracks the
// peak number of concurrently open scopes. Retention is cumulative by
// default: scopeIds accumulate for the process lifetime unless the
// owner explicitly bounds it — the registry exposes removeScope /
// clearScopes (F37) and PRODUCTION CALLERS MUST invoke them once a
// scope's attribution is no longer needed, otherwise the map grows
// without bound. beginScope still has no production caller today (only
// the LxMemoryManagementInt contract surface, the MemoryManagerModule
// passthroughs and tests reach it; PerfMetricsSeriesChurnTest documents
// the dormancy), so no auto-eviction was added — silently dropping
// ScopeSamples would change fetchScopeAllocatedBytes semantics for
// still-referenced scopes; that disposition stays deferred until a
// production beginScope caller appears. An OPEN scope cannot be removed
// (endScope first) so openScopeCount/peakConcurrentScopes stay
// consistent. ProcessingResults are always constructed OUTSIDE the
// registry lock (T-0002 lock-audit rule).
public final class MemoryScopeRegistry {

    // VARIABLES
    private final Object REGISTRY_LOCK;
    private final MemoryAllocationProbeInt ALLOCATION_PROBE;
    private final Map<String, ScopeSample> SCOPES;

    private int openScopeCount;
    private int peakConcurrentScopes;

    // CONSTRUCTORS
    public MemoryScopeRegistry(
        MemoryAllocationProbeInt allocationProbe
    ) {
        this.REGISTRY_LOCK = new Object();
        this.ALLOCATION_PROBE = allocationProbe;
        this.SCOPES = new LinkedHashMap<>();

        this.openScopeCount = 0;
        this.peakConcurrentScopes = 0;
    }

    // GETTERS & SETTERS
    public int fetchPeakConcurrentScopes() {
        synchronized (this.REGISTRY_LOCK) {
            return this.peakConcurrentScopes;
        }
    }

    // ScopeSample is registry-internal (not part of the Lx contract); the
    // module and same-package tests read it for attribution checks
    ScopeSample fetchScopeSample(
        String scopeId
    ) {
        synchronized (this.REGISTRY_LOCK) {
            return this.SCOPES.get(scopeId);
        }
    }

    // WRITE
    public ProcessingResult<Boolean> beginScope(
        String scopeId,
        long threadId
    ) {
        try {
            if (scopeId == null || scopeId.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeId] is null or empty.");

            // baseline read outside the lock would race a concurrent
            // endScope on the same thread; the counter read is a fast
            // MXBean call so it stays inside for a consistent bracket
            long baselineAllocatedBytes = -1L;
            boolean alreadyOpen = false;

            synchronized (this.REGISTRY_LOCK) {
                ScopeSample existingSample = this.SCOPES.get(scopeId);

                if (existingSample != null && existingSample.isOpen()) {
                    alreadyOpen = true;
                }
                else {
                    if (existingSample == null) {
                        existingSample = new ScopeSample(scopeId);
                        this.SCOPES.put(scopeId, existingSample);
                    }

                    if (this.ALLOCATION_PROBE != null)
                        baselineAllocatedBytes = this.ALLOCATION_PROBE.fetchAllocatedBytes(threadId);

                    existingSample.openScope(threadId, baselineAllocatedBytes);
                    this.openScopeCount++;

                    if (this.openScopeCount > this.peakConcurrentScopes)
                        this.peakConcurrentScopes = this.openScopeCount;
                }
            }

            if (alreadyOpen)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot begin the memory scope [" + scopeId + "] because it is already open.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory scope [" + scopeId + "] was begun on thread [" + threadId + "]; baseline allocated bytes [" + baselineAllocatedBytes + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while beginning the memory scope [" + scopeId + "].", e);
        }
    }

    public ProcessingResult<Boolean> endScope(
        String scopeId
    ) {
        try {
            if (scopeId == null || scopeId.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeId] is null or empty.");

            ScopeSample closedSample = null;
            String failureReason = null;

            synchronized (this.REGISTRY_LOCK) {
                ScopeSample scopeSample = this.SCOPES.get(scopeId);

                if (scopeSample == null || !scopeSample.isOpen()) {
                    failureReason = "unknown or already closed";
                }
                else {
                    long finalAllocatedBytes = -1L;

                    if (this.ALLOCATION_PROBE != null)
                        finalAllocatedBytes = this.ALLOCATION_PROBE.fetchAllocatedBytes(scopeSample.getThreadId());

                    scopeSample.closeScope(finalAllocatedBytes);
                    this.openScopeCount--;
                    closedSample = scopeSample;
                }
            }

            if (closedSample == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot end the memory scope [" + scopeId + "] because it is " + failureReason + ".");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory scope [" + scopeId + "] was ended; allocated delta bytes [" + closedSample.getAllocatedDeltaBytes() + "], cumulative bytes [" + closedSample.getCumulativeAllocatedBytes() + "] over [" + closedSample.getSampleCount() + "] sample(s).", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ending the memory scope [" + scopeId + "].", e);
        }
    }

    // DROP — explicit retention bound (F37). Removes one CLOSED
    // scope's accumulated ScopeSample; unknown scopeIds and still-OPEN
    // scopes are errors (an open scope must be ended first so
    // openScopeCount/peakConcurrentScopes cannot be corrupted). After
    // removal fetchScopeAllocatedBytes reports "no scope sample" and
    // isScopeOpen reports false — identical to a never-seen scopeId
    public ProcessingResult<Boolean> removeScope(
        String scopeId
    ) {
        try {
            if (scopeId == null || scopeId.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeId] is null or empty.");

            boolean scopeWasRemoved = false;
            boolean scopeWasOpen = false;

            synchronized (this.REGISTRY_LOCK) {
                ScopeSample scopeSample = this.SCOPES.get(scopeId);

                if (scopeSample != null) {
                    if (scopeSample.isOpen())
                        scopeWasOpen = true;
                    else {
                        this.SCOPES.remove(scopeId);
                        scopeWasRemoved = true;
                    }
                }
            }

            if (scopeWasOpen)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot remove the memory scope [" + scopeId + "] because it is still open; end it first.");

            if (!scopeWasRemoved)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot remove the memory scope [" + scopeId + "] because no scope sample exists for it.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory scope [" + scopeId + "] was removed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing the memory scope [" + scopeId + "].", e);
        }
    }

    // DROP — bulk retention bound (F37). Removes every CLOSED
    // ScopeSample in one pass; still-OPEN scopes are kept (their
    // in-flight attribution must not be dropped mid-task) and counted
    // in the result message. Returns success even when nothing was
    // removed — clearing an already-empty registry is a no-op, not a
    // failure
    public ProcessingResult<Boolean> clearScopes() {
        try {
            int removedCount = 0;
            int openCount = 0;

            synchronized (this.REGISTRY_LOCK) {
                List<String> closedScopeIds = new ArrayList<>();

                for (Map.Entry<String, ScopeSample> entry : this.SCOPES.entrySet()) {
                    if (entry.getValue().isOpen())
                        openCount++;
                    else
                        closedScopeIds.add(entry.getKey());
                }

                for (int i = 0; i < closedScopeIds.size(); i++) {
                    this.SCOPES.remove(closedScopeIds.get(i));
                    removedCount++;
                }
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory scope registry was cleared; removed [" + removedCount + "] closed scope(s), kept [" + openCount + "] open scope(s).", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing the memory scopes.", e);
        }
    }

    // READ — temp-resource sweep consults this to tell "unreferenced"
    // (owner scope already closed) resources from live ones (§1.5)
    public boolean isScopeOpen(
        String scopeId
    ) {
        try {
            if (scopeId == null)
                return false;

            synchronized (this.REGISTRY_LOCK) {
                ScopeSample scopeSample = this.SCOPES.get(scopeId);
                return scopeSample != null && scopeSample.isOpen();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the memory scope [" + scopeId + "].", e);
            return false;
        }
    }

    // SCOPE SAMPLE — mutable per-scopeId accumulator; only the registry
    // mutates it, readers get the getters
    public static final class ScopeSample {

        // VARIABLES
        private final String scopeId;

        private long threadId;
        private boolean open;
        private long openStartAllocatedBytes;
        private long openStartNanos;
        private long allocatedDeltaBytes;
        private long cumulativeAllocatedBytes;
        private long sampleCount;
        private long lastSampleTimestampNanos;

        // CONSTRUCTORS
        private ScopeSample(
            String scopeId
        ) {
            this.scopeId = scopeId;

            this.threadId = -1L;
            this.open = false;
            this.openStartAllocatedBytes = -1L;
            this.openStartNanos = -1L;
            this.allocatedDeltaBytes = -1L;
            this.cumulativeAllocatedBytes = 0L;
            this.sampleCount = 0L;
            this.lastSampleTimestampNanos = -1L;
        }

        // GETTERS
        public String getScopeId() { return this.scopeId; }
        public long getThreadId() { return this.threadId; }
        public boolean isOpen() { return this.open; }
        public long getOpenStartAllocatedBytes() { return this.openStartAllocatedBytes; }
        public long getAllocatedDeltaBytes() { return this.allocatedDeltaBytes; }
        public long getCumulativeAllocatedBytes() { return this.cumulativeAllocatedBytes; }
        public long getSampleCount() { return this.sampleCount; }
        public long getLastSampleTimestampNanos() { return this.lastSampleTimestampNanos; }

        // TOOLS — called only under the registry lock
        private void openScope(
            long threadId,
            long startAllocatedBytes
        ) {
            this.threadId = threadId;
            this.open = true;
            this.openStartAllocatedBytes = startAllocatedBytes;
            this.openStartNanos = System.nanoTime();
        }

        private void closeScope(
            long finalAllocatedBytes
        ) {
            // -1 on either side means the allocation counters are
            // unavailable — the delta stays -1 and nothing accumulates
            if (this.openStartAllocatedBytes >= 0L && finalAllocatedBytes >= 0L) {
                this.allocatedDeltaBytes = finalAllocatedBytes - this.openStartAllocatedBytes;

                if (this.allocatedDeltaBytes > 0L)
                    this.cumulativeAllocatedBytes += this.allocatedDeltaBytes;
            }
            else
                this.allocatedDeltaBytes = -1L;

            this.sampleCount++;
            this.lastSampleTimestampNanos = System.nanoTime();
            this.open = false;
            this.openStartAllocatedBytes = -1L;
            this.openStartNanos = -1L;
        }
    }
}
