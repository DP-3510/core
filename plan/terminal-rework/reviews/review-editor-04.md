# Review — editor-04 (history rework: env cap + storage rules + interactive suppression)

- Step: editor-04, stage: implementation, review round 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModule.java`
  (full file read, 1352 lines; history-relevant regions :24, :31, :69-79,
  :88, :95, :116-117, :279-297, :610-643, :742-805, :1219-1294)
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java`
  (:11 import, :109 field, :177-195 ctor `HistorySuppressionInt` seam,
  :489-492 `hasActiveInputCommand`, :495-552 `start()` wiring,
  :586-611 `stop()`, :894-931 session-input/approval-answer readers)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalApprovalControllerModule.java`
  (:118 volatile `APPROVAL_ACTIVE`, :173-175 `isApprovalActive`,
  :342-343 / :467-470 suppression set/reset, :862-873 null-tolerant
  helper, :998-1009 `HistorySuppressionInt` signature)
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java`
  (:60-66 lock-order contract, :81-132 `COMMAND_LOCK`/`hasActiveInputCommand`,
  :286-345 dispatch check-and-set, :495-520 interrupt, :550-575
  `writeCommandInput`, :620-645 completion cleanup)
- `core/src/main/java/io/github/dp3510/core/modules/TerminalConfigurationsModule.java`
  (:17 `TERMINAL_HISTORY_MAX_SIZE`, :30 default 100)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/TerminalConfigurationsModuleBuilder.java`
  (:42 `>= 1` validation, :92 env parse default 100)
- `git show HEAD:.../TerminalInputStreamModule.java` — old `$`-only history
  block and `HISTORY_MAX_SIZE` constant confirmed removed
- Spec: `plan/terminal-rework/sections/line-editor.md` §2.5 (:273-320),
  §3 knob table (:394-401), §4 editor-04 step (:457-469);
  `STATUS.md` deviation log, editor-04 agent notes (:2493-2555),
  loop-01/engine-03 notes (:140-199)
- Reviewer-produced verification: `cd core && mvn -q compile -o` →
  **EXIT 0** (BUILD SUCCESS, reproduces implementer claim);
  `grep '\->'` on both touched files → zero lambdas/method-refs
  (only comment arrows); repo-wide grep → no stray `HISTORY_MAX_SIZE`
  references outside `DEFAULT_`/`TERMINAL_` names.

## Acceptance criteria check

1. **Cap via env knob** — PASS. `HISTORY_MAX_SIZE` constant deleted;
   `DEFAULT_HISTORY_MAX_SIZE = 100` (:24) + lazy `resolveHistoryMaxSize()`
   (:1258-1274): `ModuleManager.getModule(TerminalConfigurationsModule.class)`,
   null-module / `<= 0` / exception → 100, `ProcessingResult.error` logged.
   Eviction is a `while (HISTORY.size() > historyMaxSize) remove(0)`
   (:783-784) so a config-shrink on reload also converges — strictly
   stronger than the spec minimum. Same lazy pattern as
   `resolveCompletionMaxRows` (:1278-1294).
2. **Storage rules** — PASS. `shouldStoreHistoryEntry` (:1226-1253):
   `trim().isEmpty()` → reject; `historySuppressed` → reject;
   supplier non-null → `getAsBoolean()`, `true` → reject; consecutive
   dedup vs `HISTORY.get(size-1)` kept (same equality semantics as the
   old `:531` rule — raw line incl. leading whitespace). `$`-prefix rule
   dropped — bare `gc`, `$ gc`, `a && b` chains all stored AS TYPED, one
   entry per logical line. Interactive answers suppressed via supplier
   (`hasActiveInputCommand() || isApprovalActive()`); approval answers
   suppressed via BOTH `setHistorySuppressed` flag and the supplier —
   confirmed answers really do transit `submitLine`: the terminal loop
   reads `scanner.nextLine()` over `terminalInputStream` (:699) and the
   interactive guard routes them as command-answers, so without
   suppression they would enter history.
3. **Sole-owner wiring (C3-B3/R8)** — PASS. Mechanism owned here:
   `setInteractiveInputActiveSupplier` (:279-285) + `setHistorySuppressed`
   (:291-297) on the editor; `TerminalModule.start()` wires the supplier
   on the `TerminalInputStreamModule` branch only (:539-546) as an
   anonymous `BooleanSupplier` (zero lambdas) returning
   `COMMAND_CONTROLLER.hasActiveInputCommand() ||
   APPROVAL_CONTROLLER.isApprovalActive()`; loop-01's NULL placeholder
   replaced by the anonymous `HistorySuppressionInt` forwarding seam
   (:185-195). Engine-03 call sites signature-match exactly:
   `setHistorySuppressed(true)` :343, `false` in `finally` :468 via
   null-tolerant helper :862-873; interface signature
   `setHistorySuppressed(boolean)` (:1007) matches the editor setter.
4. **Thread-safety** — PASS. Both new fields are written and read only
   under `synchronized (CONSOLE_CONTROLLER)` (setters :282/:294,
   reads inside `submitLine`→`shouldStoreHistoryEntry` under the
   `processKey` monitor :386). Supplier takes `COMMAND_LOCK` briefly
   (`hasActiveInputCommand` :128-132 — field reads + `isAlive()` only,
   no callbacks, no `ProcessingResult` construction inside the monitor
   per T-0002). Lock-order audit: `COMMAND_LOCK` holders
   (`TerminalCommandControllerModule` :296-345, :502-510, :566-571,
   :634-641) touch only `COMMAND_INPUT_STREAM` (`INPUT_LOCK`),
   `TRACKER_LOCK` (documented `COMMAND_LOCK → TRACKER_LOCK` order),
   `ModuleManager.setScanner` and `Thread.start()` — none reach
   `CONSOLE_CONTROLLER`, so `CONSOLE_CONTROLLER → COMMAND_LOCK` (the
   supplier path) cannot cycle. `isApprovalActive()` reads volatile
   `APPROVAL_ACTIVE` (:118, :173-175). `terminalInputStream` is safely
   published to the terminal thread via `Thread.start()` HB; approval
   prompts run synchronously on that thread (:911-913).
5. **editor-03 continuation interplay** — PASS. `commitContinuationFragment`
   (:668-709) never touches `HISTORY`; `submitLine` stores the full
   logical `line` once (:776-785) and resets continuation state; fragments
   can never become separate entries. `loadHistoryEntry` (:639-640) still
   resets `continuationActive`/`committedEchoLength` per §2.4.
6. **Compile + style** — PASS (reviewer-reproduced). `mvn -q compile -o`
   EXIT 0. Zero lambdas/method-refs/streams in both files (anonymous
   classes used). Naming/formatting consistent with file conventions.

## Judgment calls — adjudicated

- **(a) `shouldStoreHistoryEntry` fails SUPPRESS on a throwing supplier**
  (:1241-1245): **ACCEPTABLE — correct direction.** Spec §2.5 is silent
  on supplier failure; interactive answers can carry secrets (password
  prompts), so an unverifiable slot state must never let an answer reach
  history. Fail-suppress is the secret-safe default, the exception is
  converted at the boundary via `ProcessingResult.error` (no exception
  escapes module internals), and the failure is loud in logs. Consistent
  with protocol §3 exception discipline.
- **(b) ctor `HistorySuppressionInt` seam exceeds literal "supplier
  wiring only" touches**: **ACCEPTABLE — arguably required.** loop-01's
  placeholder was an explicit NULL with the comment "editor-04 owns the
  setter" (STATUS :147-149) and ruling 4/C3-B3 makes editor-04 sole owner
  of history-suppression wiring. Without this wiring engine-03's
  `setHistorySuppressed` calls are permanently no-ops and spec mechanism
  §2.5(b) is dead code. The lazy `instanceof TerminalInputStreamModule`
  resolution correctly no-ops pre-start and in simple mode (no editor,
  no history). Touches language ("supplier wiring only") is descriptive,
  not an exhaustive edit whitelist; sole-ownership ruling governs.
- **(c) `$`-prefixed line typed while interactive slot active is
  suppressed from history**: **ACCEPTABLE — spec-literal.** §2.5(a)
  suppresses "lines submitted while an interactive command holds the
  input slot" — a state-based rule, not content-based. Moreover such a
  line is consumed as command INPUT by the pre-parse guard (never
  dispatched as a command), so it is not a command invocation and does
  not belong in command history. The `$` escape hatch still dispatches
  correctly; only the history entry is skipped. Implementer flagged it
  honestly in agent notes.

## Findings

No blocking findings.

## Non-blocking observations

- `terminalInputStream` is a plain (non-volatile) field read by the
  `HistorySuppressionInt` seam; safe today because approval prompts run
  synchronously on the terminal thread that `start()` published the
  field to via `Thread.start()`. If a future change invokes approval
  off-thread, the field would need `volatile`. Noted for awareness only.
- Interactive-answer suppression relies on `hasActiveInputCommand()`
  (`thread.isAlive()`); a line submitted in the narrow window after the
  command thread dies but before the `finally` clears the slot would be
  treated as interactive — conservative direction, harmless.
- Test coverage for the new admission rule is deferred to test-02 per
  the inspection-based gate rule (ruling C3-B2); acceptance explicitly
  assigns the simulation test there. No test gap attributable to this
  step.

## Recommendation

**APPROVED.** No further review pass required for editor-04. Suggested
next action: proceed to editor-05 (serialized chain continues) and let
test-02 author the history-admission tests scheduled for the test-05
gate.
