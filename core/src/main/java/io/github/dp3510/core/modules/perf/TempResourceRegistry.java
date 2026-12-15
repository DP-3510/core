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

// temp-resource registry (sections/08 §1.5) — consumers (execution engine
// tasks, loaders) register estimated temp resources (buffers, temp files,
// decoded frames) with a releasable Runnable; the registry tracks
// ESTIMATES ONLY and never frees memory itself — actual freeing is the
// owner's action, invoked outside the registry lock. sweep(scopeId)
// releases every resource owned by that scope; sweep(null) releases
// expired entries plus entries whose owner scope is no longer open
// ("unreferenced", §1.5) — resources with a null ownerScopeId or a still
// open owner survive a global sweep unless their optional expiresAtNanos
// TTL elapsed (-1 = no expiry; the Lx contract carries no TTL so module
// registrations always use -1). Releaser failures are logged per entry
// and never abort the sweep. ProcessingResults are constructed OUTSIDE
// the registry lock (T-0002 lock-audit rule).
public final class TempResourceRegistry {

    // VARIABLES
    private static final long NO_EXPIRY_NANOS = -1L;

    private final Object REGISTRY_LOCK;
    private final MemoryScopeRegistry SCOPE_REGISTRY;
    private final Map<String, TempResourceEntry> RESOURCES;

    private long totalEstimatedBytes;

    // CONSTRUCTORS
    public TempResourceRegistry() {
        this(null);
    }

    public TempResourceRegistry(
        MemoryScopeRegistry scopeRegistry
    ) {
        this.REGISTRY_LOCK = new Object();
        this.SCOPE_REGISTRY = scopeRegistry;
        this.RESOURCES = new LinkedHashMap<>();

        this.totalEstimatedBytes = 0L;
    }

    // GETTERS & SETTERS
    public long fetchRegisteredResourceCount() {
        synchronized (this.REGISTRY_LOCK) {
            return this.RESOURCES.size();
        }
    }

    public long fetchTotalEstimatedBytes() {
        synchronized (this.REGISTRY_LOCK) {
            return this.totalEstimatedBytes;
        }
    }

    // WRITE
    public ProcessingResult<Boolean> registerTempResource(
        String resourceId,
        String ownerScopeId,
        long estimatedBytes,
        Runnable releasableAction
    ) {
        return registerTempResource(resourceId, ownerScopeId, estimatedBytes, releasableAction, NO_EXPIRY_NANOS);
    }

    public ProcessingResult<Boolean> registerTempResource(
        String resourceId,
        String ownerScopeId,
        long estimatedBytes,
        Runnable releasableAction,
        long expiresAtNanos
    ) {
        try {
            if (resourceId == null || resourceId.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [resourceId] is null or empty.");

            if (releasableAction == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [releasableAction] is null for the temp resource [" + resourceId + "].");

            long clampedEstimatedBytes = estimatedBytes < 0L ? 0L : estimatedBytes;
            boolean duplicate = false;

            synchronized (this.REGISTRY_LOCK) {
                if (this.RESOURCES.containsKey(resourceId)) {
                    duplicate = true;
                }
                else {
                    this.RESOURCES.put(resourceId, new TempResourceEntry(
                        resourceId,
                        ownerScopeId,
                        clampedEstimatedBytes,
                        releasableAction,
                        expiresAtNanos,
                        System.nanoTime()
                    ));
                    this.totalEstimatedBytes += clampedEstimatedBytes;
                }
            }

            if (duplicate)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register the temp resource [" + resourceId + "] because the id is already registered.");

            return ProcessingResult.success(LogStatus.INFO, "The temp resource [" + resourceId + "] was registered for scope [" + ownerScopeId + "] with estimated bytes [" + clampedEstimatedBytes + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the temp resource [" + resourceId + "].", e);
        }
    }

    public ProcessingResult<Boolean> releaseTempResource(
        String resourceId
    ) {
        try {
            if (resourceId == null || resourceId.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [resourceId] is null or empty.");

            TempResourceEntry releasedEntry = null;

            synchronized (this.REGISTRY_LOCK) {
                releasedEntry = this.RESOURCES.remove(resourceId);

                if (releasedEntry != null)
                    this.totalEstimatedBytes -= releasedEntry.getEstimatedBytes();
            }

            if (releasedEntry == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release the temp resource [" + resourceId + "] because it is not registered.");

            // the releaser runs outside the lock; a throwing releaser is
            // reported but the entry stays released
            try {
                releasedEntry.getReleasableAction().run();
            }
            catch (Exception releaserException) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "The temp resource [" + resourceId + "] was unregistered but its releasable action failed.", releaserException);
            }

            return ProcessingResult.success(LogStatus.INFO, "The temp resource [" + resourceId + "] was released.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing the temp resource [" + resourceId + "].", e);
        }
    }

    // SWEEP — scopeId != null releases every resource owned by that scope;
    // scopeId == null releases expired entries and entries whose owner
    // scope is closed (unreferenced, §1.5). Returns the released count.
    public ProcessingResult<Integer> sweepTempResources(
        String scopeId
    ) {
        try {
            List<TempResourceEntry> releasedEntries = new ArrayList<>();
            long releasedEstimatedBytes = 0L;
            int releaserFailures = 0;

            synchronized (this.REGISTRY_LOCK) {
                long nowNanos = System.nanoTime();
                List<String> matchedIds = new ArrayList<>();

                for (Map.Entry<String, TempResourceEntry> resourceEntry : this.RESOURCES.entrySet()) {
                    TempResourceEntry tempResource = resourceEntry.getValue();

                    if (!isSweepCandidate(tempResource, scopeId, nowNanos))
                        continue;

                    matchedIds.add(tempResource.getResourceId());
                }

                for (int i = 0; i < matchedIds.size(); i++) {
                    TempResourceEntry tempResource = this.RESOURCES.remove(matchedIds.get(i));

                    if (tempResource == null)
                        continue;

                    releasedEntries.add(tempResource);
                    releasedEstimatedBytes += tempResource.getEstimatedBytes();
                    this.totalEstimatedBytes -= tempResource.getEstimatedBytes();
                }
            }

            // releasers run outside the lock; per-entry failures are
            // counted and logged, never abort the sweep
            for (int i = 0; i < releasedEntries.size(); i++) {
                TempResourceEntry tempResource = releasedEntries.get(i);

                try {
                    tempResource.getReleasableAction().run();
                }
                catch (Exception releaserException) {
                    releaserFailures++;
                    ProcessingResult.error(LogStatus.EXCEPTION, "The releasable action of the temp resource [" + tempResource.getResourceId() + "] failed during the sweep.", releaserException);
                }
            }

            String scopeDescription = scopeId == null ? "all unreferenced/expired" : "scope [" + scopeId + "]";

            return ProcessingResult.success(LogStatus.INFO, "The temp-resource sweep of " + scopeDescription + " released [" + releasedEntries.size() + "] resource(s), [" + releasedEstimatedBytes + "] estimated bytes; releaser failures [" + releaserFailures + "].", Integer.valueOf(releasedEntries.size()));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the temp resources.", e);
        }
    }

    // TOOLS — called under REGISTRY_LOCK; owner-scope openness is checked
    // through the scope registry's own lock (acquisition order is always
    // temp → scope, never the reverse, so no deadlock cycle exists). No
    // ProcessingResult is constructed here — exceptions unwind the lock
    // and are reported by the caller (T-0002 lock-audit rule)
    private boolean isSweepCandidate(
        TempResourceEntry tempResource,
        String scopeId,
        long nowNanos
    ) {
        if (scopeId != null)
            return scopeId.equals(tempResource.getOwnerScopeId());

        // global sweep: expired entries always; owner-scoped entries
        // only when their scope already closed; unowned entries need
        // an explicit release or expiry
        if (tempResource.getExpiresAtNanos() >= 0L && nowNanos >= tempResource.getExpiresAtNanos())
            return true;

        String ownerScopeId = tempResource.getOwnerScopeId();

        if (ownerScopeId == null)
            return false;

        if (this.SCOPE_REGISTRY == null)
            return false;

        return !this.SCOPE_REGISTRY.isScopeOpen(ownerScopeId);
    }

    // TEMP RESOURCE ENTRY — registry-internal record; the releasable
    // action is invoked by sweeps/releases, never by the registry itself
    private static final class TempResourceEntry {

        // VARIABLES
        private final String resourceId;
        private final String ownerScopeId;
        private final long estimatedBytes;
        private final Runnable releasableAction;
        private final long expiresAtNanos;
        private final long registeredAtNanos;

        // CONSTRUCTORS
        private TempResourceEntry(
            String resourceId,
            String ownerScopeId,
            long estimatedBytes,
            Runnable releasableAction,
            long expiresAtNanos,
            long registeredAtNanos
        ) {
            this.resourceId = resourceId;
            this.ownerScopeId = ownerScopeId;
            this.estimatedBytes = estimatedBytes;
            this.releasableAction = releasableAction;
            this.expiresAtNanos = expiresAtNanos;
            this.registeredAtNanos = registeredAtNanos;
        }

        // GETTERS
        private String getResourceId() { return this.resourceId; }
        private String getOwnerScopeId() { return this.ownerScopeId; }
        private long getEstimatedBytes() { return this.estimatedBytes; }
        private Runnable getReleasableAction() { return this.releasableAction; }
        private long getExpiresAtNanos() { return this.expiresAtNanos; }
        private long getRegisteredAtNanos() { return this.registeredAtNanos; }
    }
}
