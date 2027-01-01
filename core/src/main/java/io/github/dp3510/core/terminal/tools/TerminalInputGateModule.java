package io.github.dp3510.core.terminal.tools;
// java
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalFrontendInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInputGateInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// P2 terminal INPUT GATE: the submission surface for non-stdin frontends
// (UI docks, embedded terminal panes). submitLine/submitSecret only
// ENQUEUE — the terminal thread drains the queues into the live input
// stream (drainPendingLines) and the secret lane (pollPendingSecret)
// inside its own await cycle, so every private semantic of typed input
// is preserved: continuation accumulation, the interactive-command
// guard, approval answers, the '$' escape hatch, the masked/char[]
// secret lane and session capture all run downstream of the injection
// point exactly as they do for stdin bytes.
//
// OVERFLOW POLICY: fail-fast. Lines beyond MAX_PENDING_LINES or
// MAX_LINE_BYTES and secrets beyond MAX_PENDING_SECRETS (or longer than
// MAX_LINE_BYTES chars) are rejected
// with an error ProcessingResult — nothing is silently dropped or
// evicted. clear() (stop()/session reset) wipes BOTH queues including
// secret char[] material.
//
// CONCURRENCY: submissions arrive from arbitrary frontend threads; the
// queues are guarded by LOCK. isSecretInputExpected()/hasActiveInput-
// Command() may run the active command's consumer callback and are
// therefore consulted OUTSIDE the monitor (T-0002 rule). drainPending-
// Lines/pollPendingSecret run on the terminal thread (or the approval-
// answer wait, which is also the terminal thread) and inject through
// the stream's own locks — the gate never holds LOCK across a stream
// call, so no lock-ordering cycle exists.
//
// ORDERING/RACE NOTES (declared residuals):
//  - a line queued BEFORE the secret flag rose is still delivered as a
//    normal line and is secret-routed downstream by the interactive
//    guard's isSecretInputExpected() check — identical to the typed-
//    input late-flag race;
//  - stdin bytes and gate bytes interleave at the byte-stream level on
//    simple (InterruptibleInputStreamModule) sessions: a partial
//    operator line suppresses injection for that cycle (hasPartialLine)
//    but bytes already inside the OS pipe are invisible to the ring
//    scan, so a sub-poll-interval stdin/gate interleave remains
//    possible — the same residual the typed path already has between
//    pump delivery and line assembly;
//  - the frontendId is attribution/diagnostics only (broadcast
//    semantics): it grants no priority, exclusivity or ordering.
public class TerminalInputGateModule implements LxTerminalInputGateInt {

    // VARIABLES
    private static final int MAX_PENDING_LINES = 64;
    private static final int MAX_LINE_BYTES = 8192;
    private static final int MAX_PENDING_SECRETS = 4;
    private static final String EXTERNAL_FRONTEND_ID = "external";

    private final LxCommandControllerInt COMMAND_CONTROLLER;

    private final Object LOCK;
    private final ArrayDeque<PendingTerminalLine> PENDING_LINES;
    private final ArrayDeque<PendingTerminalSecret> PENDING_SECRETS;

    // CONSTRUCTORS
    public TerminalInputGateModule(
        LxCommandControllerInt commandController
    ) {
        this.COMMAND_CONTROLLER = commandController;

        this.LOCK = new Object();
        this.PENDING_LINES = new ArrayDeque<>();
        this.PENDING_SECRETS = new ArrayDeque<>();
    }

    // GETTERS
    @Override
    public int fetchPendingLineCount() {
        synchronized (this.LOCK) {
            return this.PENDING_LINES.size();
        }
    }

    public int fetchPendingSecretCount() {
        synchronized (this.LOCK) {
            return this.PENDING_SECRETS.size();
        }
    }

    // IMPL (LxTerminalInputGateInt)
    @Override
    public ProcessingResult<Boolean> submitLine(
        String line,
        LxTerminalFrontendInt frontend
    ) {
        try {
            if (line == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [line] is null.");

            // the gate owns the terminator — an embedded break would
            // smuggle a second logical line through one submission
            if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal input gate line must not contain an embedded line break; the gate owns the terminator.");

            byte[] lineBytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
            if (lineBytes.length > MAX_LINE_BYTES)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal input gate line exceeds the bound [" + MAX_LINE_BYTES + " UTF-8 bytes].");

            String frontendId = resolveFrontendId(frontend);

            // secret routing decision runs OUTSIDE the gate monitor —
            // isSecretInputExpected() may invoke the active command's
            // fetchSecretInputExpected consumer callback (T-0002), which
            // must never execute under LOCK. '$'-prefix check uses
            // String.trim() parity with the terminal's trimmedLogical
            // Line.startsWith("$") — the escape hatch stays a normal line
            boolean dollarPrefixed = line.trim().startsWith("$");
            if (!dollarPrefixed
                && this.COMMAND_CONTROLLER != null
                && this.COMMAND_CONTROLLER.hasActiveInputCommand()
                && this.COMMAND_CONTROLLER.isSecretInputExpected()) {
                // mirrors the documented String residual fallback in
                // TerminalModule.processTerminalInput: a non-'$' line
                // submitted while a secret answer is pending is
                // secret-routed through the consume-and-destroy char[]
                // lane; the String residual is the same unavoidable JVM
                // erasure limit the typed path documents (c-07)
                char[] secretChars = line.toCharArray();
                try {
                    return enqueueSecretChars(secretChars, frontendId);
                }
                finally {
                    Arrays.fill(secretChars, '\0');
                }
            }

            boolean enqueued = false;
            synchronized (this.LOCK) {
                if (this.PENDING_LINES.size() < MAX_PENDING_LINES) {
                    this.PENDING_LINES.addLast(
                        new PendingTerminalLine(line, frontendId));
                    enqueued = true;
                }
            }

            if (!enqueued)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The terminal input gate line queue is full [" + MAX_PENDING_LINES + " pending lines]; the line was rejected.");

            return ProcessingResult.success(LogStatus.INFO,
                "The terminal input gate line was queued.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while submitting a terminal input gate line.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> submitSecret(
        char[] secretChars,
        LxTerminalFrontendInt frontend
    ) {
        try {
            if (secretChars == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [secretChars] is null.");

            if (secretChars.length == 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal input gate secret must not be empty.");

            if (secretChars.length > MAX_LINE_BYTES)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal input gate secret exceeds the bound [" + MAX_LINE_BYTES + " characters].");

            for (char secretChar : secretChars) {
                if (secretChar == '\n' || secretChar == '\r')
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Terminal input gate secret must not contain an embedded line break.");
            }

            if (this.COMMAND_CONTROLLER == null
                || !this.COMMAND_CONTROLLER.hasActiveInputCommand()
                || !this.COMMAND_CONTROLLER.isSecretInputExpected())
                return ProcessingResult.error(LogStatus.WARNING,
                    "Cannot submit terminal input gate secret because no active command expects secret input.");

            return enqueueSecretChars(secretChars, resolveFrontendId(frontend));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while submitting a terminal input gate secret.", e);
        }
        finally {
            // consume-and-destroy on EVERY exit — validation failures and
            // queue-full rejections wipe the caller's array exactly like
            // a successful enqueue (enqueueSecretChars wipes it too;
            // the double wipe is intentional belt-and-braces hygiene)
            if (secretChars != null)
                Arrays.fill(secretChars, '\0');
        }
    }

    // INTERNAL DRAIN (terminal thread)
    // Injects queued lines into the ACTIVE session stream, preserving
    // FIFO order: the head line is only dequeued after a successful
    // inject, and a busy/unsupported stream stops the drain so later
    // lines never overtake it. Returns the number of lines injected.
    public int drainPendingLines(
        InputStream activeStream
    ) {
        int injectedCount = 0;

        while (true) {
            PendingTerminalLine pendingLine;
            synchronized (this.LOCK) {
                pendingLine = this.PENDING_LINES.peekFirst();
            }

            if (pendingLine == null)
                break;

            ProcessingResult<Boolean> injectResult =
                injectPendingLine(activeStream, pendingLine);

            // success=false means BUSY (the stream asked the caller to
            // requeue) or UNSUPPORTED — either way the line stays queued
            // and later lines must not overtake it
            if (injectResult == null
                || !Boolean.TRUE.equals(injectResult.getSuccess()))
                break;

            synchronized (this.LOCK) {
                // defensive identity check: only clear() could have
                // removed the head concurrently, and a cleared line is
                // never injected into a NEW session
                if (this.PENDING_LINES.peekFirst() != pendingLine)
                    continue;

                this.PENDING_LINES.pollFirst();
            }

            injectedCount++;
        }

        return injectedCount;
    }

    // polls ONE queued secret answer for the secret lane; the returned
    // array is caller-owned — writeSecretCommandInput consumes-and-
    // destroys it exactly like a masked-lane readSecret result
    public char[] pollPendingSecret() {
        synchronized (this.LOCK) {
            PendingTerminalSecret secret = this.PENDING_SECRETS.pollFirst();
            return secret == null ? null : secret.CHARS;
        }
    }

    // wipes queued secret answers WITHOUT touching pending lines — used
    // when the secret flag dropped before the answer could be delivered
    // so a stale secret can never answer a LATER unrelated prompt
    public void discardPendingSecrets() {
        synchronized (this.LOCK) {
            for (PendingTerminalSecret secret : this.PENDING_SECRETS)
                Arrays.fill(secret.CHARS, '\0');

            this.PENDING_SECRETS.clear();
        }
    }

    // session reset (stop()/start()): wipes BOTH queues —
    // pending lines are dropped (a dead session must not replay them)
    // and queued secret material is zeroed before the deque is cleared
    public void clear() {
        synchronized (this.LOCK) {
            for (PendingTerminalSecret secret : this.PENDING_SECRETS)
                Arrays.fill(secret.CHARS, '\0');

            this.PENDING_SECRETS.clear();
            this.PENDING_LINES.clear();
        }
    }

    // TOOLS
    private ProcessingResult<Boolean> enqueueSecretChars(
        char[] secretChars,
        String frontendId
    ) {
        boolean enqueued = false;

        synchronized (this.LOCK) {
            if (this.PENDING_SECRETS.size() < MAX_PENDING_SECRETS) {
                // the queue owns a COPY — the caller's array is wiped
                // below on every path, so the queued material can never
                // alias caller-residual secret bytes
                this.PENDING_SECRETS.addLast(new PendingTerminalSecret(
                    Arrays.copyOf(secretChars, secretChars.length),
                    frontendId));
                enqueued = true;
            }
        }

        Arrays.fill(secretChars, '\0');

        if (!enqueued)
            return ProcessingResult.error(LogStatus.ERROR,
                "The terminal input gate secret queue is full [" + MAX_PENDING_SECRETS + " pending secrets]; the secret was rejected.");

        return ProcessingResult.success(LogStatus.INFO,
            "The terminal input gate secret was queued.", true);
    }

    private ProcessingResult<Boolean> injectPendingLine(
        InputStream activeStream,
        PendingTerminalLine pendingLine
    ) {
        try {
            if (activeStream instanceof TerminalInputStreamModule)
                return ((TerminalInputStreamModule) activeStream)
                    .injectExternalLine(pendingLine.LINE);

            if (activeStream instanceof InterruptibleInputStreamModule) {
                InterruptibleInputStreamModule interruptible =
                    (InterruptibleInputStreamModule) activeStream;

                // a partial operator line in the ring would merge with
                // the injected bytes — stay queued until it completes
                // (OS-pipe residual documented on the class comment).
                // An unconsumed complete line also holds the queue: the
                // ring outlives the session, so at most ONE injected line
                // may sit there beyond the reach of clear(). Busy results
                // are quiet — this is retried every poll cycle
                if (interruptible.hasPartialLine()
                    || interruptible.hasCompleteLine())
                    return ProcessingResult.errorWithoutOutput(LogStatus.INFO,
                        "Terminal input gate line remains queued: the input stream is busy.");

                byte[] lineBytes = (pendingLine.LINE + "\n")
                    .getBytes(StandardCharsets.UTF_8);
                return interruptible.injectInputBytes(lineBytes, 0, lineBytes.length);
            }

            return ProcessingResult.error(LogStatus.WARNING,
                "Terminal input gate line remains queued: the active input stream does not support gate injection.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while injecting a terminal input gate line.", e);
        }
    }

    private static String resolveFrontendId(
        LxTerminalFrontendInt frontend
    ) {
        try {
            if (frontend == null)
                return EXTERNAL_FRONTEND_ID;

            String frontendId = frontend.getFrontendId();
            return frontendId == null || frontendId.isBlank()
                ? EXTERNAL_FRONTEND_ID
                : frontendId;
        }
        catch (Exception e) {
            return EXTERNAL_FRONTEND_ID;
        }
    }

    // QUEUE ELEMENTS
    private static class PendingTerminalLine {
        final String LINE;
        final String FRONTEND_ID;

        PendingTerminalLine(
            String line,
            String frontendId
        ) {
            this.LINE = line;
            this.FRONTEND_ID = frontendId;
        }
    }

    private static class PendingTerminalSecret {
        final char[] CHARS;
        final String FRONTEND_ID;

        PendingTerminalSecret(
            char[] chars,
            String frontendId
        ) {
            this.CHARS = chars;
            this.FRONTEND_ID = frontendId;
        }
    }
}
