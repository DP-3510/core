# Review — engine-05 (tests stage: consolidated mvn gate)

- Step: engine-05 — Engine unit tests
- Stage: tests
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## 1. Evidence inspected

### Reviewer-produced verification (strongest evidence — reproduced, not reused)

- `cd /home/main/Projects/Repositories/own/sdks/core && mvn -f core/pom.xml test`
  → **BUILD SUCCESS**, `Tests run: 1837, Failures: 0, Errors: 0, Skipped: 0`,
  total time 01:11 min. This EXACTLY reproduces the implementer's claim —
  the first green full-suite run of the rework.
- Surefire log confirms every engine-05 class ran and passed inside that
  suite:
  - `TerminalCommandControllerModuleTest` — 19/19
  - `TerminalApprovalControllerModuleTest` — 25/25
  - `TerminalCommandLineParserModuleTest` — 35/35
  - `CoreMetaFlagsTest` (engine/metaflags) — 13/13
  - `TerminalChainExecutorModuleTest` — 17/17
  - `TerminalMetaFlagControllerModuleTest` — 20/20
  - Engine subtotal: 129 tests, 0 failures. `@Test` counts in source
    match surefire counts exactly (35+20+13+25+17+19=129).

### Files read in full (direct inspection)

- `core/src/test/java/io/github/dp3510/core/terminal/engine/EngineTestFixtures.java` (953 lines)
- `core/src/test/java/io/github/dp3510/core/terminal/engine/TerminalCommandLineParserModuleTest.java` (750 lines, 35 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/engine/TerminalMetaFlagControllerModuleTest.java` (467 lines, 20 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/engine/TerminalApprovalControllerModuleTest.java` (641 lines, 25 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/engine/TerminalChainExecutorModuleTest.java` (518 lines, 17 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/engine/metaflags/CoreMetaFlagsTest.java` (296 lines, 13 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerModuleTest.java` (751 lines, 19 tests — rewritten)
- Spec: `plan/terminal-rework/sections/command-line-engine.md` engine-05 schema (:438-451); STATUS.md engine-05 notes (:2694-2761).

### Greps run by reviewer

- `grep -- '->\|::'` over all 7 files → **zero lambdas/method-refs** (anonymous-class idiom used throughout, per Appendix-A precedent; `assertThrows` uses anonymous `Executable`, matching repo style).
- `grep -E '\bvar |\.stream\(|\.parallel\('` → zero matches.
- `grep 'LxInterruptibleCommandInt\|LxNonInteractiveCommandInt'` under `terminal/` → only ONE hit: a `{@code}`-style comment in `invocation/TerminalCommandContractTest.java:359` (test-01's file, already APPROVED) — no deleted-interface imports remain anywhere in the rewritten controller test or engine suite.
- `grep 'System.in|System.out|new Scanner'` in engine tests → clean (the controller test's `@AfterEach` restores `ModuleManager` scanner state with `new Scanner(System.in)` only when the previous scanner was null — restore-path idiom, not a test input source).

## 2. Coverage verification vs required list (command-line-engine.md:450)

| Required coverage | Where verified | Status |
|---|---|---|
| sensitive-arg masking in approval echo | `TerminalApprovalControllerModuleTest.testSensitiveValuesAreMaskedInPromptEcho` (:433) — asserts `***` present, `s3cr3t-pw` absent, non-sensitive `web` verbatim | COVERED |
| `maskedSegment` masking | parser test `:617` (`--value s3cr3t-value`→`***`, rawSegment keeps text), `:639` (`--value=***` inline form) | COVERED |
| `maskedLine` incl. LATER-segment secret (C2r2-2) | `testMaskedLineMasksSecretsInEveryChainSegment` (:673) — both orders asserted | COVERED |
| `--change-args` echoes masked | patch values masked inside captured `approval-answer` lines: `testSensitivePatchValuesAreMaskedInsideCapturedAnswer` (:456) + `testEqualsFormSensitivePatchIsMaskedInsideCapturedAnswer` (:482); parser-side overwritten-duplicate masking `testChangeArgsTailValuesAreMaskedEvenWhenOverwritten` (:654). Re-render-after-patch uses the same spec-driven render path (see O1) | COVERED (see O1) |
| approval-answer capture masking, secret absent | both capture tests above assert secret absent from captured lines | COVERED |
| approval-active flag / history suppression | `testApprovalActiveFlagAndHistorySuppressionLifecycle` (:500) — probe observes `isApprovalActive()==true` during fetch; suppression events `[true,false]`; decline-path reset `:530` | COVERED |
| awaitCommandCompletion retention lifecycle | controller test `testAwaitJoinsDispatchAndRetainsUntilConsumed` (:319) — await-after-completion→true, outcome retained→consumed once→null; `testAwaitTimeoutReturnsFalseThenLaterAwaitSucceeds` (:349); `testProgrammaticAndUntrackedIdsNeverBlock` (:391); `testSelfAwaitReportsFalse` (:418); cap eviction `testTrackerCapEvictsOldestOutcome` (:579, cap=2 → oldest outcome null) | COVERED |
| concurrent chains / interleave | `testConcurrentChainsOverlapInsideAwait` (:451) — CountDownLatch barrier proves high-water mark 2 inside `awaitCommandCompletion` | COVERED |
| interactive-slot rejection of 2nd interactive | `testInteractiveSlotRejectsSecondInteractiveCommand` (:166) + non-interactive concurrency `:100` + throwing-classification conservative route `:219` | COVERED |
| timeout→`&&`-failure mapping | `testAwaitTimeoutFailsSegmentAndSkipsAndSuccessor` (:353) + `testMissingOutcomeSourceMapsCompletedAwaitToFailure` (:327) + `testNullOutcomeMapsToFailureForAndGate` (:306) | COVERED |
| conservative routing (non-`$` line → writeCommandInput while interactive active) | owned by loop-01's `TerminalModuleTest` (guard-before-parse verified APPROVED in review-loop-01) — engine-05's own surface (controller `writeCommandInput`/`hasActiveInputCommand`) covered at :265/:308/:727 | COVERED via loop-01 |
| approveChain index alignment + SHOW_HELP/REJECT→SKIPPED | `testApproveChainAlignsDecisionsAndSkipsMetaOutcomes` (:545), `testApproveChainDeclineDoesNotAbortLaterPrompts` (:584), missing/null outcomes degrade `:608`, empty chain `:631` | COVERED |
| R1 trigger rule | `:126` approved-skip, `:149` bare-skip, `:169` arg-bearing+no-source→DECLINED fail-safe | COVERED |
| answer grammar | `testYesAnswersApproveWithImmutableApprovedCopy` (:185, 5 forms + no-mutation), `testDeclineAnswersDecline` (:212, 6 forms), closed-input `:231`, invalid-cap `:247` + configured knob `:265`, `--change-args` loop `:298`/`:328`/`:353`/`:372`/`:388`/`:408` | COVERED |
| parser branches | chains/gates `:197`, malformed `:218`, segment+token caps `:231`/`:249` (installed + default), `\` continuation `:267` (B1 regression `ping &&\ndeploy`→2 segs ON_SUCCESS), arg binding all forms `:318`/`:339`, rejects `:354`/`:365`/`:376`/`:387`, lenient-unknown `:409`, meta extraction/outcomes `:432`-`:588`, invocation-id uniqueness `:592`, non-sensitive passthrough `:698`, custom flag `:714` | COVERED |
| meta-flag controller | registry keep-existing `:57`, terminal-first merge `:92`, failing-fetch degrade `:115`, extract anywhere/tail-consumption `:148`/`:175`, null-name `:211`, apply ordered-patch adoption `:293`, SHOW_HELP/REJECT short-circuit `:329`/`:355`, data-over-success `:380`, null/throw failures `:413`/`:436`, null-app skip `:451` | COVERED |
| core meta flags | contract metadata `:63`, `-y` approved-copy no-mutation `:81`/`:104`, `--help` render/REJECT paths `:118`-`:184`, `--change-args` no-op/null/patch/reject/degrade `:188`-`:295` | COVERED |
| chain executor | null/empty `:98`, degraded R1 `:112`/`:138`/`:165`, approved-copy dispatch `:185`, DECLINED/SKIPPED `:217`, short-list degrade `:242`, && vs &&* gating `:264`/`:287`, null/missing outcome `:306`/`:327`, timeout/reject/unknown/null-segment `:353`/`:381`/`:406`/`:428`, concurrency `:451`, knob wiring `:482` | COVERED |
| controller §1.7 | dispatch validation `:90`, slot lifecycle `:166`/`:219`, scanner routing `:265`, writeCommandInput `:308`, retention/consume-once `:319`, timeout-retain `:349`, programmatic/untracked `:391`, self-await `:418`, null-result/Throwable/Error outcome branches `:461`/`:490`/`:526` (uncaught-handler probe), tracker cap `:579`, interrupt thread+hook+hook-failure `:613`/`:621`/`:672`, waitForActive `:722`, stable input stream `:732` | COVERED |

Single-awaiter concurrent-await contract (engine-04b F1 fix) is exercised by
`TerminalProgressCommandAdapterTest.testConcurrentAwaitersOnSameInvocationKeepSingleAwaiterContract`
(verified 15/15 in review-engine-04b-r2) — not duplicated here, acceptable.

## 3. Controller-test rewrite vs §1.7 contract

- Implements `startCommand(TerminalCommandInvocation, LxCommandInt)` +
  `awaitCommandCompletion(invocation, timeoutMs)` + `fetchSegmentOutcome`
  consume-once + `interruptActiveCommand` + `fetchInteractiveInput`
  classification — all verified against the landed
  `TerminalCommandControllerModule` (engine-04b APPROVED r2).
- Zero references to deleted marker interfaces (grep-verified); imports
  are only `LxCommandInt`, `LxTerminalInt`-free, invocation DTOs,
  `TerminalConfigurationsModule`, `EngineTestFixtures`.
- Store-then-signal proven behaviorally: every successful await is
  followed by a non-null `fetchSegmentOutcome` (`:334-345`).

## 4. Fixture quality (EngineTestFixtures.java)

- Hermetic: `FakeTerminal`/`FakeCommand` are in-memory registries;
  `QueueAnswerInput` is a `ConcurrentLinkedQueue`; recording seams are
  synchronized-list backed with defensive-copy getters.
- Real threads are used ONLY where the production contract requires them
  (controller dispatch threads, chain-executor chain threads) — unavoidable
  and appropriate; concurrency is proven via `CountDownLatch` barriers
  (`syncAwaits`/`expectOutcomes`/`awaitOutcomes`) and `AtomicInteger`
  high-water marks, not sleeps-as-synchronization. All latch waits carry
  timeouts (5s/10s) — no unbounded hangs.
- Deterministic: invocation ids via `AtomicLong`; hanging fake sleeps
  `min(timeoutMs,200)`; `ModuleManager` config module saved/restored in
  `@BeforeEach`/`@AfterEach` on every config-touching test class.
- `OutcomeAwareCommandController.fetchSegmentOutcome` mirrors the
  consume-once production contract (`OUTCOMES.remove`).

## 5. Scope / production-code audit

- engine-05 touches = the 6 listed test files only. `git status` shows all
  other modified `src/main` and `src/test` files belong to already-reviewed
  steps (contract-01/02/04, config-01, engine-01..04b, loop-01, cmd-01..05,
  prog-01..03, editor-*, test-01). No production code attributable to
  engine-05; the step is test-only as declared.
- The rewritten controller test resolves the last known old-contract
  compile-breaker (`TerminalCommandControllerModuleTest` imports of the
  deleted marker interfaces — confirmed gone; the suite compiles and runs).

## 6. Style conformance

- DP-3510 test idiom: UPPER_SNAKE private constants, `fetch*` getters,
  section banner comments (`// TESTS — ...`, `// SUPPORT`, `// TOOLS`),
  explicit constructors, no `var`/streams/lambdas/method-refs (grep-verified
  zero), anonymous classes + `assertThrows(Executable)` anonymous form.
- `ProcessingResult` fabric used correctly throughout (`success`/
  `successWithoutOutput`-style data assertions on `getData()`).

## 7. Findings

### Blocking

None.

### Non-blocking observations

- **O1 — re-render masking after a sensitive `--change-args` patch is not
  asserted end-to-end.** The spec row requires masking in "`--change-args`
  echoes"; tests cover the capture-side masking of the answer line itself
  (`:456`,`:482`) and the shared spec-driven render path is covered by the
  initial prompt-echo test (`:433`). A patch that SETS a sensitive value
  then re-renders is exercised only for a non-sensitive arg (`:298`). The
  render code path is identical, so risk is minimal — noted for completeness.
- **O2 — cap-evicted-before-await is covered indirectly.** The acceptance
  wording "cap-evicted-before-await → timeout/false" is satisfied via
  untracked-id→false (`:409`) plus outcome-map eviction→null (`:606`);
  there is no explicit dispatch→evict→await→false sequence. Semantically
  equivalent (evicted entries are untracked by construction).
- **O3 — concurrent-chains test uses distinct command names** (`alpha`/
  `beta`); duplicate-name collision is impossible by invocationId keying
  and the interleave is proven by the sync barrier. Acceptable.
- **O4 — style nits:** fully-qualified `java.util.HashSet` (parser test :610)
  and `java.util.Map` (CoreMetaFlagsTest :40) used inline instead of
  imports; cosmetic only.
- **O5 — `@AfterEach` scanner restore** in the controller test creates
  `new Scanner(System.in)` when no prior scanner existed — restore-path
  idiom matching repo convention; not a test input source.

## 8. Re-review requirement

Not required — verdict APPROVED on round 1. The consolidated gate is now
green; downstream steps (loop-06 docs, test-02..05, docs-01/02, pub-01)
may proceed per the step table.
