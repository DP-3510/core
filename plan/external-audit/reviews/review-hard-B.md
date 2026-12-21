# Review: hard-B + hard-B2 — terminal field visibility, interruptible-stream shared-state eviction, daemon-default flip

**Verdict: PASS** — all claimed changes verified against source; the value-checked eviction is sound, the daemon flip is consistent across all three thread factories with explicit opt-outs preserved, the out-of-lane `ModuleManager.java` edit is the file's only change, tests are deterministic, and the full suite is green (1216/0/0). One behavioral trade-off (JVM can now exit while the terminal runs) is user-approved and correctly documented.

## Scope reviewed

- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` (volatile fields :39-46, ctors :49-80, `setConsoleController` :99-103, `start`/`stop`/`stopAndWait`/`processing` :245-392)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/InterruptibleInputStreamModule.java` (SHARED_STATES :29, fetchOrCreateState :156-169, dead-pump paths :224-258, `evictDeadState` :265-267, `reopen`/`close` :134-153)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (`initTerminal()` :924-945 — `git diff` shows exactly ONE hunk, +4/-1, no sibling edits)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapter.java` (`worker.setDaemon(true)` :167-172, join/interrupt paths :174-196, `interrupt()` :236-254)
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` (`daemonThreads` flag → `commandThread.setDaemon` :119; no-arg ctor `this(false)` :29-31)
- `core/src/main/java/io/github/dp3510/core/core/CoreBootstrapModule.java` (:36-41 production path `initTerminal()` → `getTerminal().start()`)
- Tests: `TerminalModuleTest` (new :420-455 daemon test, :489-538 publication test, `findThreadByName` :607-615), `InterruptibleInputStreamModuleTest` (new :64-85 helpers, :378-427 two tests), `TerminalProgressCommandAdapterTest` (new :93-116)
- Docs: `docs/core/terminal/README.md`, `docs/core/terminal/TerminalProgress.md`, `docs/operations/known-issues.md`

## hard-B claim 1 — volatile terminal fields: VERIFIED

- `consoleController`, `terminalEnabled`, `terminalThread`, `terminalScanner` are all `volatile` (TerminalModule.java:42-45); `terminalInputStream` (:46) stays non-volatile — it is written only inside `synchronized start()` (:275) and read only inside `synchronized stop()` (:304), both under the `this` monitor, so publication is already safe.
- Cross-thread reads in `processing()` are safe: `terminalScanner` is copied once into a local (:360) before the loop; `consoleController` is re-read each iteration (:369) — volatile read sees the latest write; `terminalEnabled` gates the loop (:367) — volatile. `stopAndWait` reads `terminalThread` (:329) — volatile.
- `setConsoleController` (:99-103) left unsynchronized is sound: it performs a single volatile-field write with no compound state, so a monitor would add nothing. Publication test hammers 2000 swaps against a reader asserting no stale-null read.

## hard-B claim 2 — `evictDeadState` value-checked remove: VERIFIED

- `SHARED_STATES.remove(INPUT_STREAM, STATE)` (:266) is the two-arg value-checked `Map.remove` on the `Collections.synchronizedMap`-wrapped `IdentityHashMap` — it can only remove the entry if the map still maps the key to *this* state object.
- Ordering argument: a newer state `S2` for the same source can only be created by `fetchOrCreateState` after `SHARED_STATES.get` returns null, i.e. after `S1`'s remove has already committed. Even under any interleaving, the value check makes evicting `S2` impossible. A late/duplicate `evictDeadState` from `S1` cannot touch `S2`.
- Dead-pump call sites: `markEndOfStreamReached` (:231) and `storeReadFailure` (:253) both call `evictDeadState()` after releasing `STATE.LOCK` — correct placement (removal must not hold the state lock; `SHARED_STATES` has its own monitor).
- `reopen()`/`close()` semantics preserved: `reopen()` (:142-153) re-arms `endOfStream`/`readFailure` and restarts the pump off the wrapper's held `STATE` reference, never the map — eviction does not brick existing wrappers (pinned by `testDeadStreamStateIsEvictedFromSharedStates` asserting `reopen()` still returns -1, and the pre-existing reopen tests).
- `close()` intentionally does NOT evict — session close must keep the shared pump + buffered bytes for the next session per the class contract (:17-23). Verified unchanged.
- Leak-path audit: `SHARED_STATES.put` has exactly ONE site (:164, inside `fetchOrCreateState`). Every dead-pump transition (EOF, stored failure) now evicts. The only retained entries are states with a LIVE pump blocked on `read()` of a never-EOF source — that is the documented shared-state contract, bounded by the number of live underlying streams, not by open/close cycles. `testSharedStatesDoNotGrowAcrossOpenCloseCycles` (20 cycles → map back to baseline, 5 s drain bound) pins this.

## hard-B2 claim — daemon-default flip: VERIFIED

- `TerminalModule()` no-arg ctor: `this(false)` → `this(true)` (:53-55) with an accurate comment documenting `daemonThread=false`/`initTerminal(false)` opt-out.
- `ModuleManager.initTerminal()`: `initTerminal(false)` → `initTerminal(true)` (:930-931) — confirmed this is THE production default path (`CoreBootstrapModule.start()` :36 → `initTerminal()` → `getTerminal().start()`). Explicit-arg overload `initTerminal(boolean)` (:934-945) unchanged; `new TerminalModule(boolean)` and `TerminalModule(boolean, controller)` unchanged — opt-outs fully preserved.
- `git diff` on `ModuleManager.java`: single hunk, +4/-1, ONLY the `initTerminal()` change + comment — no sibling-lane edits in that file. Out-of-lane flag acknowledged; edit is minimal and justified.
- Side effect — `terminal-command-<name>` threads: `TerminalModule(boolean)` passes `daemonThread` into `new TerminalCommandControllerModule(daemonThread)` (:61, :70), and the controller applies it at :119. Under the new default, command threads are daemon too — consistent (a command thread spawned by a daemon loop must not pin exit either), and under explicit `false` both stay non-daemon. Note: `TerminalCommandControllerModule()`'s own no-arg ctor remains `this(false)` — only reachable when a host injects a bare controller via `TerminalModule(boolean, controller)`; the daemon flag then belongs to the injected controller, which is correct ownership.
- `terminal-progress-task-<name>` worker: `worker.setDaemon(true)` (:171) after `setName`; the adapter itself joins the worker in a `join()`/interrupt loop (:180-191) and `interrupt()` targets `taskThread` (:246-247), so daemon status cannot orphan a running task's lifecycle — join and interrupt are daemon-agnostic. If the JVM exits mid-task the worker dies with it — the approved trade-off.
- JVM-exit dependence: shutdown goes through `ShutdownControllerModule`/`$ terminate` → `System.exit(0)`; nothing in `CoreStarterModule`/bootstrap depends on `terminal-thread` being non-daemon to complete a legitimate shutdown. The residual (a host whose ONLY non-daemon thread was `terminal-thread` can now exit while the terminal runs) is the user-approved trade-off, documented in `docs/core/terminal/README.md` (:5, :25-26, :34) and `docs/operations/known-issues.md` (:51-54). `TerminalCommandControllerModuleTest`, `InterruptibleInputStreamModuleTest` and all `new TerminalModule()` test usages remain green — no prior test pinned `daemon=false`.
- `interruptible-input-reader` pump threads were already `setDaemon(true)` (:184) — unchanged.

## Tests — deterministic

- `testTerminalThreadIsDaemonByDefaultAndHonorsExplicitOptOut`: starts default + `false` modules against a piped `System.in`, finds live `terminal-thread` by name, asserts daemon/non-daemon, `stopAndWait(2000)` both, restores `System.in` and stops in `finally`. Deterministic; INFO note: `findThreadByName` scans all live threads, so a leaked `terminal-thread` from another test could theoretically alias — no such leak exists today (suite green, all terminal tests stop their modules).
- `testSetConsoleControllerIsSafelyPublishedAcrossThreads`: publication + 2000-swap hammer + bounded `join(2000)`; without `volatile` the reader can observe stale null — reasonable smoke pin, deterministic pass with the fix.
- `testDeadStreamStateIsEvictedFromSharedStates`: piped stream → EOF → `awaitSharedStateEviction(2000)` polling the reflected `SHARED_STATES` → `reopen()` still -1. Pump EOF is prompt; 2 s bound is generous. Deterministic.
- `testSharedStatesDoNotGrowAcrossOpenCloseCycles`: 20 ByteArrayInputStream cycles, 5 s drain bound on async pump EOF — generous bound, deterministic.
- `testProgressTaskWorkerRunsOnDaemonThread`: worker reads `Thread.currentThread().isDaemon()` on itself; `waitForActiveCommand(3000)` bounds the wait. Deterministic.

## Verification runs (this review)

- `mvn -B -ntp -f core/pom.xml test -Dtest='*Terminal*,*Interruptible*'` → BUILD SUCCESS, **Tests run: 257, Failures: 0, Errors: 0** (10.3 s). testCompile clean — the sibling-flagged `NetworkRequestFailureClassificationTest` ctor issue is resolved; no residual compile break.
- `mvn -B -ntp -f core/pom.xml test` (full) → BUILD SUCCESS, **Tests run: 1216, Failures: 0, Errors: 0, Skipped: 0** (44.9 s, first attempt — no sibling flake).
- `bash tools/docs/check-docs.sh` → GREEN (485 files, markdownlint 0 issues, links OK, mermaid OK, freshness OK).

## Findings / residuals

- No defects found. INFO-level notes only:
  1. Behavioral change (approved): `terminal-thread`, `terminal-command-*`, and `terminal-progress-task-*` are now daemon by default; a host relying on the terminal thread to keep the JVM alive must opt out via `initTerminal(false)` / `new TerminalModule(false)` — documented.
  2. `TerminalCommandControllerModule()` no-arg ctor still defaults `daemonThreads=false`; only reachable via injected-controller ctor — correct as-is, noted for completeness.
  3. `findThreadByName` name-scan in the new daemon test is mildly ambient (any live `terminal-thread` matches); currently safe since all tests stop their terminals.
