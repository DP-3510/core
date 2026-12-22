# Review — loop-01 (TerminalModule routing rework), round 1

- Step: loop-01 — TerminalModule routing rework (core of the rework)
- Stage: implementation → review
- Review round: 1
- Date: 2026-12-22
- Reviewer: reviewer subagent (independent inspection + own test execution)

## Verdict: APPROVED

## Evidence inspected

- `plan/terminal-rework/sections/terminal-loop.md` — §1.2 (continuation seam +
  ruling 5), §1.4 (explicit routing order, capture-kind table, masking hook),
  §2 (sketch), §6 (lifecycle invariants), §8 step loop-01 acceptance.
- `plan/terminal-rework/STATUS.md` — step table, loop-01 implementer notes,
  deviation log, engine-01..04b/contract/config landed-contract notes.
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java`
  (rewritten, 943 lines — full read, every line).
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java`
  (rewritten, 1557 lines, 28 `@Test` methods — full read).
- Landed engine contracts cross-checked by direct read:
  `TerminalCommandLineParserModule` (3-arg ctor `:166`, `parse` `:203`,
  `fetchLastSegmentOutcomes` `:187`),
  `TerminalApprovalControllerModule` (5-arg ctor `:151`,
  `approveChain(chain, List<Kind>)` `:267`, nested seams `:967-1010`,
  `isApprovalActive` `:173`),
  `TerminalChainExecutorModule` (4-arg ctor `:147`, `execute(chain)` `:174`,
  `execute(chain, approvals)` `:195`, `ChainSegmentOutcomeInt` `:646`),
  `LxTerminalInt` (all 11 members), `LxCommandControllerInt`
  (`startCommand(invocation, command)` `:52`, `writeCommandInput` `:129`,
  `hasActiveInputCommand` `:138`, `awaitCommandCompletion` `:102`),
  invocation DTOs (`TerminalCommandInvocation` 5/6-arg ctors,
  `TerminalCommandArgSpec` 7-arg ctor with `sensitive` 5th,
  `TerminalCommandDocs.of` 6-arg group-first, `TerminalCommandChain.maskedLine`).
- `git show HEAD:...TerminalModule.java` — old `processTerminalInput`
  (`:436-479`) and old public surface compared line-by-line.
- `git status` / `git diff` — touched files vs declared touches.
- Reviewer-produced verification (not reused implementer evidence):
  - `javac -nowarn -proc:none -cp target/classes -d /tmp/rev-loop01
    TerminalModule.java` → **EXIT 0, zero diagnostics**.
  - `javac` same flags on `TerminalModuleTest.java` vs
    `target/classes:target/test-classes:junit-jupiter-api` → **EXIT 0**.
  - Built a /tmp-only stub `CommandSetterModule` (empty
    `setBuildInCommands`, same FQN/signature — real one is a stale ECJ
    artifact pending cmd-01..05) and ran the FULL suite via
    junit-platform-launcher 6.1.3: **28 tests found, 25 passed, 3 failed** —
    failures are exactly `testBuiltInCommandsAreRegistered` (line 71),
    `testInterruptCommandInterruptsActiveCommand` (line 357),
    `testFetchCommandNamesReturnsSortedImmutableSnapshot` (line 156), all
    asserting built-in registrations that the stub does not perform.
    Independently reproduces the implementer's 25/28 claim.

## Acceptance criteria check

1. **§1.4 ordering — VERIFIED EXACT** (`processTerminalInput:700-815`):
   - Step 0 continuation FIRST: `isContinuationFragment` (trailing-`\`
     after whitespace trim, `:819-827`) → `appendContinuationFragment`
     (`:829-835`, joins with single space) → verbatim `"command"` capture →
     return. Non-fragment → `resolveLogicalLine` prepends pending buffer and
     clears it (`:837-846`). `pendingContinuationLine` (`:114`) is a plain
     field touched ONLY on the terminal thread; reset at top of every
     `processing()` session (`:621`) — confinement + session reset verified.
   - Step 1 INTERACTIVE GUARD BEFORE parse (`:730-734`):
     `hasActiveInputCommand() && !dollarPrefixed` →
     `recordSessionInput(logicalLine, "command-answer")` +
     `writeCommandInput(logicalLine)` + return. `$` escape hatch via
     `trimmedLogicalLine.startsWith("$")` (`:722`). Runs before empty check,
     parse, and dispatch — C1r2-N1 satisfied literally.
   - Empty → `"invalid"` capture + `"Input is empty."` (`:737-741`).
   - `COMMAND_LINE_PARSER.parse(logicalLine)` → null chain on failure →
     `"invalid"` + parser message (`:745-761`).
   - First-segment resolution: `segments.get(0).fetchInvocation()` +
     `fetchCommand(name) == null` → `"invalid"` +
     `"Input must start with a registered command name."` (`:763-781`) —
     message updated, no `[$]` hint; empty-segments sub-case prints
     `"Input is empty."`.
   - Command path: `recordSessionInput(chain.maskedLine(), "command")`
     (`:785`) BEFORE approval — maskedLine covers ALL segments (C2r2-2).
   - `APPROVAL_CONTROLLER.approveChain(chain,
     COMMAND_LINE_PARSER.fetchLastSegmentOutcomes())` (`:791-793`) →
     `CHAIN_EXECUTOR.execute(chain, approvals)` (`:801`); failure →
     `execute(chain)` degraded no-prompt path (`:809`) — under-dispatch only
     (executor's R1-no-prompt fallback never dispatches unapproved
     arg-bearing invocations), safe as specified.
2. **Approval-collection failure degrade — VERIFIED** (`:795-810`):
   `approvals == null` → `execute(chain)`; executor treats null approvals
   per-segment via trigger rule without prompting — cannot over-dispatch.
3. **Engine wiring — VERIFIED**: `COMMAND_LINE_PARSER`,
   `APPROVAL_CONTROLLER`, `CHAIN_EXECUTOR` are `final` fields built in the
   ctor (`:86-88, 154-182`); `this` injected as `LxTerminalInt` facade into
   all three; `SYSTEM_LINE_OUTPUT` anonymous `LineOutputInt` →
   `System.out.println` (`:74-82`). Deviation from goal text "start()
   wires" — adjudicated ACCEPTABLE (see observations): the three modules
   hold no per-session state (parser outcomes are per-parse, approval
   `APPROVAL_ACTIVE` is per-prompt volatile, executor sequence is a
   monotonic AtomicLong), so ctor construction is equivalent and keeps
   wiring immutable; `@SuppressWarnings("this-escape")` correctly applied.
4. **Meta flags — VERIFIED**: `-y`/`--help`/`--change-args` registered via
   `placeMetaFlag` at `:187-189` — grep confirms NO other `placeMetaFlag`
   call site in `src/main` (sole registration site). `placeMetaFlag`
   implements keep-existing-token semantics (`:412-425`), rejects
   null/tokenless flags; `fetchMetaFlags` returns unmodifiable snapshot.
5. **Approval seams — VERIFIED**: `ApprovalAnswerInputInt` →
   `fetchApprovalAnswerLine()` reads `terminalScanner.hasNextLine()/
   nextLine()` on the terminal thread (`:872-889`), null on closed input →
   controller fail-safe decline; `ApprovalAnswerCaptureInt` →
   `recordSessionInput(maskedAnswerLine, "approval-answer")`
   (`:165-173`); `HistorySuppressionInt` wired **NULL** (`:180`) — editor-04
   sole owner per R8/C4r3-F2 confirmed; `isApprovalActive()` exposed via
   `fetchApprovalController()` (`:214`) for editor-04's runtime supplier.
   No premature editor-seam wiring anywhere (grep clean).
6. **invokeCommand / names / normalization — VERIFIED**:
   `invokeCommand(TerminalCommandInvocation)` (`:370-394`) is the trusted
   bypass — javadoc `:384-388` documents no-parse/no-approval; delegates to
   `COMMAND_CONTROLLER.startCommand(invocation, command)` matching the
   contract-02 signature. `fetchCommandNames()` (`:267-287`) returns a new
   `ArrayList` sorted via `Collections.sort`, wrapped
   `unmodifiableList` — immutable sorted snapshot; `$`-alias and bare
   registrations dedupe through normalization. `normalizeCommandName`
   (`:921-942`) strips exactly ONE leading `$` (+ surrounding whitespace),
   lowercases, rejects empty. `placeCommand`/`replaceCommand`
   (`:290-344`) reject null/empty/implementation-null/non-kebab
   (`COMMAND_NAME_PATTERN [a-z0-9][a-z0-9-]*`) and meta-flag-token
   collisions via `isValidCommandName` (`:895-919`); place keeps existing
   (putIfAbsent), replace updates only existing — both report success per
   the pinned LxTerminalInt semantics.
7. **Capture kinds — VERIFIED**: every submitted line recorded exactly
   once per route — fragments `"command"` verbatim (`:716`), interactive
   answers `"command-answer"` on the JOINED line (`:731`), empty/unroutable/
   parse-fail `"invalid"` (`:738,754,775`), dispatch `"command"` as
   `chain.maskedLine()` (`:785`), approval answers `"approval-answer"` via
   the controller seam with pre-masked text. `recordSessionInput`
   (`:852-866`) keeps the `FileLoggingControllerModule` lookup +
   try/catch discipline.
8. **Lifecycle invariants — VERIFIED**: `start()`/`stop()`/
   `stopAndWait`/`ensureNonDaemon`/`reopen()`/`setNormalTerminalSessionEstablished`
   gating/`setWaitingForCommand`/`"Terminal enabled."` banner/500 ms sleep/
   daemon flag all preserved (`:480-669`); `stop()` still closes
   `terminalInputStream` to wake the blocked read (`:551-559`) — covered by
   two passing stop tests. No second stdin consumer introduced; approval
   reads ride the same `terminalScanner`.
9. **Thread-safety — VERIFIED**: shared mutable state is either `final`,
   `volatile` (`daemonThread`, `consoleController`, `terminalEnabled`,
   `terminalThread`, `terminalScanner`), monitor-confined
   (`terminalInputStream`, `start`/`stop` synchronized), thread-confined
   (`pendingContinuationLine`), or `CopyOnWriteArrayList` (`META_FLAGS`).
   `placeMetaFlag`/`placeCommand` are callable off-thread safely.
   `invokeCommand` → `startCommand` off the terminal thread is the
   documented programmatic path.
10. **Style — VERIFIED**: `processTerminalInput` stays void +
    try/catch → `ProcessingResult.error`; every public fallible op returns
    `ProcessingResult`; no lambdas/streams/`var`; DP-3510 section comments;
    skip/unroutable paths all print a reason (protocol §8 — unknown
    command, empty, parse failure each emit a message).
11. **Compile-breaker flag — VERIFIED CORRECTLY DEFERRED**:
    `InterruptCommandTest.java:137-190` (`RecordingTerminal implements
    LxTerminalInt` with `invokeCommand(String)` + call site `:126`) and
    `CommandSetterModuleTest.java:225-285` (same old-interface fake) are
    confirmed old-interface fakes. Both are OUTSIDE loop-01 touches:
    `InterruptCommandTest` sits under `available_commands/**` → test-02
    sweep; `CommandSetterModuleTest` is explicitly cmd-05/test-04 owned.
    Orchestrator should confirm those sweeps pick them up (they are in
    declared touches).
12. **Test coverage vs acceptance — VERIFIED**: all mandated scenarios
    present and GREEN in the reviewer-run: `$`-prefixed-while-interactive
    escape hatch (`testDollarPrefixedLineBypassesInteractiveGuard`),
    non-`$` routed to `writeCommandInput` BEFORE parse incl. an
    unparseable `&& bogus-unparseable` line AND a registered-name hijack
    attempt (`testNonDollarLineRoutesToActiveCommandBeforeParse`), bare
    command only when no interactive active
    (`testBareCommandDispatchesWithoutDollarPrefix`), `&&`/`&&*` chain
    order+gating (`testChainDispatchesSegmentsInOrder`,
    `testChainGateSkipsAfterFailureButStarGateRuns`), `\`-continuation
    arg binding (`testBackslashContinuationJoinsFragments`),
    approval-on-supplied-args-only incl. `y`/`n` + `approval-answer`
    session capture (`testApprovalPromptedOnlyForSuppliedArguments`),
    maskedLine with secrets masked in BOTH segments + `[invalid] && bogus`
    (`testMaskedLineCaptureMasksSensitiveArgsAcrossChainSegments`),
    capture kinds (`testSubmittedInputLinesAreRecordedIntoSessionCapture`),
    invalid input, stop/start/reopen/daemon/`initTerminal` lifecycle,
    Error-survival of the input loop, meta-flag registry semantics,
    kebab rejection, place/replace semantics, invokeCommand async +
    unknown + interrupt.

## Findings

**Blocking: none.**

**Non-blocking observations:**

- O1. Engine modules built in the ctor, not `start()` as the step goal
  literally phrased — adjudicated ACCEPTABLE: modules are session-stateless
  (verified: `LAST_SEGMENT_OUTCOMES` per-parse, `APPROVAL_ACTIVE` volatile
  per-prompt, `CHAIN_SEQUENCE` monotonic), `this`-escape is annotated, and
  ctor injection makes hermetic tests behave identically to production.
- O2. `isContinuationFragment` runs before the interactive guard, so an
  interactive prompt answer ending in `\` is buffered as a fragment rather
  than delivered — this is the spec-documented accepted edge
  (terminal-loop §1.4 step-0 NOTE), implemented literally.
- O3. Approval answers are read via `fetchApprovalAnswerLine` directly off
  `terminalScanner`, bypassing continuation accumulation and the guard —
  spec-conformant ("consumed inside the approval loop on the terminal
  thread and never reach processTerminalInput").
- O4. `CHAIN_EXECUTOR` is constructed with `daemonThreads = daemonThread`,
  so chain threads become non-daemon after `ensureNonDaemon()` — consistent
  with the command-thread convention (`TerminalCommandControllerModule:309`
  uses the same flag); spec §6's "chain executor daemon" describes the
  default topology. Bounded by `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`.
- O5. `LxTerminalInt.placeMetaFlag` javadoc mentions "replace upserts" but
  the interface declares no `replaceMetaFlag` — contract-level nit owned by
  contract-02/04, not loop-01.
- O6. The 3 failing tests are pure stub artifacts: they assert
  `CommandSetterModule` registrations (`help`, `interrupt`, the full
  built-in table, `fetchCommandNames().contains("help")`) that no loop-01
  code controls — cmd-01..05 own those registrations. All 25 tests
  exercising loop-01 behavior pass. Judged ACCEPTABLE evidence under the
  inspection-based acceptance (R7/C3r2-1); consolidated gate at test-05
  will exercise them against the real setter.
- O7. Empty-line and `$`-parse-failure inputs now capture as `"invalid"`
  (previously a failed `$` line still recorded `"command"`) — this matches
  the spec capture-kind table ("command" = parsed command chain lines;
  "invalid" = unparseable/unroutable) and is more honest, not a defect.
- O8. `placeCommand`/`replaceCommand` success messages report the
  normalized name; keep-existing/replace-absent still report success —
  pre-existing pinned semantics preserved exactly.

## Re-review required?

No. Step is APPROVED; proceed to next pending step per the step machine.
