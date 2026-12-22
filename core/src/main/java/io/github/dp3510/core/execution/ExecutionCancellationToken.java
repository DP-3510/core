package io.github.dp3510.core.execution;
// java
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// cooperative cancellation token (sections/05 §5.4): volatile flag + reason,
// parent/child hierarchy resolved at check time (a token observes its own
// cancellation plus every ancestor's), checkpoint(location) as the pure
// hot-path boolean check, registered checkpoint hooks notified at each
// checkpoint call, blocking awaitCheckpoint variant for long ops, and
// interrupt escalation over the tracked-thread set. Engine-internal type:
// consumers see LxCancellationTokenInt; createChildToken/trackCurrentThread/
// untrackCurrentThread stay on this concrete class.
public class ExecutionCancellationToken implements LxCancellationTokenInt {

    // VARIABLES
    // bound on registered checkpoint hooks (audit M6): hooks run on every
    // checkpoint() call — the documented hot path — so an unbounded
    // append-only list would degrade every checkpoint to O(hooks) and
    // retain hooks for the token lifetime; registrations past the cap are
    // rejected loudly, and unregisterCheckpoint lets owners release hooks
    public static final int MAX_CHECKPOINT_HOOKS = 64;

    private final String tokenId;
    private final ExecutionCancellationToken parentToken;

    private final Object stateLock = new Object();
    private volatile boolean cancellationRequested;
    private volatile String cancellationReason;

    private volatile String lastCheckpointLocation;
    private final AtomicLong checkpointVersion;

    private final Set<Thread> trackedThreads;
    private final List<LxCancellationCheckpointInt> checkpoints;

    private final Object awaitLock = new Object();
    private volatile int awaitCheckpointCount;

    // CONSTRUCTORS
    public ExecutionCancellationToken(
        String tokenId,
        ExecutionCancellationToken parentToken
    ) {
        this.tokenId = tokenId;
        this.parentToken = parentToken;

        this.cancellationRequested = false;
        this.cancellationReason = null;

        this.lastCheckpointLocation = null;
        this.checkpointVersion = new AtomicLong(0L);

        this.trackedThreads = Collections.newSetFromMap(new ConcurrentHashMap<Thread, Boolean>());
        this.checkpoints = new CopyOnWriteArrayList<>();

        this.awaitCheckpointCount = 0;
    }

    // GETTERS & SETTERS
    public String getTokenId() { return this.tokenId; }

    public String getLastCheckpointLocation() { return this.lastCheckpointLocation; }

    public int getTrackedThreadCount() { return this.trackedThreads.size(); }

    // VALIDATORS
    private boolean validateChildTokenId(
        String childTokenId
    ) {
        try {
            if (childTokenId == null || childTokenId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Child token id is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating child token id.", e);
            return false;
        }
    }

    // LxCancellationTokenInt
    @Override
    public boolean isCancellationRequested() {
        ExecutionCancellationToken cursor = this;
        while (cursor != null) {
            if (cursor.cancellationRequested)
                return true;

            cursor = cursor.parentToken;
        }

        return false;
    }

    @Override
    public String getCancellationReason() {
        ExecutionCancellationToken cursor = this;
        while (cursor != null) {
            if (cursor.cancellationReason != null)
                return cursor.cancellationReason;

            cursor = cursor.parentToken;
        }

        return null;
    }

    @Override
    public boolean checkpoint(
        String location
    ) {
        try {
            // hot path: reference stores + volatile counter only — MUST NOT
            // allocate or log per call; safe for per-batch/per-cycle loops
            this.lastCheckpointLocation = location;
            this.checkpointVersion.incrementAndGet();

            if (this.awaitCheckpointCount > 0) {
                synchronized (this.awaitLock) {
                    this.awaitLock.notifyAll();
                }
            }

            for (int i = 0; i < this.checkpoints.size(); i++) {
                LxCancellationCheckpointInt checkpoint = this.checkpoints.get(i);
                try {
                    checkpoint.onCheckpoint(location);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Checkpoint hook failed at [" + location + "].", e);
                }
            }

            return !this.isCancellationRequested();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing cancellation checkpoint.", e);
            return false;
        }
    }

    @Override
    public ProcessingResult<Boolean> requestCancellation(
        String reason
    ) {
        // single-arg form escalates: interruptThreads=true per §5.4
        return this.requestCancellation(reason, true);
    }

    @Override
    public ProcessingResult<Boolean> requestCancellation(
        String reason,
        boolean interruptThreads
    ) {
        try {
            boolean wasAlreadyRequested;
            synchronized (this.stateLock) {
                wasAlreadyRequested = this.cancellationRequested;
                if (!wasAlreadyRequested) {
                    // reason is stored before the flag so volatile readers of
                    // the flag always observe a non-null reason
                    this.cancellationReason = reason;
                    this.cancellationRequested = true;
                }
            }

            // wake parked awaitCheckpoint callers outside the state lock
            synchronized (this.awaitLock) {
                this.awaitLock.notifyAll();
            }

            if (interruptThreads)
                this.interruptTrackedThreads();

            if (wasAlreadyRequested)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Cancellation was already requested for token [" + this.tokenId + "].", true);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Cancellation requested for token [" + this.tokenId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting cancellation.", e);
        }
    }

    @Override
    public void registerCheckpoint(
        LxCancellationCheckpointInt checkpoint
    ) {
        if (checkpoint == null) {
            ProcessingResult.error(LogStatus.ERROR, "Checkpoint hook is null.");
            return;
        }

        // bounded hook list (audit M6): hooks execute on every checkpoint()
        // hot-path call, so registrations past MAX_CHECKPOINT_HOOKS are
        // rejected instead of growing the per-checkpoint cost without
        // limit; the check-and-add runs under the list monitor so the cap
        // is a hard bound even under concurrent registration, and the
        // rejection ProcessingResult is built AFTER the monitor release
        // (T-0002 — result construction logs through OUTPUT_LOCK)
        boolean registrationRejected;
        synchronized (this.checkpoints) {
            registrationRejected = this.checkpoints.size() >= MAX_CHECKPOINT_HOOKS;

            if (!registrationRejected)
                this.checkpoints.add(checkpoint);
        }

        if (registrationRejected)
            ProcessingResult.error(LogStatus.WARNING, "Checkpoint hook registration rejected on token [" + this.tokenId + "]: the hook limit [" + MAX_CHECKPOINT_HOOKS + "] is reached; unregister a hook first.");
    }

    // INTERNAL — engine-side hook release; deliberately kept off the
    // consumer contract (LxCancellationTokenInt) like the track/untrack
    // helpers. Returns true when the hook was registered and removed
    public boolean unregisterCheckpoint(
        LxCancellationCheckpointInt checkpoint
    ) {
        if (checkpoint == null) {
            ProcessingResult.error(LogStatus.ERROR, "Checkpoint hook is null.");
            return false;
        }

        return this.checkpoints.remove(checkpoint);
    }

    @Override
    public ProcessingResult<Boolean> awaitCheckpoint(
        long timeoutMillis
    ) {
        try {
            // pinned result semantics (exe-01-review obs #2):
            //   success=true  + data=true  -> a checkpoint fired during the wait
            //   success=true  + data=false -> timeout elapsed, no checkpoint
            //   success=false (WARNING)    -> cancellation requested on this
            //                                 token or an ancestor, or the wait
            //                                 was interrupted (flag restored)
            // timeoutMillis <= 0 -> single non-parking check
            long deadlineNanos = timeoutMillis > 0
                ? System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
                : System.nanoTime();

            synchronized (this.awaitLock) {
                // capture the version BEFORE registering as a waiter so a
                // checkpoint racing the entry is still detected by the loop
                long observedVersion = this.checkpointVersion.get();
                this.awaitCheckpointCount++;
                try {
                    while (true) {
                        if (this.isCancellationRequested())
                            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Cancellation requested while awaiting checkpoint on token [" + this.tokenId + "].", false);

                        if (this.checkpointVersion.get() != observedVersion)
                            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Checkpoint observed while awaiting token [" + this.tokenId + "].", true);

                        long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
                        if (remainingMillis <= 0)
                            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Checkpoint await timed out on token [" + this.tokenId + "].", false);

                        this.awaitLock.wait(remainingMillis);
                    }
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Interrupted while awaiting checkpoint on token [" + this.tokenId + "].", false);
                }
                finally {
                    this.awaitCheckpointCount--;
                }
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while awaiting checkpoint.", e);
        }
    }

    @Override
    public LxCancellationTokenInt getParentToken() {
        return this.parentToken;
    }

    // INTERNAL — engine-only helpers, deliberately kept off the consumer
    // contract (LxCancellationTokenInt)
    public ProcessingResult<ExecutionCancellationToken> createChildToken(
        String childTokenId
    ) {
        try {
            if (!this.validateChildTokenId(childTokenId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            ExecutionCancellationToken childToken = new ExecutionCancellationToken(childTokenId, this);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Child cancellation token [" + childTokenId + "] was created.", childToken);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating child cancellation token.", e);
        }
    }

    // registers the calling thread on this token AND every ancestor so a
    // parent/global cancel with interruptThreads=true reaches descendant work;
    // callers MUST pair with untrackCurrentThread() in a finally block
    public void trackCurrentThread() {
        Thread currentThread = Thread.currentThread();
        ExecutionCancellationToken cursor = this;
        while (cursor != null) {
            cursor.trackedThreads.add(currentThread);
            cursor = cursor.parentToken;
        }
    }

    public void untrackCurrentThread() {
        Thread currentThread = Thread.currentThread();
        ExecutionCancellationToken cursor = this;
        while (cursor != null) {
            cursor.trackedThreads.remove(currentThread);
            cursor = cursor.parentToken;
        }
    }

    // TOOLS
    private void interruptTrackedThreads() {
        try {
            Thread[] threads = this.trackedThreads.toArray(new Thread[0]);
            for (int i = 0; i < threads.length; i++) {
                try {
                    threads[i].interrupt();
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting tracked thread.", e);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting tracked threads.", e);
        }
    }
}
