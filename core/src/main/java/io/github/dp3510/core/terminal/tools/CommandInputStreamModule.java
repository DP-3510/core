package io.github.dp3510.core.terminal.tools;
// java
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Bounded pending-line buffer feeding the interactive command
 * {@link java.util.Scanner}. Lifecycle-hardening c-03 input-lane
 * admission (C-7 fix) + c-05 secret input lane:
 *
 * <ul>
 *   <li>{@link #writeLine(String, boolean)} is the pending-command-
 *       aware entry point — the boolean is the CALLER-SIDE
 *       classification of the command currently awaiting input
 *       (resolved from the pending command's registered id via
 *       {@code ControlPlaneCommandIds}, never from line content). A
 *       line destined for an ADMITTED control-plane command
 *       (gc/stats/shutdown/help) bypasses the degraded-state gate
 *       entirely and admits under EVERY state; only lines for
 *       non-control-plane commands consult the
 *       {@code LxAdmissionPolicyInt} seam — rejected under EMERGENCY
 *       (protecting the {@code MAX_PENDING_LINES} cap from unbounded
 *       growth), admitted under PRESSURE.</li>
 *   <li>{@link #writeLine(String)} delegates with
 *       {@code controlPlane=false} — the conservative default for
 *       callers that cannot prove a control-plane pending command.</li>
 *   <li><b>Secret-lane asymmetry (c-05 ruling):</b> the secret input
 *       lane ({@link #writeSecret(char[])}) is CONTROL-PLANE
 *       interactive input and bypasses admission entirely under every
 *       degraded state — a blocked secret prompt during
 *       PRESSURE/EMERGENCY could prevent the operator from completing
 *       a recovery command (e.g. entering credentials for a manual
 *       Vault fetch or an approval answer). Ordinary
 *       {@code writeLine} input is NOT secret-grade and IS gated. The
 *       ONE exception: {@code writeSecret} still rejects when the
 *       stream is closed or the core lifecycle mirror reads
 *       {@code TERMINATED}/{@code FAILED} — post-terminal writes must
 *       not accumulate secret material for a dead terminal;
 *       {@code SHUTTING_DOWN} still admits (teardown may need the lane
 *       for cleanup prompts).</li>
 *   <li><b>Consume-and-destroy (c-05):</b> {@link #writeSecret(char[])}
 *       takes OWNERSHIP of the input {@code char[]} — after the call,
 *       success OR failure, the array is zeroed. Callers MUST NOT
 *       reuse it: a reused array silently contains zeroed secret
 *       material. The order is convert → queue mutation → wipe source
 *       (byte conversion and the source wipe run outside
 *       {@code INPUT_LOCK}; only the queue mutation needs the lock).</li>
 *   <li><b>Secret queue:</b> secret lines live in the SEPARATE bounded
 *       {@code PENDING_SECRET_LINES} queue (cap =
 *       {@code MAX_PENDING_LINES} = 1000 — declared residency bound
 *       {@code O(1000 × line bytes)} per queue) so a secret line is
 *       never interleaved with ordinary input and can be zeroed
 *       independently. Overflow policy is FAIL-FAST rejection for BOTH
 *       lanes: at cap the write is rejected and NOTHING is queued (no
 *       evict-oldest — dropping a queued secret could corrupt an
 *       in-flight secure prompt; blocking is forbidden under
 *       INPUT_LOCK discipline). Drain order is ordinary lines first,
 *       then secret lines — answers to earlier prompts are delivered
 *       first; cross-queue reordering requires pathological
 *       type-ahead.</li>
 *   <li><b>Wipe guarantees (c-05/C-11):</b> a secret queue entry's
 *       {@code byte[]} is zeroed when FULLY consumed by {@code read()}
 *       (partial consumption keeps the remainder — bytes already
 *       handed out are the consumer's responsibility; JVM-erasure
 *       limits are documented in c-07); {@link #clear()} and
 *       {@link #close()} zero EVERY pending {@code byte[]} in BOTH
 *       queues plus the in-flight line before dropping references —
 *       ordinary lines may carry pasted secrets too.</li>
 * </ul>
 */
public class CommandInputStreamModule extends InputStream {

    // VARIABLES
    private static final int MAX_PENDING_LINES = 1000;
    // absent-module fallback for the c-05 max-length knob — matches
    // RuntimeResilienceConfigurationsModule's documented default
    private static final int DEFAULT_SECRET_INPUT_MAX_LENGTH = 1024;

    private final Object INPUT_LOCK;
    private final LinkedList<byte[]> PENDING_LINES;
    private final LinkedList<byte[]> PENDING_SECRET_LINES;

    // lifecycle-hardening c-05 test seams: null suppliers resolve live
    // through ModuleManager (production path); injected suppliers make
    // the TERMINATED/FAILED reject and the max-length knob hermetic
    private final Supplier<CoreLifecycleState> LIFECYCLE_STATE_SUPPLIER;
    private final IntSupplier SECRET_MAX_LENGTH_SUPPLIER;

    private byte[] currentLine;
    private int currentLinePosition;
    private boolean currentLineIsSecret;
    private boolean closed;

    // CONSTRUCTORS
    public CommandInputStreamModule(

    ) {
        this(null, null);
    }

    // package-private test seam: injectable lifecycle mirror read and
    // secret max-length resolution; null entries keep the production
    // ModuleManager-backed defaults
    CommandInputStreamModule(
        Supplier<CoreLifecycleState> lifecycleStateSupplier,
        IntSupplier secretMaxLengthSupplier
    ) {
        this.INPUT_LOCK = new Object();
        this.PENDING_LINES = new LinkedList<>();
        this.PENDING_SECRET_LINES = new LinkedList<>();

        this.LIFECYCLE_STATE_SUPPLIER = lifecycleStateSupplier;
        this.SECRET_MAX_LENGTH_SUPPLIER = secretMaxLengthSupplier;

        this.currentLine = new byte[0];
        this.currentLinePosition = 0;
        this.currentLineIsSecret = false;
        this.closed = false;
    }

    // READ
    @Override
    public int read() throws IOException {
        synchronized (INPUT_LOCK) {
            while (currentLinePosition >= currentLine.length) {
                // the previous line is FULLY consumed — zero a secret
                // entry before dropping the reference (C-11 fix)
                wipeConsumedSecretLine();

                if (!PENDING_LINES.isEmpty()) {
                    currentLine = PENDING_LINES.removeFirst();
                    currentLinePosition = 0;
                    currentLineIsSecret = false;
                    continue;
                }

                if (!PENDING_SECRET_LINES.isEmpty()) {
                    currentLine = PENDING_SECRET_LINES.removeFirst();
                    currentLinePosition = 0;
                    currentLineIsSecret = true;
                    continue;
                }

                if (closed)
                    return -1;

                waitForInput();
            }

            return currentLine[currentLinePosition++] & 0xFF;
        }
    }

    @Override
    public int read(
        byte[] targetBuffer,
        int offset,
        int length
    ) throws IOException {
        if (targetBuffer == null)
            throw new NullPointerException("targetBuffer");

        if (offset < 0 || length < 0 || length > targetBuffer.length - offset)
            throw new IndexOutOfBoundsException("Invalid target buffer offset or length.");

        if (length == 0)
            return 0;

        int firstByte = read();
        if (firstByte == -1)
            return -1;

        targetBuffer[offset] = (byte) firstByte;

        int readBytesCount = 1;
        synchronized (INPUT_LOCK) {
            while (readBytesCount < length) {
                if (currentLinePosition >= currentLine.length) {
                    wipeConsumedSecretLine();

                    if (PENDING_LINES.isEmpty() && PENDING_SECRET_LINES.isEmpty())
                        break;

                    if (!PENDING_LINES.isEmpty()) {
                        currentLine = PENDING_LINES.removeFirst();
                        currentLineIsSecret = false;
                    }
                    else {
                        currentLine = PENDING_SECRET_LINES.removeFirst();
                        currentLineIsSecret = true;
                    }

                    currentLinePosition = 0;
                }

                int bytesToCopy = Math.min(length - readBytesCount, currentLine.length - currentLinePosition);
                System.arraycopy(currentLine, currentLinePosition, targetBuffer, offset + readBytesCount, bytesToCopy);

                currentLinePosition = currentLinePosition + bytesToCopy;
                readBytesCount = readBytesCount + bytesToCopy;
            }
        }

        return readBytesCount;
    }

    @Override
    public int available() throws IOException {
        synchronized (INPUT_LOCK) {
            int availableBytes = currentLine.length - currentLinePosition;

            for (int i = 0; i < PENDING_LINES.size(); i++) {
                availableBytes = availableBytes + PENDING_LINES.get(i).length;
            }

            for (int i = 0; i < PENDING_SECRET_LINES.size(); i++) {
                availableBytes = availableBytes + PENDING_SECRET_LINES.get(i).length;
            }

            return availableBytes;
        }
    }

    @Override
    public void close() {
        synchronized (INPUT_LOCK) {
            closed = true;
            // c-05: pending input is dead with the stream — zero EVERY
            // queued byte[] in both lanes plus the in-flight line
            // before dropping the references (ordinary lines may carry
            // pasted secrets too)
            wipeAllPendingLines();
            INPUT_LOCK.notifyAll();
        }
    }

    // IMPL
    public ProcessingResult<Boolean> writeLine(
        String line
    ) {
        // conservative default: no pending-command proof, so the line
        // is treated as non-control-plane input and gated
        return writeLine(line, false);
    }

    /**
     * Pending-command-aware input admission (lifecycle-hardening c-03):
     * {@code pendingCommandControlPlane} MUST be resolved by the caller
     * from the pending command's registered id (the interactive slot
     * holder in {@code TerminalCommandControllerModule}) — never from
     * line content. {@code true} bypasses the degraded-state gate so
     * admitted control-plane commands' lines admit under every state.
     */
    public ProcessingResult<Boolean> writeLine(
        String line,
        boolean pendingCommandControlPlane
    ) {
        try {
            if (line == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [terminal command input line] is null.");

            // admission consult runs BEFORE INPUT_LOCK and allocates
            // nothing on the decision path; the policy contract
            // guarantees no throw, and the defensive catch converts a
            // foreign policy breach into the preallocated POLICY
            // rejection (fail closed) rather than admitting
            if (!pendingCommandControlPlane) {
                AdmissionDecision admissionDecision = evaluateInputAdmission();

                if (admissionDecision != AdmissionDecision.ADMIT)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot write terminal command input: " + admissionDecision.getRejectionReason() + ".");
            }

            // T-0002 / conc-M2: only the queue mutation runs inside
            // INPUT_LOCK — ProcessingResult construction performs log
            // I/O (OUTPUT_LOCK → sinks) and must never happen while
            // readers are parked in wait() on this monitor
            boolean rejectedClosed = false;
            boolean rejectedLimit = false;

            synchronized (INPUT_LOCK) {
                if (closed) {
                    rejectedClosed = true;
                }
                else if (PENDING_LINES.size() >= MAX_PENDING_LINES) {
                    rejectedLimit = true;
                }
                else {
                    PENDING_LINES.add((line + "\n").getBytes(StandardCharsets.UTF_8));
                    INPUT_LOCK.notifyAll();
                }
            }

            if (rejectedClosed)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot write terminal command input because the input stream is closed.");

            if (rejectedLimit)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot write terminal command input because pending input limit [" + MAX_PENDING_LINES + "] was reached.");

            return ProcessingResult.success(LogStatus.INFO, "Terminal command input line was queued.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing terminal command input.", e);
        }
    }

    /**
     * Secret-lane input (lifecycle-hardening c-05): queues one secret
     * line for the interactive command WITHOUT ever routing it through
     * a {@code String} on this side.
     *
     * <p><b>CONSUME-AND-DESTROY:</b> this method takes OWNERSHIP of
     * {@code secretChars} — after the call, success OR failure, the
     * array is zeroed via {@code Arrays.fill(chars, '\\0')}. Callers
     * MUST NOT reuse it after this call: a reused array silently
     * contains zeroed secret material (reads return 0-bytes →
     * downstream parse failure — a loud, detectable bug rather than a
     * silent leak). This matches the {@code LxSecretStoreInt.put}
     * defensive-copy+wipe-source discipline.
     *
     * <p><b>Ordering:</b> convert ({@code char[]} → UTF-8 {@code byte[]}
     * via {@link CharsetEncoder} — no {@code String} intermediate) →
     * queue mutation → wipe source. The byte conversion and the source
     * wipe touch only the caller's array and run OUTSIDE
     * {@code INPUT_LOCK}; only the queue mutation is synchronized
     * (T-0002 preserved — {@link ProcessingResult} construction stays
     * after lock release).
     *
     * <p><b>Rejection conditions</b> (checked before queue mutation;
     * the converted {@code byte[]} is zeroed on EVERY non-queued exit —
     * over-length, closed stream, TERMINATED/FAILED lifecycle,
     * queue-full, mid-enqueue exception):
     * <ul>
     *   <li>{@code null} input → error, nothing to wipe</li>
     *   <li>length &gt; {@code RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH}
     *       (live-resolved, default 1024) → error</li>
     *   <li>stream {@code closed} → error</li>
     *   <li>core lifecycle mirror {@code TERMINATED} or {@code FAILED}
     *       → error (cheap volatile read via
     *       {@code ModuleManager.getCoreLifecycleState()};
     *       {@code SHUTTING_DOWN} still admits)</li>
     *   <li>{@code PENDING_SECRET_LINES} at {@code MAX_PENDING_LINES}
     *       → fail-fast error, NOTHING queued (declared overflow
     *       policy — no evict-oldest, no blocking)</li>
     * </ul>
     *
     * <p><b>Admission asymmetry:</b> this lane deliberately does NOT
     * consult {@code LxAdmissionPolicyInt} — it is control-plane
     * interactive input (see class javadoc).
     *
     * @param secretChars the secret to queue; OWNERSHIP IS TRANSFERRED —
     *        the array is wiped before this method returns
     * @return success when the line was queued; an error
     *         {@link ProcessingResult} otherwise — the error message
     *         never contains secret material
     */
    public ProcessingResult<Boolean> writeSecret(
        char[] secretChars
    ) {
        byte[] secretLineBytes = null;

        try {
            if (secretChars == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [terminal command secret input] is null.");

            int maxSecretLength = resolveSecretInputMaxLength();
            if (secretChars.length > maxSecretLength) {
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write terminal command secret input because its length ["
                        + secretChars.length + "] exceeds the maximum [" + maxSecretLength + "].");
            }

            // convert char[] -> UTF-8 bytes WITHOUT a String
            // intermediate; the trailing '\n' preserves the
            // Scanner.nextLine() contract the command side relies on
            try {
                CharsetEncoder encoder = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE);

                ByteBuffer encoded = encoder.encode(CharBuffer.wrap(secretChars));
                secretLineBytes = new byte[encoded.remaining() + 1];
                encoded.get(secretLineBytes, 0, encoded.remaining());
                secretLineBytes[secretLineBytes.length - 1] = '\n';
            }
            catch (CharacterCodingException e) {
                return ProcessingResult.error(LogStatus.EXCEPTION,
                    "Exception while encoding terminal command secret input.", e);
            }

            // lifecycle mirror read — a cheap volatile, safe outside
            // INPUT_LOCK; TERMINATED/FAILED reject so post-terminal
            // writes never accumulate secret material for a dead
            // terminal (bounded residual otherwise). SHUTTING_DOWN
            // admits: teardown may still need the lane for cleanup
            // prompts
            CoreLifecycleState lifecycleState = resolveCoreLifecycleState();
            boolean lifecycleRejected = lifecycleState == CoreLifecycleState.TERMINATED
                || lifecycleState == CoreLifecycleState.FAILED;

            // T-0002 / conc-M2: only the queue mutation runs inside
            // INPUT_LOCK — flags are resolved inside, results built
            // after release
            boolean rejectedClosed = false;
            boolean rejectedLimit = false;
            boolean rejectedLifecycle = false;

            synchronized (INPUT_LOCK) {
                if (lifecycleRejected) {
                    rejectedLifecycle = true;
                }
                else if (closed) {
                    rejectedClosed = true;
                }
                else if (PENDING_SECRET_LINES.size() >= MAX_PENDING_LINES) {
                    rejectedLimit = true;
                }
                else {
                    enqueueSecretLine(secretLineBytes);
                    secretLineBytes = null;
                    INPUT_LOCK.notifyAll();
                }
            }

            if (rejectedLifecycle)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write terminal command secret input because the core lifecycle ["
                        + lifecycleState + "] does not permit interactive input.");

            if (rejectedClosed)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot write terminal command secret input because the input stream is closed.");

            if (rejectedLimit)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot write terminal command secret input because the pending secret input limit [" + MAX_PENDING_LINES + "] was reached.");

            return ProcessingResult.success(LogStatus.INFO, "Terminal command secret input was queued.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing terminal command secret input.", e);
        }
        finally {
            // CONSUME-AND-DESTROY + C-11 wipe — runs AFTER the queue
            // mutation on every exit path (queued success leaves
            // secretLineBytes null; every reject/exception path still
            // references it): the caller's char[] is ALWAYS zeroed and
            // any unqueued converted byte[] is zeroed. Only a
            // successfully queued entry retains bytes (wiped later on
            // consume/clear/close)
            if (secretChars != null)
                Arrays.fill(secretChars, '\0');

            if (secretLineBytes != null)
                wipeSecretBytes(secretLineBytes);
        }
    }

    // lifecycle-hardening c-03 — input-lane admission consult for a
    // non-control-plane pending command; evaluate (never defer) —
    // input lines admit under PRESSURE anyway and must never sleep
    private AdmissionDecision evaluateInputAdmission() {
        try {
            return ModuleManager.getAdmissionPolicy().evaluate(
                AdmissionContext.snapshot(
                    AdmissionContext.WORK_KIND_TERMINAL_COMMAND,
                    "terminal-command-input",
                    false
                )
            );
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating terminal input admission.", t);
            return AdmissionDecision.AdmissionRejection.POLICY;
        }
    }

    // OTHER
    public void clear() {
        try {
            synchronized (INPUT_LOCK) {
                // c-05: zero every queued byte[] in BOTH lanes before
                // clearing — the old PENDING_LINES.clear() abandoned
                // arrays unwiped; ordinary lines may carry pasted
                // secrets too
                wipeAllPendingLines();
                currentLine = new byte[0];
                currentLinePosition = 0;
                currentLineIsSecret = false;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing terminal command input.", e);
        }
    }

    // TOOLS
    private void waitForInput() throws InterruptedIOException {
        try {
            INPUT_LOCK.wait();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            InterruptedIOException interruptedIOException = new InterruptedIOException("Terminal command input reading was interrupted.");
            interruptedIOException.initCause(e);
            throw interruptedIOException;
        }
    }

    // zeroes the in-flight line when it is a fully-consumed SECRET
    // entry; MUST be called under INPUT_LOCK at the line-advance
    // points. Partial consumption keeps the remainder — bytes already
    // handed out are the consumer's responsibility (JVM-erasure limit,
    // documented cross-ref c-07)
    private void wipeConsumedSecretLine() {
        if (currentLineIsSecret && currentLine != null)
            wipeSecretBytes(currentLine);

        currentLineIsSecret = false;
    }

    // zeroes every queued byte[] in both lanes plus the in-flight
    // line, then drops all references; MUST be called under INPUT_LOCK
    private void wipeAllPendingLines() {
        for (int i = 0; i < PENDING_LINES.size(); i++)
            wipeSecretBytes(PENDING_LINES.get(i));
        PENDING_LINES.clear();

        for (int i = 0; i < PENDING_SECRET_LINES.size(); i++)
            wipeSecretBytes(PENDING_SECRET_LINES.get(i));
        PENDING_SECRET_LINES.clear();

        wipeSecretBytes(currentLine);
        currentLineIsSecret = false;
    }

    // single wipe point for every secret-bearing byte[] — records the
    // last wiped array for the package-private test hook
    private void wipeSecretBytes(
        byte[] bytes
    ) {
        if (bytes == null)
            return;

        Arrays.fill(bytes, (byte) 0);
        this.lastWipedLineForTest = bytes;
    }

    // the queue mutation itself — package-private seam so tests can
    // inject an enqueue failure and prove the converted byte[] is
    // wiped on that path too; MUST be called under INPUT_LOCK
    void enqueueSecretLine(
        byte[] secretLineBytes
    ) {
        PENDING_SECRET_LINES.add(secretLineBytes);
    }

    // live resolution of the c-05 max-length knob — the shared
    // configurations module is resolved at USE time (c-01 reload
    // rules); the absent-module default reproduces 1024 exactly, and a
    // misconfigured foreign value (< 1) falls back to the same
    // documented default rather than rejecting every secret
    private int resolveSecretInputMaxLength() {
        try {
            if (this.SECRET_MAX_LENGTH_SUPPLIER != null) {
                int supplied = this.SECRET_MAX_LENGTH_SUPPLIER.getAsInt();
                return supplied >= 1 ? supplied : DEFAULT_SECRET_INPUT_MAX_LENGTH;
            }

            RuntimeResilienceConfigurationsModule configurations =
                ModuleManager.getRuntimeResilienceConfigurations();

            if (configurations != null
                && configurations.RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH >= 1)
                return configurations.RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the terminal secret input max length.", e);
        }

        return DEFAULT_SECRET_INPUT_MAX_LENGTH;
    }

    // lifecycle mirror read for the TERMINATED/FAILED reject — the
    // injected supplier wins (tests); production reads the a-01
    // volatile mirror (cheap, lock-free, divergence bound documented
    // on the mirror field)
    private CoreLifecycleState resolveCoreLifecycleState() {
        try {
            if (this.LIFECYCLE_STATE_SUPPLIER != null) {
                CoreLifecycleState supplied = this.LIFECYCLE_STATE_SUPPLIER.get();
                return supplied == null ? CoreLifecycleState.NOT_STARTED : supplied;
            }

            CoreLifecycleState mirrored = ModuleManager.getCoreLifecycleState();
            return mirrored == null ? CoreLifecycleState.NOT_STARTED : mirrored;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the core lifecycle state for secret input.", e);
            // fail closed on the secret lane: an unreadable lifecycle
            // mirror must not admit post-terminal secret material —
            // TERMINATED is the conservative reject state
            return CoreLifecycleState.TERMINATED;
        }
    }

    // TEST SUPPORT (package-private): live references into the pending
    // queues so tests can assert wipe-on-consume/clear/close; the
    // arrays are dead queue entries once the call returns — inspecting
    // them never affects production behavior
    byte[] fetchQueuedLineForTest(
        boolean secretQueue,
        int index
    ) {
        LinkedList<byte[]> queue = secretQueue ? PENDING_SECRET_LINES : PENDING_LINES;
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    int fetchQueuedLineCountForTest(
        boolean secretQueue
    ) {
        return (secretQueue ? PENDING_SECRET_LINES : PENDING_LINES).size();
    }

    // the last byte[] zeroed by the consume/clear/close paths — lets
    // tests prove a fully-consumed secret line was wiped (the array is
    // dead after the wipe; retaining the reference is harmless because
    // it is all zeros)
    private byte[] lastWipedLineForTest;

    byte[] fetchLastWipedLineForTest() {
        return this.lastWipedLineForTest;
    }
}
