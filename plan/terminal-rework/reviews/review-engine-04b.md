# Review — engine-04b (implementation, round 1)

- Step: engine-04b — TerminalCommandControllerModule rework +
  TerminalProgressCommandAdapter migration + AdapterTest rewrite (R6)
- Stage: implementation review
- Date: 2026-12-22
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

Direct inspection (all line numbers refer to the working-tree files):

- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` (625 lines, full read)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapter.java` (368 lines, full read)
- `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java` (538 lines, full read)
- `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandControllerInt.java` (contract surface, full read)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalChainExecutorModule.java` (`ChainSegmentOutcomeInt`, lines ~585–660)
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCommandInvocation.java` (`EMPTY` → `"programmatic"` confirmed, lines 33–44)
- `core/src/main/java/io/github/dp3510/core/modules/TerminalConfigurationsModule.java` (`TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` field exists, lines 25/38/52/62)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (`setScanner`/`getModule`/`emitModuleEvent`, lines ~530, ~700)
- `plan/terminal-rework/sections/command-contract.md` §1.7 (lines 311–373), `sections/command-line-engine.md` engine-04b entry (lines 428–434), `STATUS.md` engine-04b notes (lines 939–985)
- `git show HEAD:.../TerminalCommandControllerModule.java` (pre-rework baseline for lock/Scanner comparison)

Verification produced by this reviewer:

- `javac -nowarn -proc:none` (tools.jackson 3.3.1 jars on cp,
  `-sourcepath core/src/main/java`) on the two touched main files →
  **clean**; emitted `TerminalCommandControllerModule*.class` and
  `terminal/tools/*Adapter*.class`; zero diagnostics attributed to the
  touched files (remaining errors are all in other steps' mid-rework
  files — TerminalModule, available_commands, setters, builders —
  expected per plan R7).
- Same for `TerminalProgressCommandAdapterTest.java` (+ test sourcepath,
  junit-jupiter-api 5.13.1) → **clean**, zero diagnostics on the test or
  its helpers (`TestSupport`, `RecordingTerminalProgressRendererResolver`).

## Acceptance criteria check

| # | Criterion | Result |
|---|-----------|--------|
| 1 | `startCommand` → `data==true` on start; dedicated threads; Scanner only for interactive | PASS — lines 293–347; thread name `terminal-command-<name>`; `fetchInteractiveInput()` resolved outside monitors (262–270), throwing override degrades to interactive; `COMMAND_INPUT_STREAM.clear()` + `ModuleManager.setScanner(new Scanner(...))` only under `if (interactive)` (302–309); start-failure rollback removes tracker entry and clears slot (320–337) |
| 2 | Pinned await lifecycle | PASS with one defect — see F1 |
| 3 | Store-then-signal ordering | PASS — outcome stored in `executeCommand` `finally` (592–597) before thread termination; `join()` HB + `TRACKER_LOCK` HB guarantee visibility; `null` outcome (double-failure path) legitimately stores nothing, documented (565–568) |
| 4 | `ChainSegmentOutcomeInt` + single-consumer `fetchSegmentOutcome` | PASS — implemented on the module (70–71, 437–458); `COMMAND_OUTCOMES.remove` under `TRACKER_LOCK`; executor `instanceof` resolution (TerminalChainExecutorModule:591) now finds it |
| 5 | Unconditional `interrupt()` | PASS — `threadToInterrupt.interrupt()` at 485 precedes the hook; null/thrown/failed hook still reports interruption requested (491–505) |
| 6 | Lock discipline | PASS on nesting/order — only `COMMAND_LOCK → TRACKER_LOCK`, never reversed; no ProcessingResult/callbacks inside monitors on hot paths — see O2 for a cold-path deviation |
| 7 | Adapter new contract | PASS — `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>` truthful (data=true only on clean completion; interruption→WARNING/false; task failure→ERROR/false); `interrupt()` override (294–313); `fetchInteractiveInput()` default `true` with explicit javadoc rationale (25–32) preserving `$ interrupt` reachability |
| 8 | AdapterTest rewritten | PASS — all dispatches via `invocationFor(id, name)`; direct `processing(EMPTY)` calls assert the truthful contract; covers completion/failure/interrupt/red-frame/step-mode/invalid-input/hook/repeat/overlap/worker-Error paths |
| 9 | Style + §3 thread-safety | PASS — `ProcessingResult` boundary discipline, volatile run flags, daemon worker, interrupt-flag restore (274–275), bounded structures |

## Findings

### F1 — BLOCKING: `awaitCommandCompletion` consume-handoff race can report `false` after a completed-within-timeout join

`TerminalCommandControllerModule.java:391–420`.

After `commandThread.join(...)` returns and `completed == true`, the
method releases `AWAIT_IN_FLIGHT` in the `finally` (400–404) and only
then re-acquires `TRACKER_LOCK` to consume the retained entry
(409–420). In that gap a second awaiter on the SAME invocationId can:

1. see no `AWAIT_IN_FLIGHT`/`AWAIT_CONSUMED` entry,
2. fetch the (now dead) thread from `TRACKED_COMMANDS`,
3. `join` returns instantly, `completed == true`,
4. remove the `TRACKED_COMMANDS` entry, add `AWAIT_CONSUMED`, return `true`.

The first awaiter — which actually waited and whose join DID complete
within `timeoutMs` — then finds `TRACKED_COMMANDS.get(id) !=
commandThread`, skips the consume branch and returns `false`. Per the
interface contract (`LxCommandControllerInt.java:96–100`), `true` is
owed "when the dispatch completed within the timeout"; the chain
executor maps `false` to `&&`-failure, so this misreports a successful
dispatch as a segment failure.

Reachability note (honest scoping): the current sole consumer
(`TerminalChainExecutorModule`) awaits each invocationId exactly once
and sequentially, so this needs two concurrent awaits on one id — an
API-level race the contract's SINGLE-AWAITER clause explicitly
contemplates ("a second await on the same id returns immediately"). The
window is nanoseconds-wide but real, and §3 makes race-safety
mandatory; the pinned lifecycle is this step's core deliverable.

Suggested direction (implementer's choice): make the post-join consume
atomic with respect to the in-flight marker — e.g. keep the id in
`AWAIT_IN_FLIGHT` until the consume decision, or in the final
`TRACKER_LOCK` block treat `AWAIT_CONSUMED.contains(invocationId)` (or
a missing entry after a successful join) as completed. A regression
test with two threads awaiting one id should pin the behavior.

### Non-blocking observations

- **O1 — `AWAIT_IN_FLIGHT` is the only unbounded tracker structure**
  (line 388 uses raw `Set.add`, not `addBoundedId`). Entries are removed
  in `finally`, so residency is O(concurrent awaiters), not O(history) —
  acceptable, but worth a comment since every sibling structure is
  explicitly bounded.
- **O2 — cold-path `ProcessingResult` construction inside `TRACKER_LOCK`.**
  `resolveTrackerMaxEntries()` is evaluated inside the
  `synchronized (TRACKER_LOCK)` blocks at lines 312–315, 414–415 and
  593–596; its `catch` path calls `ProcessingResult.error(...)`
  (191–194), and `ProcessingResult` construction performs logging I/O
  (`ProcessingResult.java` javadoc: "construction performs I/O through
  the logging sinks"). This contradicts the module's own stated
  invariant ("No ProcessingResult is constructed inside either
  monitor", lines 284–286) — only on the exceptional path
  (`ModuleManager.getModule` throwing). Cheap fix: hoist the
  `resolveTrackerMaxEntries()` call above the synchronized blocks.
- **O3 — `ModuleManager.setScanner(new Scanner(...))` inside
  `COMMAND_LOCK`** (304) also emits a module event (logging) inside the
  monitor. Verified this is PRE-EXISTING behavior (old file line ~123
  did the same inside `synchronized (COMMAND_LOCK)`), so not a new
  deviation — noted for completeness only.
- **O4 — `waitForActiveCommand`/`hasActiveInputCommand` slot clearing is
  race-safe**: the `activeInputCommandThread == Thread.currentThread()`
  identity check (601) prevents a finishing command's `finally` from
  clobbering a successor's slot. Verified correct; no action.

## Re-review requirement

One more review pass required after F1 is fixed (the fix is localized
to `awaitCommandCompletion`; O2 may ride along). O1–O4 need no
re-review.

---

# Review — engine-04b (implementation, round 2 — F1/O2 fix verification)

- Step: engine-04b — TerminalCommandControllerModule rework +
  TerminalProgressCommandAdapter migration + AdapterTest rewrite (R6)
- Stage: implementation re-review (fix cycle 1)
- Date: 2026-12-22
- Verdict: **APPROVED**

## Evidence inspected

Direct inspection of the fixed working-tree files:

- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java`
  — `awaitCommandCompletion` (lines 364–457), marker lifecycle, all
  `TRACKER_LOCK`/`COMMAND_LOCK` sites, `resolveTrackerMaxEntries`
  (185–200) and its three call sites (281–283, 434, 626–630),
  `executeCommand` outcome store (613–644).
- `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java`
  — new `testConcurrentAwaitersOnSameInvocationKeepSingleAwaiterContract`
  (lines 520–596) plus helpers (`invocationFor`, `TestSupport`).
- `plan/terminal-rework/sections/command-line-engine.md` engine-04b
  entry (touches domain) and `sections/command-contract.md` §1.7
  (lines 311–373) for contract re-check.
- `plan/terminal-rework/STATUS.md` fix-cycle-1 notes (lines 1038–1072).

Verification produced by this reviewer (own evidence, not reused):

- `javac -nowarn -proc:none` on `TerminalProgressCommandAdapterTest.java`
  (tools.jackson 3.3.1 + junit-jupiter-api cp, main+test sourcepath) →
  **zero diagnostics on any engine-04b file**; remaining errors are
  exclusively other steps' mid-rework files (cmd-01..05 `available_commands`,
  `CommandSetterModule`, `SslSetterModule`, `TerminalModule`, plus
  okhttp-missing `TrustEveryOneHttpClientImpl` on the hand-built cp) —
  consistent with ruling R7 deferred consolidated gate.
- Compiled the needed main+test closure into `/tmp/cls` (stub
  `TerminalModule` FQN-only class for `ModuleManagerModule` linkage —
  real file is mid-rework by another step and is never instantiated on
  the exercised path) and ran the test class via
  `junit-platform-launcher` 6.1.3: **`testConcurrentAwaitersOnSameInvocationKeepSingleAwaiterContract` PASS**,
  and the **full `TerminalProgressCommandAdapterTest` class 15/15 PASS**
  (initial NoClassDefFound/assertion failures were my incomplete
  classpath — resolved by compiling
  `NestedTerminalProgressSessionRendererModule`; all green on re-run).

## Round-1 finding verification

### F1 — consume-handoff race: CLOSED

New `awaitCommandCompletion` structure (364–457):

1. Under `TRACKER_LOCK` (379–398): reject if `AWAIT_IN_FLIGHT` (382),
   short-circuit `true` if `AWAIT_CONSUMED` (386), fetch thread,
   self-await guard, then `AWAIT_IN_FLIGHT.add` (397) — all atomic.
2. `join(timeoutMs)` runs OUTSIDE any monitor (407); `InterruptedException`
   restores the flag and maps to `completed=false` (410–413).
3. `!completed` → `AWAIT_IN_FLIGHT.remove` under `TRACKER_LOCK`, return
   `false`, entry retained for a later await (415–420).
4. `completed` → `resolveTrackerMaxEntries()` hoisted outside the lock
   (434), then ONE `TRACKER_LOCK` section (435–444) removes the marker
   AND performs the consume (`TRACKED_COMMANDS.get(id)==commandThread` →
   remove entry + `addBoundedId(AWAIT_CONSUMED)`), then `return true`
   unconditionally.
5. `finally` (446–450) re-removes the marker under `TRACKER_LOCK` —
   idempotent on every path.

Both round-1 interleavings now resolve correctly:

- Second awaiter arriving while the first is in `join` → sees
  `AWAIT_IN_FLIGHT` → immediate `false` (single-awaiter contract,
  §1.7 "a second await on the same id returns immediately").
- Second awaiter arriving after the consume → sees `AWAIT_CONSUMED` →
  `true` ("already-consumed → treated as completed").
- No window exists between marker release and consume: they share one
  critical section, and the post-join `return true` no longer depends
  on re-observing `TRACKED_COMMANDS` — the join on OUR thread reference
  already proved completion within `timeoutMs`, so cap-eviction in the
  gap cannot misreport (comment 422–433 documents this reasoning).

Marker lifecycle audit (all exit paths): success → removed at 436
(+finally no-op); timeout → removed at 417 (+finally); interrupt →
`completed=false` → same timeout path with flag restored; unexpected
exception inside the inner try → `finally` 446–450 releases; the
`return true` inside the synchronized block still runs `finally`
(re-acquires `TRACKER_LOCK`, removes an already-absent key — safe).
No path leaks the marker; no new lock ordering introduced (only
`TRACKER_LOCK`, never nested inside `COMMAND_LOCK` here).

### O2 — cold-path ProcessingResult inside monitors: CLOSED

`resolveTrackerMaxEntries()` is now evaluated before every monitor:
startCommand 281–283 (before `COMMAND_LOCK` at 296),
awaitCommandCompletion 434 (before `TRACKER_LOCK` at 435),
executeCommand 626 (before `TRACKER_LOCK` at 627). No call site
remains inside any synchronized block; the module's
no-ProcessingResult-in-monitor invariant now holds on the
exceptional fallback path too.

### O1 — addressed

`AWAIT_IN_FLIGHT` residency documented as O(concurrent awaiters)
(lines 94–97) — entries live only for one join+consume and are
released on every exit path.

## Regression test assessment

`testConcurrentAwaitersOnSameInvocationKeepSingleAwaiterContract`
(520–596): non-interactive 500 ms command; first awaiter (5 s timeout)
started, second awaiter started ~150 ms later while the first is
inside its join; asserts first→`true`, second→`false`, post-consume
re-await→`true`, and `fetchSegmentOutcome` returns the outcome exactly
once then `null`. This deterministically pins the single-awaiter
contract and the consume-once outcome lifecycle — exactly the F1
surface. Reviewer re-ran it: PASS (and full class 15/15 PASS).

Placement in `TerminalProgressCommandAdapterTest` is in-domain: the
step's declared touches include that file; `TerminalCommandControllerModuleTest`
rewrite is explicitly engine-05's consolidated gate.

## Scope check

This round's changes are confined to the two declared touch files
(`TerminalCommandControllerModule.java`,
`TerminalProgressCommandAdapterTest.java`). Other modified files in
the worktree belong to sibling steps of the initiative — no
engine-04b scope creep observed.

## Non-blocking observations (carried + new)

- **N1 (new, informational)** — residual corner, not a regression:
  if the `TRACKED_COMMANDS` entry is cap-evicted between the join and
  the consume lock, the first awaiter still returns `true` (correct)
  but `AWAIT_CONSUMED` is not set, so a later await on the same id
  returns `false`. Contract §1.7 sanctions failure reporting for
  cap-evicted entries and the window requires ~64 dispatches inside
  one await; acceptable as-is.
- **N2 (new, informational)** — the regression test relies on a
  ~350 ms scheduling margin (150 ms stagger vs 500 ms command). Under
  extreme starvation a flake is theoretically possible; probability is
  low and the assertion set would still catch a real contract break.
- O3/O4 from round 1 unchanged (pre-existing / verified correct).

## Re-review requirement

None — F1 and O2 verified closed; O1 addressed. Step is approved for
the initiative's consolidated verification gates (engine-05 mvn gate,
loop-01).
