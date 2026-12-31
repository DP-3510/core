package io.github.dp3510.core.terminal.tools;
// java
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalOutputObserverInt;
import io.github.dp3510.core.interfaces.terminal.TerminalOutputEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// P1 terminal session output tap: gives external UI frontends a byte-exact
// copy of everything the interactive terminal session writes to the console
// sink — prompt, typed echo, command output (printCommandOutput/System.out),
// approval prompts, ANSI editor redraws and System.err content.
//
// INSTALL ORDERING: TerminalModule.start() installs the tap BEFORE the
// ConsoleControllerModule, so the tap stream becomes the console's
// ORIGINAL_OUT/ORIGINAL_ERR target. Every byte the physical console sink
// receives then flows through the tap exactly once — application writes
// (System.out -> ConsoleOutputStream.writeChunk -> ORIGINAL_OUT=tap),
// footer repaints and raw writes (ORIGINAL_OUT.print -> tap) alike. Writes
// that bypass the installed System streams entirely (saved pre-tap stream
// references such as the transient progress footer's ORIGINAL_STREAM) are
// covered by the emitDirectWriteQuietly hooks at the raw-write call sites;
// the hook self-skips when the target already IS the tap stream or the
// write is running inside a tap forward (TAP_FORWARD_GUARD), so a byte
// chunk is never delivered twice.
//
// OVERFLOW POLICY: the dispatch queue is bounded (MAX_OUTPUT_CHUNKS events
// of at most MAX_CHUNK_BYTES each); on overflow the OLDEST queued chunk is
// dropped, the drop is counted (fetchDroppedOutputChunks / the event's
// droppedBeforeThis field) and every observer is notified once per overflow
// event through onTerminalOutputOverflow. Observers are delivered on a
// single daemon dispatcher thread; observer exceptions are swallowed and
// reported once per observer through LogOutputModule.printStreamFailure —
// they never break terminal output and never recurse into the tap because
// the failure reporter writes asynchronously.
//
// COVERAGE: only the wrapped System.out/System.err streams and the three
// hooked raw-write call sites (ConsoleControllerModule.writeRawString,
// TransientProgressFooterControllerModule.writeRaw/writeRawBytes) are
// covered. Modules that cached a pre-tap System.out/System.err reference
// and write through it directly bypass the tap — a coverage gap, never a
// leak: bytes still reach the console, observers simply do not see them.
//
// QUEUE DRAIN ON UNINSTALL: uninstall() deactivates the wrappers but does
// NOT purge OUTPUT_QUEUE — events already queued still dispatch to
// registered observers (they were written while the tap was installed).
//
// The tap is process-wide like the console streams it wraps: install() and
// uninstall() are idempotent, NOT reference counted. The wrapper stays
// installed (a near-zero-cost pass-through plus one queue offer per write
// chunk) even with zero observers so late-registering observers still see
// subsequent output; unregistering the last observer does NOT uninstall.
public final class TerminalSessionTapModule {

    // VARIABLES
    private static final int MAX_OUTPUT_CHUNKS_DEFAULT = 4096;
    private static final int MAX_CHUNK_BYTES_DEFAULT = 65536;
    private static final int MAX_OUTPUT_OBSERVERS_DEFAULT = 32;

    private static final String DISPATCHER_THREAD_NAME = "terminal-session-tap";

    private static final TerminalSessionTapModule INSTANCE = new TerminalSessionTapModule(
        MAX_OUTPUT_CHUNKS_DEFAULT, MAX_CHUNK_BYTES_DEFAULT, MAX_OUTPUT_OBSERVERS_DEFAULT);

    // set while a tap stream forwards bytes downstream: direct-write hooks
    // invoked reentrantly inside that forward (e.g. the transient progress
    // footer's writeRawBytes running under the tap's downstream write)
    // must skip — the same bytes are already being tapped by the wrapper
    // itself, so emitting again would deliver them twice
    private final ThreadLocal<Boolean> TAP_FORWARD_GUARD;

    private final Object INSTALL_LOCK;

    private final int MAX_OUTPUT_CHUNKS;
    private final int MAX_CHUNK_BYTES;
    private final int MAX_OUTPUT_OBSERVERS;

    private final BlockingQueue<TerminalOutputEvent> OUTPUT_QUEUE;
    private final CopyOnWriteArrayList<LxTerminalOutputObserverInt> OBSERVERS;
    private final Set<String> OBSERVER_FAILURES_REPORTED;

    private final AtomicLong EVENT_SEQUENCE;
    private final AtomicLong DROPPED_OUTPUT_CHUNKS;
    private final AtomicBoolean DISPATCHER_STARTED;

    private PrintStream installedOutTarget;
    private PrintStream installedErrTarget;
    private TerminalTapPrintStream tapOutStream;
    private TerminalTapPrintStream tapErrStream;
    private volatile boolean tapInstalled;
    private volatile boolean downstreamFailureWasReported;

    // package-private fault-injection seam for the partial-install rollback
    // test; runs before the System.err wrap, always null in production
    Runnable errInstallProbe;

    // CONSTRUCTORS
    // package-private so same-package tests can build bounded instances;
    // production code always goes through getInstance()
    TerminalSessionTapModule(
        int maxOutputChunks,
        int maxChunkBytes,
        int maxOutputObservers
    ) {
        this.TAP_FORWARD_GUARD = new ThreadLocal<>();
        this.INSTALL_LOCK = new Object();

        this.MAX_OUTPUT_CHUNKS = maxOutputChunks;
        this.MAX_CHUNK_BYTES = maxChunkBytes;
        this.MAX_OUTPUT_OBSERVERS = maxOutputObservers;

        this.OUTPUT_QUEUE = new ArrayBlockingQueue<>(maxOutputChunks);
        this.OBSERVERS = new CopyOnWriteArrayList<>();
        this.OBSERVER_FAILURES_REPORTED = ConcurrentHashMap.newKeySet();

        this.EVENT_SEQUENCE = new AtomicLong(0);
        this.DROPPED_OUTPUT_CHUNKS = new AtomicLong(0);
        this.DISPATCHER_STARTED = new AtomicBoolean(false);

        this.installedOutTarget = null;
        this.installedErrTarget = null;
        this.tapOutStream = null;
        this.tapErrStream = null;
        this.tapInstalled = false;
        this.downstreamFailureWasReported = false;
    }

    // GETTERS & SETTERS
    public static TerminalSessionTapModule getInstance() { return INSTANCE; }

    // null-safe access for the static quiet hooks: INSTANCE is created
    // eagerly at class load, so the only gate that matters is
    // tapInstalled — pre-terminal writers pay one volatile read
    static TerminalSessionTapModule peekInstance() { return INSTANCE; }

    public boolean isTapInstalled() { return this.tapInstalled; }

    public long fetchDroppedOutputChunks() { return this.DROPPED_OUTPUT_CHUNKS.get(); }

    // VALIDATORS
    private boolean validateObserver(
        LxTerminalOutputObserverInt observer
    ) {
        try {
            if (observer == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [observer] is null.");
                return false;
            }

            String observerId = observer.getObserverId();
            if (observerId == null || observerId.isBlank()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [observerId] is null or blank.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal output observer.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<Boolean> install() {
        // the outcome is computed under INSTALL_LOCK but every
        // ProcessingResult is constructed only after the lock is released:
        // result construction prints through LogOutput/OUTPUT_LOCK into the
        // tapped streams, and holding INSTALL_LOCK across that path would
        // join a lock-ordering cycle against a concurrent writer
        boolean alreadyInstalled = false;
        Exception installException = null;

        synchronized (INSTALL_LOCK) {
            try {
                if (this.tapInstalled
                    && this.tapOutStream != null
                    && this.tapErrStream != null
                    && System.out == this.tapOutStream
                    && System.err == this.tapErrStream)
                {
                    alreadyInstalled = true;
                }
                else {
                    // the tap wraps whatever System streams are installed at
                    // this moment — capture wrappers, transient footer
                    // wrappers or the raw console sink — so it composes with
                    // them instead of clobbering; wrappers installed LATER
                    // (the console controller) wrap the tap and keep it in
                    // the byte path as their ORIGINAL_* target. Any tap
                    // stream from a previous install is deactivated FIRST:
                    // it may still sit inside the chain under an outer
                    // wrapper, and leaving it active while wrapping again
                    // would deliver every byte twice. An already active tap
                    // stream is then ADOPTED by installStream, never
                    // re-wrapped
                    if (this.tapOutStream != null)
                        this.tapOutStream.deactivate();
                    if (this.tapErrStream != null)
                        this.tapErrStream.deactivate();

                    try {
                        installStream(System.out, false);

                        if (this.errInstallProbe != null)
                            this.errInstallProbe.run();

                        installStream(System.err, true);
                    }
                    catch (Exception e) {
                        // partial-install rollback: a wrapper installed for
                        // one stream must never stay live while
                        // tapInstalled=false — that would deliver bytes
                        // with no matching uninstall path (double-delivery
                        // on the next install)
                        rollbackPartialInstall();
                        throw e;
                    }

                    this.downstreamFailureWasReported = false;
                    this.tapInstalled = true;
                }
            }
            catch (Exception e) {
                installException = e;
            }
        }

        if (alreadyInstalled)
            return ProcessingResult.success(LogStatus.INFO, "The terminal session output tap is already installed.", true);

        if (installException != null)
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while installing the terminal session output tap.", installException);

        ensureDispatcherStarted();

        return ProcessingResult.success(LogStatus.MESSAGE, "The terminal session output tap was installed.", true);
    }

    // caller must hold INSTALL_LOCK; wraps the given System stream unless it
    // already IS an active tap stream (idempotent re-install after an outer
    // wrapper was removed, or a stream adopted from a previous install)
    private void installStream(
        PrintStream currentStream,
        boolean errorStream
    ) {
        if (isActiveTapStream(currentStream, this)) {
            // adopted stream: this module did not install it, so there is
            // no pre-wrap target to restore on uninstall — clear any stale
            // reference from a previous install
            if (errorStream) {
                this.tapErrStream = (TerminalTapPrintStream) currentStream;
                this.installedErrTarget = null;
            }
            else {
                this.tapOutStream = (TerminalTapPrintStream) currentStream;
                this.installedOutTarget = null;
            }
            return;
        }

        TerminalTapPrintStream tapStream = new TerminalTapPrintStream(currentStream, errorStream, this);

        if (errorStream) {
            this.installedErrTarget = currentStream;
            this.tapErrStream = tapStream;
            System.setErr(tapStream);
        }
        else {
            this.installedOutTarget = currentStream;
            this.tapOutStream = tapStream;
            System.setOut(tapStream);
        }
    }

    // an "active tap stream" for adoption/skip purposes must belong to THIS
    // module instance: a foreign TerminalTapPrintStream still taps its own
    // observers and wrapping or skipping around it would corrupt either
    // side's exactly-once delivery
    private static boolean isActiveTapStream(
        PrintStream stream,
        TerminalSessionTapModule module
    ) {
        return stream instanceof TerminalTapPrintStream
            && ((TerminalTapPrintStream) stream).isActive()
            && ((TerminalTapPrintStream) stream).fetchModule() == module;
    }

    // caller must hold INSTALL_LOCK; undoes a partial installStream pair —
    // deactivates whatever wrappers were created and restores the System
    // streams only where a tap wrapper is still the installed stream
    private void rollbackPartialInstall() {
        try {
            if (this.tapOutStream != null)
                this.tapOutStream.deactivate();
            if (this.tapErrStream != null)
                this.tapErrStream.deactivate();

            if (this.tapOutStream != null && this.installedOutTarget != null && System.out == this.tapOutStream)
                System.setOut(this.installedOutTarget);

            if (this.tapErrStream != null && this.installedErrTarget != null && System.err == this.tapErrStream)
                System.setErr(this.installedErrTarget);
        }
        catch (Exception ignored) {

        }

        this.installedOutTarget = null;
        this.installedErrTarget = null;
        this.tapOutStream = null;
        this.tapErrStream = null;
        this.tapInstalled = false;
    }

    public ProcessingResult<Boolean> uninstall() {
        // same lock-then-construct discipline as install(): the original
        // streams are restored only when the tap wrapper is still the
        // installed System stream; an outer wrapper (console controller,
        // session capture) keeps the tap in the chain as a deactivated
        // pass-through, mirroring
        // TerminalSessionCaptureControllerModule.stop() and
        // TransientProgressFooterControllerModule.restoreInstalledStreams
        boolean wasInstalled = false;
        Exception uninstallException = null;

        synchronized (INSTALL_LOCK) {
            try {
                if (this.tapInstalled) {
                    wasInstalled = true;

                    if (this.tapOutStream != null)
                        this.tapOutStream.deactivate();
                    if (this.tapErrStream != null)
                        this.tapErrStream.deactivate();

                    if (this.tapOutStream != null && this.installedOutTarget != null && System.out == this.tapOutStream)
                        System.setOut(this.installedOutTarget);

                    if (this.tapErrStream != null && this.installedErrTarget != null && System.err == this.tapErrStream)
                        System.setErr(this.installedErrTarget);

                    this.tapInstalled = false;
                }
            }
            catch (Exception e) {
                uninstallException = e;
            }
        }

        if (!wasInstalled && uninstallException == null)
            return ProcessingResult.success(LogStatus.INFO, "The terminal session output tap is not installed.", false);

        if (uninstallException != null)
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while uninstalling the terminal session output tap.", uninstallException);

        return ProcessingResult.success(LogStatus.MESSAGE, "The terminal session output tap was uninstalled.", true);
    }

    public ProcessingResult<Boolean> registerObserver(
        LxTerminalOutputObserverInt observer
    ) {
        try {
            if (!validateObserver(observer))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            String observerId = observer.getObserverId();

            // duplicate ids are rejected honestly: two observers sharing an
            // id would make unregister/failure-reporting ambiguous
            for (LxTerminalOutputObserverInt existingObserver : this.OBSERVERS) {
                if (observerId.equals(existingObserver.getObserverId()))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "A terminal output observer with id [" + observerId + "] is already registered.");
            }

            if (this.OBSERVERS.size() >= this.MAX_OUTPUT_OBSERVERS)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The terminal output observer registry is full (" + this.MAX_OUTPUT_OBSERVERS + " observers).");

            this.OBSERVERS.add(observer);
            ensureDispatcherStarted();

            // routine lifecycle confirmation — INFO keeps it in the
            // log pipeline but off the console by default; observer
            // attach/detach fires per session/window, not per frame
            return ProcessingResult.success(LogStatus.INFO,
                "The terminal output observer [" + observerId + "] was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the terminal output observer.", e);
        }
    }

    // READ-ONLY capacity probe for lifecycle verification paths that
    // must NOT emit a console line: a caller that only needs to KNOW
    // whether a registry slot is free (the shared-session attach
    // capacity check) reads this instead of registering a throwaway
    // observer — register/unregister confirmations emit through the
    // log pipeline (INFO, console-suppressed by default) but a probe
    // observer would still churn the registry once per attach. Never
    // emits, never mutates; the answer
    // is a point-in-time read — a slot can still fill before the
    // caller's own registerObserver runs, which the caller's
    // duplicate-id/verify disambiguation then reports honestly
    public boolean hasObserverCapacity() {
        try {
            return this.OBSERVERS.size() < this.MAX_OUTPUT_OBSERVERS;
        }
        catch (Exception e) {
            return false;
        }
    }

    // READ-ONLY registration probe for lifecycle verification paths
    // that must NOT emit a console line: registerObserver's
    // duplicate-id rejection is an honest ERROR by contract, so a
    // caller that only needs to KNOW whether an id is taken (a
    // reattach/verify probe on an already-registered observer) uses
    // this instead of a deliberately-failing register. Never emits,
    // never mutates; a null/blank id or an observer whose
    // getObserverId() throws simply reads as not-registered — the
    // caller's subsequent register/unregister still decides honestly
    public boolean isObserverRegistered(
        String observerId
    ) {
        try {
            if (observerId == null || observerId.isBlank())
                return false;

            for (LxTerminalOutputObserverInt observer : this.OBSERVERS) {
                try {
                    if (observerId.equals(observer.getObserverId()))
                        return true;
                }
                catch (Exception ignored) {
                    // a throwing id accessor reads as not-registered
                    // for THIS observer only — the scan continues
                }
            }

            return false;
        }
        catch (Exception e) {
            return false;
        }
    }

    public ProcessingResult<Boolean> unregisterObserver(
        String observerId
    ) {
        try {
            if (observerId == null || observerId.isBlank()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [observerId] is null or blank.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            boolean removed = false;
            for (LxTerminalOutputObserverInt observer : this.OBSERVERS) {
                if (observerId.equals(observer.getObserverId())) {
                    removed = this.OBSERVERS.remove(observer);
                    break;
                }
            }

            // the failure-report latch is keyed by observer id; clearing it
            // lets a re-registered observer report fresh failures
            this.OBSERVER_FAILURES_REPORTED.remove(observerId);

            if (removed)
                return ProcessingResult.success(LogStatus.INFO,
                    "The terminal output observer [" + observerId + "] was unregistered.", true);

            return ProcessingResult.success(LogStatus.INFO,
                "No terminal output observer with id [" + observerId + "] is registered.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering the terminal output observer.", e);
        }
    }

    // quiet hot-path hook for raw terminal writes that bypass the installed
    // System streams (mirrors
    // TerminalSessionCaptureControllerModule.captureDirectWriteQuietly):
    // returns the emit outcome without constructing a ProcessingResult
    // because callers hold the console controller lock, the footer
    // WRITE_LOCK or OUTPUT_LOCK itself (ABBA deadlock). Returns false —
    // without emitting — when the tap is not installed, the target already
    // IS the active tap stream (the write flowed through the wrapper
    // itself) or the call runs inside a tap forward (TAP_FORWARD_GUARD)
    public static boolean emitDirectWriteQuietly(
        PrintStream targetStream,
        String text,
        boolean errorStream
    ) {
        TerminalSessionTapModule module = peekInstance();
        if (module == null || !module.tapInstalled)
            return false;

        try {
            if (text == null || text.isEmpty())
                return false;

            if (module.isDirectWriteCovered(targetStream))
                return false;

            // the console sink's PrintStream charset is UTF-8 on every
            // supported JDK (JEP 400), so under the standard UTF-8 console
            // the re-encoded bytes are charset-equal to what print(String)
            // would emit; the byte[] overload remains the exact path for
            // arbitrary bytes
            byte[] textBytes = text.getBytes(StandardCharsets.UTF_8);
            module.enqueueTapBytes(textBytes, 0, textBytes.length, errorStream);

            return true;
        }
        catch (Exception e) {
            return false;
        }
    }

    public static boolean emitDirectWriteQuietly(
        PrintStream targetStream,
        byte[] outputBytes,
        int offset,
        int length,
        boolean errorStream
    ) {
        TerminalSessionTapModule module = peekInstance();
        if (module == null || !module.tapInstalled)
            return false;

        try {
            if (outputBytes == null || length < 1 || offset < 0 || offset + length > outputBytes.length)
                return false;

            if (module.isDirectWriteCovered(targetStream))
                return false;

            module.enqueueTapBytes(outputBytes, offset, length, errorStream);

            return true;
        }
        catch (Exception e) {
            return false;
        }
    }

    // IMPL INTERNAL
    private boolean isDirectWriteCovered(
        PrintStream targetStream
    ) {
        try {
            // inside a tap forward the same bytes are already being tapped
            // by the wrapper — emitting here would deliver them twice
            if (Boolean.TRUE.equals(this.TAP_FORWARD_GUARD.get()))
                return true;

            // the target IS this module's active tap stream: the write
            // already flowed through the wrapper on its way to the console
            // sink
            return isActiveTapStream(targetStream, this);
        }
        catch (Exception e) {
            return false;
        }
    }

    // caller must not hold INSTALL_LOCK; splits oversized writes into
    // MAX_CHUNK_BYTES events so no single event can grow the queue entry
    // without bound, then offers each chunk with drop-oldest overflow
    void enqueueTapBytes(
        byte[] outputBytes,
        int offset,
        int length,
        boolean errorStream
    ) {
        ensureDispatcherStarted();

        int position = offset;
        int remaining = length;

        while (remaining > 0) {
            int chunkLength = Math.min(remaining, this.MAX_CHUNK_BYTES);

            byte[] chunkBytes = new byte[chunkLength];
            System.arraycopy(outputBytes, position, chunkBytes, 0, chunkLength);

            TerminalOutputEvent event = new TerminalOutputEvent(
                this.EVENT_SEQUENCE.getAndIncrement(),
                errorStream,
                chunkBytes,
                this.DROPPED_OUTPUT_CHUNKS.get());

            offerEvent(event);

            position += chunkLength;
            remaining -= chunkLength;
        }
    }

    private void offerEvent(
        TerminalOutputEvent event
    ) {
        // bounded drop-oldest: poll until the offer succeeds, counting every
        // dropped chunk. The overflow NOTIFICATION is NOT sent here — this
        // runs on the producer thread, possibly under the console
        // controller lock, the footer WRITE_LOCK or OUTPUT_LOCK, and the
        // observer callback contract forbids blocking there. The dispatcher
        // detects the DROPPED_OUTPUT_CHUNKS delta on its next take and
        // fires onTerminalOutputOverflow on its own thread instead
        while (!this.OUTPUT_QUEUE.offer(event)) {
            if (this.OUTPUT_QUEUE.poll() != null)
                this.DROPPED_OUTPUT_CHUNKS.incrementAndGet();
            else {
                // queue drained concurrently between offer and poll — retry
                Thread.yield();
            }
        }
    }

    private void ensureDispatcherStarted() {
        if (!this.DISPATCHER_STARTED.compareAndSet(false, true))
            return;

        Thread dispatcherThread = new Thread(new Runnable() {
            @Override
            public void run() {
                dispatchLoop();
            }
        });
        dispatcherThread.setName(DISPATCHER_THREAD_NAME);
        dispatcherThread.setDaemon(true);
        dispatcherThread.start();
    }

    private void dispatchLoop() {
        // daemon thread: runs for the process lifetime once started, drains
        // the bounded queue even with zero observers so the queue never
        // wedges; observer exceptions are swallowed per-observer and never
        // reach the terminal output path. Overflow notifications ride THIS
        // thread: after every take the dispatcher compares the cumulative
        // drop counter against the last notified value, so a producer-side
        // overflow is reported asynchronously with the latest cumulative
        // count (rapid consecutive overflows coalesce into one callback —
        // the count stays exact, only the notification count shrinks)
        long lastNotifiedDroppedChunks = 0;

        while (true) {
            TerminalOutputEvent event;

            try {
                event = this.OUTPUT_QUEUE.take();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                continue;
            }
            catch (Exception e) {
                continue;
            }

            long droppedChunks = this.DROPPED_OUTPUT_CHUNKS.get();
            if (droppedChunks != lastNotifiedDroppedChunks) {
                lastNotifiedDroppedChunks = droppedChunks;
                notifyOutputOverflow(droppedChunks);
            }

            for (LxTerminalOutputObserverInt observer : this.OBSERVERS) {
                try {
                    observer.onTerminalOutput(event);
                }
                catch (Exception e) {
                    reportObserverFailure(observer, e, false);
                }
            }
        }
    }

    // caller: dispatcher thread only — never a producer/console/log lock
    private void notifyOutputOverflow(
        long droppedChunks
    ) {
        for (LxTerminalOutputObserverInt observer : this.OBSERVERS) {
            try {
                observer.onTerminalOutputOverflow(droppedChunks);
            }
            catch (Exception e) {
                reportObserverFailure(observer, e, true);
            }
        }
    }

    private void reportObserverFailure(
        LxTerminalOutputObserverInt observer,
        Exception exception,
        boolean overflowCallback
    ) {
        try {
            String observerId;
            try {
                observerId = observer.getObserverId();
            }
            catch (Exception e) {
                observerId = "unknown";
            }

            // once per observer id: a persistently failing observer must not
            // flood the failure queue; the latch is cleared on unregister so
            // a re-registered observer reports fresh
            if (observerId == null || !this.OBSERVER_FAILURES_REPORTED.add(observerId))
                return;

            // printStreamFailure queues the report for the dedicated
            // reporter thread — it never writes under a caller lock, so a
            // failing observer cannot join a lock-ordering cycle; the
            // reporter's own System.err write re-enters the tap but the
            // per-observer latch bounds recursion
            LogOutputModule.getInstance().printStreamFailure(
                "Terminal output observer [" + observerId + "] failed"
                    + (overflowCallback ? " in onTerminalOutputOverflow" : " in onTerminalOutput")
                    + ": " + exception.getClass().getSimpleName() + ": " + exception.getMessage());
        }
        catch (Exception ignored) {

        }
    }

    private void reportDownstreamFailure(
        Exception exception
    ) {
        // once per install: mirrors
        // TerminalSessionCaptureControllerModule.reportDownstreamFailure —
        // a failing console sink must not break the tap or flood reports
        if (this.downstreamFailureWasReported)
            return;

        this.downstreamFailureWasReported = true;
        LogOutputModule.getInstance().printStreamFailure("Exception while forwarding output through terminal session tap stream: " + exception.getClass().getSimpleName() + ": " + exception.getMessage());
    }

    // INNER CLASSES
    // the active flag lives in a shared state object because the OutputStream
    // delegate is constructed inside the super(...) call before the
    // PrintStream instance exists; a deactivated wrapper keeps forwarding
    // bytes downstream (pass-through, mirroring the capture wrapper) but
    // stops enqueueing tap events
    public static class TerminalTapPrintStream extends PrintStream {

        // VARIABLES
        private final TapActiveState ACTIVE_STATE;
        private final TerminalSessionTapModule MODULE;
        private final PrintStream DOWNSTREAM_STREAM;

        // CONSTRUCTORS
        public TerminalTapPrintStream(
            PrintStream downstreamStream,
            boolean errorStream,
            TerminalSessionTapModule module
        ) {
            this(downstreamStream, errorStream, module, new TapActiveState());
        }

        private TerminalTapPrintStream(
            PrintStream downstreamStream,
            boolean errorStream,
            TerminalSessionTapModule module,
            TapActiveState activeState
        ) {
            super(new TerminalTapOutputStream(downstreamStream, errorStream, module, activeState), true);
            this.ACTIVE_STATE = activeState;
            this.MODULE = module;
            this.DOWNSTREAM_STREAM = downstreamStream;
        }

        // GETTERS & SETTERS
        public boolean isActive() { return this.ACTIVE_STATE.active; }

        // the stream this wrapper forwards to — exposed so downstream
        // wrappers (session capture) can recognize that a write targeting
        // the tap already flows into their own stream and skip their
        // direct-write hook (exactly-once recording)
        public PrintStream fetchDownstreamStream() { return this.DOWNSTREAM_STREAM; }

        TerminalSessionTapModule fetchModule() { return this.MODULE; }

        // IMPL
        public void deactivate() { this.ACTIVE_STATE.active = false; }
    }

    private static class TapActiveState {
        private volatile boolean active = true;
    }

    private static class TerminalTapOutputStream extends OutputStream {

        // VARIABLES
        private final PrintStream TARGET_STREAM;
        private final boolean ERROR_STREAM;
        private final TerminalSessionTapModule MODULE;
        private final TapActiveState ACTIVE_STATE;

        // CONSTRUCTORS
        public TerminalTapOutputStream(
            PrintStream targetStream,
            boolean errorStream,
            TerminalSessionTapModule module,
            TapActiveState activeState
        ) {
            this.TARGET_STREAM = targetStream;
            this.ERROR_STREAM = errorStream;
            this.MODULE = module;
            this.ACTIVE_STATE = activeState;
        }

        // IMPL
        @Override
        public void write(
            int outputByte
        ) {
            write(new byte[] { (byte) outputByte }, 0, 1);
        }

        @Override
        public void write(
            byte[] outputBytes,
            int offset,
            int length
        ) {
            if (outputBytes == null || length < 1 || offset < 0 || offset + length > outputBytes.length)
                return;

            // the guard marks the downstream forward so reentrant
            // emitDirectWriteQuietly hooks (footer raw writes, console raw
            // writes targeting this same stream) skip — the bytes are
            // already tapped by this wrapper
            Boolean previousGuard = this.MODULE.TAP_FORWARD_GUARD.get();
            this.MODULE.TAP_FORWARD_GUARD.set(Boolean.TRUE);

            try {
                this.TARGET_STREAM.write(outputBytes, offset, length);
            }
            catch (Exception e) {
                this.MODULE.reportDownstreamFailure(e);
            }
            finally {
                if (previousGuard == null)
                    this.MODULE.TAP_FORWARD_GUARD.remove();
                else
                    this.MODULE.TAP_FORWARD_GUARD.set(previousGuard);
            }

            // tapped AFTER the downstream write returns so a byte chunk is
            // recorded only once it was handed to the console sink; a
            // deactivated wrapper forwards but does not tap (leftover
            // pass-through inside the chain), and a downstream failure is
            // reported separately and never blocks the tap
            if (this.ACTIVE_STATE.active) {
                try {
                    this.MODULE.enqueueTapBytes(outputBytes, offset, length, this.ERROR_STREAM);
                }
                catch (Exception e) {
                    this.MODULE.reportDownstreamFailure(e);
                }
            }
        }

        @Override
        public void flush() {
            try {
                this.TARGET_STREAM.flush();
            }
            catch (Exception e) {
                this.MODULE.reportDownstreamFailure(e);
            }
        }
    }
}
