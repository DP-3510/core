# Review — step C10 (InterruptibleInputStream EOF/close rewrite)

- Step: C10 — rewrite `InterruptibleInputStream` so EOF surfaces as `-1` (bug: `read()` polled `available()<1` forever), `close()` unblocks pending reads, `reopen()` restarts the session, buffered bytes survive reopen.
- Stage: impl review, round 1. Date: 2026-12-15. Reviewer: independent (did not write the code).
- Scope reviewed: `git diff core/src/main/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStream.java` + new `core/src/test/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStreamTest.java` only.

## Verdict: APPROVED (round 2, 2026-12-15)

Round-1 verdict was CHANGES_REQUESTED (B1 byte theft, B2 dead reopen, N1 available() lag). The implementer redesigned the class around a per-underlying-stream `SharedInputState`; round-2 review below verifies the redesign. Round-1 findings and evidence are preserved underneath for history.

---

# Round 2 — redesign review (SharedInputState per underlying stream)

- Stage: impl review, round 2. Date: 2026-12-15. Reviewer: independent (did not write the code).
- Scope reviewed: full post-change `InterruptibleInputStream.java` (299 lines, read end-to-end), `InterruptibleInputStreamTest.java` (11 tests), `TerminalInputStream.java` diff + `available()` call sites, `Terminal.java` start/stop wiring.
- Reviewer-produced verification: `mvn -B -ntp -f core/pom.xml test -Dtest='InterruptibleInputStreamTest,TerminalInputStreamTest,TerminalTest'` → 29 tests, 0 failures; full `mvn -B -ntp -f core/pom.xml test` → **Tests run: 594, Failures: 0, Errors: 0 — BUILD SUCCESS** (matches the claimed 594 baseline).

## Verdict: APPROVED

## Round-1 findings — resolution verified

### B1 (byte theft via lingering reader) — FIXED by construction

The redesign eliminates the theft vector rather than patching it: `SHARED_STATES` (`Collections.synchronizedMap(new IdentityHashMap<>())`, line 29) maps each underlying `InputStream` to one `SharedInputState` holding `LOCK`, the 8192-byte ring buffer, `endOfStream`, `readFailure`, and `pumpThread`. `fetchOrCreateState` (lines 156-169) runs the get-or-create under `synchronized (SHARED_STATES)`, so exactly one state — and therefore at most one pump — exists per underlying stream.

Single-pump invariant verified:

- `ensurePumpStarted()` (lines 173-186) is only invoked under `STATE.LOCK` and returns early when `pumpThread != null`. The thread is assigned to `pumpThread` and `start()`ed inside the same critical section, so two callers cannot both observe null.
- `pumpThread` is nulled only inside `markEndOfStreamReached()` / `storeReadFailure()` (lines 224-254), both under `STATE.LOCK`, and each is immediately followed by `return` in `readInput()` — the dying thread performs no further underlying reads, so a `reopen()`-spawned replacement pump can never overlap a live consumer.
- A pump parked in the underlying `read()` or parked in `appendReadByte()`'s full-buffer wait keeps `pumpThread` non-null, so no second pump can be started while it lives.
- `close()` now only flips the session-local `closed` flag (lines 134-139); it cannot reach the shared pump, but it no longer needs to — the pump's bytes land in the *shared* buffer, and a closed session's `read()` returns `-1` before touching the buffer (lines 56-57). No session can steal because there is only one consumer and closed sessions never drain.

The round-1 repro scenario is now covered by `testClosedSessionDoesNotStealBytesFromSharedStream` (test lines 248-292): two wrappers on one `PipedInputStream`, first closed with a pending read, second receives `'X'` and `'Y'` intact.

### B2 (`reopen()` not clearing terminal state) — FIXED

`reopen()` (lines 142-153) clears `closed`, `STATE.endOfStream`, and `STATE.readFailure` under `STATE.LOCK`, then calls `ensurePumpStarted()`:

- Dead-pump restart: since `pumpThread` is nulled under the same lock that guards the flags, `reopen()` either reuses a live pump or starts a fresh one — no window where flags say "dead" but a corpse thread is referenced.
- EOF re-detection: a restarted pump re-reads the underlying stream; `testReopenAfterEndOfStreamKeepsReturningMinusOne` proves a `ByteArrayInputStream` at EOF re-surfaces `-1` promptly instead of hanging on cleared flags.
- Failure recovery: `testReopenClearsStoredFailureAndDeliversBufferedBytes` uses `FailThenDataInputStream` (fails first `read()`, then serves `"hi"` + EOF) to prove the stored `IOException` is cleared and a new pump delivers bytes.
- `Terminal.start()` plain-wrap path (`Terminal.java:189`) still creates a new wrapper per start over `System.in`, but `fetchOrCreateState` returns the same `SharedInputState`, so start/stop cycles share one pump and buffered bytes survive — the old theft scenario is gone.

### N1 (`available()` semantics) — ADDRESSED

`available()` (lines 114-129) returns `bufferSize + INPUT_STREAM.available()` — buffered count plus a non-blocking probe of the shared source — restoring pre-rewrite semantics on top of the pump buffer. Callers in `TerminalInputStream` (`processEscapeSequence` :352/:359, `skipSequenceTail` :386, `readMultiByteChar` :399) compile unchanged since the method already declares `throws IOException`; the 594-test build confirms.

## New-risk audit (all checked, none blocking)

- **Two pumps / races**: none found. All `pumpThread` transitions and flag mutations are serialized on `STATE.LOCK`; waits are timed 50 ms polls (`waitForInput`, line 256) so no lost-wakeup deadlock exists.
- **`readFailure` drain order**: `read()` delivers buffered bytes (lines 60-68) *before* throwing the stored failure (line 70-71) — fixes round-1 N2 as well.
- **`close()` then `reopen()`**: buffered bytes are delivered (closed sessions return `-1` without draining; reopen re-arms). Covered by `testReopenRestoresReadingAfterClose`.
- **Interrupt path**: consumer-side `InterruptedIOException` preserved via `waitForInput()`; the pump thread is never interrupted by design, so a pump-side `InterruptedIOException` cannot be stored as `readFailure` in practice.
- **Pump parked on full buffer with zero open sessions**: the pump is a daemon and parks in `appendReadByte`'s timed wait; a later `reopen()`/read drains the buffer and `notifyAll()` resumes it. Bounded (one thread per underlying stream) — acceptable.
- **`SHARED_STATES` growth**: entries are never removed and hold strong references to wrapped streams — technically unbounded, practically bounded (one `System.in`, a handful of pipes per JVM). Worth a `WeakHashMap`-style revisit only if many distinct streams are ever wrapped; non-blocking.
- **Multi-open-session semantics**: two simultaneously open wrappers now share one byte stream and race for buffer bytes. This matches the single-source reality (one `System.in`) and `Terminal` only ever runs one session; accepted.
- **Error (non-`Exception`) escape from `readInput()`**: an `Error` would kill the pump without nulling `pumpThread`, bricking the state. Same exposure class as before; JVM-fatal conditions only. Non-blocking.

## Non-blocking observations (carried/updated)

- N3 persists: `storeReadFailure` still has an empty `catch (Exception e) {}` (lines 251-253) — harmless silent swallow; a comment would suffice.
- N4 resolved differently: the pump is intentionally *not* bound to session `closed` (shared state), so it no longer lingers per-session — at most one daemon pump per underlying stream exists for the JVM lifetime.
- Test quality: 11 tests; the 3 new regression tests map exactly to B1/B2; `awaitBufferedBytes` helper polls `available()` which also exercises the N1 path indirectly. Style conforms (anonymous `Runnable`, no lambdas, section comments, 4-space indent, `) {` on own line).

## Re-review requirement

Satisfied — this is the round-2 pass. Verdict flipped to APPROVED.

---
---

# Round 1 — original review (superseded)

- Stage: impl review, round 1. Date: 2026-12-15. Reviewer: independent (did not write the code).
- Scope reviewed: `git diff core/src/main/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStream.java` + new `core/src/test/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStreamTest.java` only.

## Verdict: CHANGES_REQUESTED (round 1)

## Evidence inspected (round 1)

- Full post-change file `core/src/main/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStream.java` (read end-to-end) and the complete `git diff`.
- New test file `InterruptibleInputStreamTest.java` (8 tests).
- Callers: `TerminalInputStream.java` (`available()` at lines 352, 359, 386, 399 inside `processEscapeSequence`/`skipSequenceTail`/`readMultiByteChar`; `read()`/`close()`/`reopen()` delegation), `Terminal.java` (`start()` lines 185-190 plain-wrap path creates a **new** `InterruptibleInputStream` per start; `stop()` closes it), `ConsoleController.java` (each instance builds a `TerminalInputStream` wrapping the shared `originalIn`).
- Reviewer-produced verification: `mvn -B -ntp -f core/pom.xml test -Dtest='InterruptibleInputStreamTest,TerminalInputStreamTest,TerminalTest'` → **BUILD SUCCESS, 26 tests, 0 failures** (TerminalTest 12, InterruptibleInputStreamTest 8, TerminalInputStreamTest 6). Matches the implementer's green claim for this subset.
- Reviewer-produced repro (scratch `/tmp/c10repro/Repro.java`, compiled against `core/target/classes`, repo untouched): two `InterruptibleInputStream` wrappers over one `PipedInputStream`; A read→blocked, `a.close()`, then B on same pipe, write `"XY"`. Result: **B's read thread stayed blocked; A's lingering reader stole byte `'X'` (88); `a.reopen()` then delivered the stolen byte.** Cross-session byte theft confirmed empirically.

## What works (verified)

- EOF bug fixed: reader thread does the blocking `INPUT_STREAM.read()`; `endOfStream` surfaces `-1` after buffered bytes drain. Test `testReadReturnsBytesThenEndOfStreamOnUnderlyingEof`, `testEmptyStreamReturnsEndOfStreamPromptly`, `testPipedStreamEndOfStreamSurfacesAsMinusOne` cover partial-buffer-drain-then-`-1` correctly.
- Thread-safety: `bufferHead/bufferSize/endOfStream/readFailure/readerThread` all mutated under `INPUT_LOCK`; every state change ends with `notifyAll()`; all waits are timed (`wait(50ms)` poll in `waitForInput`) so even a missed notify self-heals — no lost-wakeup deadlock.
- Lazy start: `ensureReaderStarted()` only fires from `read()`, `read(byte[],…)` (via `read()`), `available()`, `reopen()` — a wrapped-but-never-touched stream (phantom `ConsoleController` candidate discarded when `processing()` fails) spawns no thread. `TerminalInputStream.available()` does not delegate to `INPUT_STREAM.available()`, so discarded streams stay untouched. Single-wrapper double-reader impossible: `readerThread` is nulled only by the reader itself under `INPUT_LOCK`, and `ensureReaderStarted` re-checks under the same lock.
- `read(byte[],off,len)`: standard bounds checks (`NullPointerException`, `IndexOutOfBoundsException`), `length==0 → 0`, blocks for first byte via `read()`, then non-blocking buffer drain — preserves prior semantics.
- `InterruptedIOException` on consumer-thread interrupt preserved via `waitForInput()`; `close()` never closes the underlying stream (required — it is shared).
- `close()` correctly unblocks the *consumer* `read()` with `-1`; buffered bytes survive `close()`/`reopen()` (test `testReopenRestoresReadingAfterClose` proves it).
- Style: 4-space indent, anonymous `Runnable` (no lambdas per DP-3510 rules), section comments, `INPUT_LOCK`-guarded state — broadly conforms.

## Blocking findings

### B1. `close()` does not stop the reader thread's blocking read — a closed session steals the next byte from the shared underlying stream

`readInput()` blocks inside `INPUT_STREAM.read()` (`InterruptibleInputStream.java`, `readInput()` loop). `close()` only sets `closed=true` and notifies `INPUT_LOCK` — it cannot reach the reader, which is parked in the underlying stream's `read()`, not in `waitForInput()`. The reader exits only *after* that blocking read returns a byte: it then calls `appendReadByte()` **without checking `closed`**, buffers the byte, loops, sees `closed`, nulls `readerThread`, and dies. Net effect per close-with-pending-reader: exactly one byte is consumed from the shared source into a dead session's buffer.

This is not hypothetical — it is the designed usage:

- `Terminal.start()` plain-wrap path (`Terminal.java:189`) creates a **new** `InterruptibleInputStream(System.in)` on every start when no console controller installed (headless/simple mode — exactly where tests and CI run); `Terminal.stop()` closes it. Each start/stop cycle leaves a reader parked on `System.in`; the first byte typed afterward is eaten by the dead wrapper.
- Same for `ConsoleController`'s `TerminalInputStream` across stop/start: its `InterruptibleInputStream` reader stays blocked during the stopped window and eats one byte typed while stopped.

Empirical repro (above): after `a.close()`, B's session on the same pipe lost `'X'` to A's lingering reader; `a.reopen()` delivered the stolen byte. The code comment claims "it exits on close() so a discarded session cannot steal input from the next one" — that is only true for a *never-read* stream; a read-then-closed stream does steal. Old code had no background thread, so this is a regression, and it violates the step's own invariant ("close() unblocks read" is consumer-side only; the reader keeps consuming the shared source).

Requested change: ensure a closed session cannot consume from the shared underlying stream — e.g., have the reader discard (not buffer) a byte read after `closed` became true, and/or interrupt/join the reader on `close()`/`reopen()` boundaries, and/or reuse one `InterruptibleInputStream` instance per underlying stream across `Terminal.start()` cycles instead of wrapping anew each time. Whichever approach, add a regression test: two wrappers on one `PipedInputStream`, close the first after it has a pending blocked read, assert the second receives every byte.

### B2. `reopen()` does not reset `endOfStream` / `readFailure` — the "restart" is functionally dead after a failure or EOF

`reopen()` (`InterruptibleInputStream.java`) sets `closed=false` and calls `ensureReaderStarted()`, but leaves `endOfStream` and `readFailure` sticky:

- After `endOfStream=true`, every `read()` returns `-1` forever even though `reopen()` started (or would start) a fresh reader. For streams where `-1` was transient or the underlying source was replaced, reopen cannot recover.
- After `readFailure` is stored, `read()` throws it **before draining `bufferSize`** — bytes already buffered before the failure are stranded and never delivered — and every subsequent `read()` throws the same stored failure even though `reopen()` spawned a new reader that may be reading fine. The stream is permanently bricked while a live reader keeps consuming the shared source into an unreadable buffer.

Requested change: define and implement reopen semantics for terminal states — at minimum clear `readFailure` (and `endOfStream` if reopen is meant to re-arm the session) inside `reopen()` under `INPUT_LOCK`, and decide whether buffered bytes should drain before a stored failure is rethrown. Add tests for reopen-after-failure and reopen-after-EOF.

## Non-blocking observations

- N1. `available()` now returns only `bufferSize` (bytes already pulled by the reader thread), not `bufferSize + INPUT_STREAM.available()`. `TerminalInputStream`'s escape-sequence (`processEscapeSequence`, `skipSequenceTail`) and `readMultiByteChar` helpers gate on `available()`: a continuation byte sitting in the kernel/OS buffer but not yet appended by the reader thread yields `available()==0`, so `ESC` can be swallowed and `[`/`A` inserted as literals, or a UTF-8 continuation can be truncated into mojibake. The old code queried the underlying stream directly, so the race window was smaller. Window is narrow (reader-thread scheduling latency) and a similar race existed before, but consider `return bufferSize + INPUT_STREAM.available()` (non-blocking, restores old semantics plus buffered count) or document the accepted risk.
- N2. `read()` checks `readFailure != null` and throws before consuming buffered bytes (see B2) — even within a single session, bytes buffered before an underlying `IOException` are never delivered.
- N3. `storeReadFailure` wraps non-`IOException` failures and has an empty `catch (Exception e) {}` — silent swallow; harmless here but worth a comment or `ProcessingResult`-style note per repo conventions.
- N4. Reader thread is `daemon` and never interrupted; after `close()` it can linger blocked on the underlying stream until the next byte/EOF (see B1). Bounded (one per wrapper) but contributes to B1.
- N5. Test gaps relative to findings: no test for close-with-pending-reader + second wrapper (B1), reopen-after-EOF/failure (B2), or `available()` lag (N1). The 8 new tests are good for the covered paths.

## Re-review requirement

Yes — after B1/B2 fixes (and preferably N1 addressed or explicitly accepted), a second review pass is required.
