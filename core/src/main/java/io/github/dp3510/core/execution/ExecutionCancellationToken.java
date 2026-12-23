package io.github.dp3510.core.execution;
// java
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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

    // b-06 — cancellation-acknowledgement stamps: firstCancelObservedAtNanos
    // is the first-write-wins nanoTime at which an engine observation point
    // (checkpoint / awaitCheckpoint / isCancellationRequested poll) saw the
    // cancel flag; 0 = requested-but-never-observed. Distinct from
    // cancellationRequested, which marks the REQUEST side only. Observation
    // propagates UP the parent chain (a descendant checkpoint acknowledges
    // every ancestor), so the run-level workload token is stamped no matter
    // which task token its worker actually polls
    private final AtomicLong firstCancelObservedAtNanos;
    // once-only guard for the observation callback — the callback itself is
    // registered once at run build, but the stamp can win the CAS before the
    // setter publishes the Runnable, so firing is a separate CAS'd step
    private final AtomicBoolean cancelObservationCallbackFired;
    private volatile Runnable onFirstCancelObservation;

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
        this.firstCancelObservedAtNanos = new AtomicLong(0L);
        this.cancelObservationCallbackFired = new AtomicBoolean(false);
        this.onFirstCancelObservation = null;

        this.trackedThreads = Collections.newSetFromMap(new ConcurrentHashMap<Thread, Boolean>());
        this.checkpoints = new CopyOnWriteArrayList<>();

        this.awaitCheckpointCount = 0;
    }

    // GETTERS & SETTERS
    public String getTokenId() { return this.tokenId; }

    public String getLastCheckpointLocation() { return this.lastCheckpointLocation; }

    // b-06 — 0 while cancellation was never observed through an engine
    // checkpoint/poll; >0 (nanoTime) at the first observation. NOTE: the
    // stamp propagates to ancestors, so a token reports observation of a
    // cancel requested on itself OR any descendant-observed ancestor flag
    public long getCancelObservedAtNanos() { return this.firstCancelObservedAtNanos.get(); }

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
        if (!this.isCancellationRequestedRaw())
            return false;

        // b-06 — first observation stamps this token and every ancestor
        // (first-write-wins per token) and fires the registered callback
        // exactly once, OUTSIDE every token monitor (T-0002 — this method
        // holds no lock; awaitCheckpoint uses the raw variant internally
        // precisely so the callback can never fire under awaitLock)
        this.noteCancellationObserved();
        return true;
    }

    // the parent-chain flag walk WITHOUT the observation stamp — used by
    // awaitCheckpoint inside its monitor, where the stamping/callback path
    // must not run (the callback is invoked after the lock is released)
    private boolean isCancellationRequestedRaw() {
        ExecutionCancellationToken cursor = this;
        while (cursor != null) {
            if (cursor.cancellationRequested)
                return true;

            cursor = cursor.parentToken;
        }

        return false;
    }

    // stamps firstCancelObservedAtNanos on this token and every ancestor —
    // first-write-wins per token, so repeated observations are a couple of
    // volatile reads + failed CAS attempts on the hot path. The observing
    // token's checkpoint location propagates UP the chain (fill-if-null
    // per ancestor) so the run-level snapshot reports WHERE the cancel was
    // seen even when the observation happened on a descendant task token
    private void noteCancellationObserved() {
        if (this.firstCancelObservedAtNanos.get() != 0L)
            return;

        String observedLocation = this.lastCheckpointLocation;
        ExecutionCancellationToken cursor = this;
        while (cursor != null) {
            cursor.markCancelObserved(observedLocation);
            cursor = cursor.parentToken;
        }
    }

    private void markCancelObserved(
        String observedLocation
    ) {
        if (this.firstCancelObservedAtNanos.get() != 0L)
            return;

        if (!this.firstCancelObservedAtNanos.compareAndSet(0L, System.nanoTime()))
            return;

        if (observedLocation != null && this.lastCheckpointLocation == null)
            this.lastCheckpointLocation = observedLocation;

        this.fireCancelObservationCallback();
    }

    // once-only callback dispatch; a null Runnable means the engine has not
    // registered the run-level hook yet — the setter re-attempts the fire
    // when it publishes the callback on an already-observed token, so a
    // stamp that wins before registration is never lost
    private void fireCancelObservationCallback() {
        Runnable callback = this.onFirstCancelObservation;

        if (callback == null)
            return;

        if (!this.cancelObservationCallbackFired.compareAndSet(false, true))
            return;

        try {
            callback.run();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Cancel-observation callback failed on token [" + this.tokenId + "].", e);
        }
    }

    // INTERNAL (b-06) — engine-side wiring, deliberately package-private like
    // the track/untrack helpers: the execution manager registers a once-only
    // hook at run build; it fires outside every token monitor when an engine
    // observation point first sees the cancel. Foreign
    // LxCancellationTokenInt implementations have no such hook — their runs
    // simply never report an acknowledgement
    void setOnFirstCancelObservation(
        Runnable callback
    ) {
        this.onFirstCancelObservation = callback;

        // cover the stamp-won-before-registration window: if observation
        // already happened, fire now (the CAS guard keeps it exactly-once)
        if (callback != null && this.firstCancelObservedAtNanos.get() != 0L)
            this.fireCancelObservationCallback();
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

            // b-06/T-0002 — the cancel check inside the monitor uses the
            // RAW parent-chain walk: isCancellationRequested() stamps the
            // observation and fires the registered run-level callback,
            // which must never run under awaitLock (the callback drives a
            // lifecycle transition + controller record on the manager).
            // Detection inside the loop breaks out; stamping + callback
            // fire AFTER the monitor (and the waiter-count decrement) are
            // released
            boolean cancelObserved = false;
            ProcessingResult<Boolean> waitOutcome = null;

            synchronized (this.awaitLock) {
                // capture the version BEFORE registering as a waiter so a
                // checkpoint racing the entry is still detected by the loop
                long observedVersion = this.checkpointVersion.get();
                this.awaitCheckpointCount++;
                try {
                    while (true) {
                        if (this.isCancellationRequestedRaw()) {
                            cancelObserved = true;
                            break;
                        }

                        if (this.checkpointVersion.get() != observedVersion) {
                            waitOutcome = ProcessingResult.successWithoutOutput(LogStatus.INFO, "Checkpoint observed while awaiting token [" + this.tokenId + "].", true);
                            break;
                        }

                        long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
                        if (remainingMillis <= 0) {
                            waitOutcome = ProcessingResult.successWithoutOutput(LogStatus.INFO, "Checkpoint await timed out on token [" + this.tokenId + "].", false);
                            break;
                        }

                        this.awaitLock.wait(remainingMillis);
                    }
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    waitOutcome = ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Interrupted while awaiting checkpoint on token [" + this.tokenId + "].", false);
                }
                finally {
                    this.awaitCheckpointCount--;
                }
            }

            if (cancelObserved) {
                // stamp this token + ancestors and fire the once-only
                // observation callback outside every token monitor
                this.noteCancellationObserved();
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Cancellation requested while awaiting checkpoint on token [" + this.tokenId + "].", false);
            }

            return waitOutcome != null
                ? waitOutcome
                : ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Checkpoint await ended without an outcome on token [" + this.tokenId + "].", false);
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
