# Review — prog-03 (tests stage: progress suite rewrite for shared blink clock + tripled width defaults)

- Step: prog-03, stage `tests`
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- Spec: `sections/progress-bar-fix.md` §4 step prog-03 (acceptance: stale-default
  assertion checks REQUIRED — `ProgressModuleBuilderTest` 80→240/120→360,
  `CoreStarterModuleProgressTest` + `TerminalProgressModuleWiringTest`
  verified, per-session blink-thread assertions rewritten, none left stale).
- `STATUS.md` prog-03 agent notes + deviation log (no deviations claimed).
- Full `git diff` of all 7 modified test files + full read of the new
  `TerminalProgressBlinkClockModuleTest.java` (367 lines, 5 tests).
- `git status`/`git diff --stat` over `core/src/main` — all production changes
  map to already-approved steps (contract-01/02, config-01, prog-01/02);
  nothing attributable to prog-03.
- Production code cross-check: `TerminalProgressModule.buildFooterLine:535`
  samples `TerminalProgressBlinkClockModule.shared().fetchPhase()` for live
  frames; `onBlinkTick:550-572` replicates the old blink-loop tail;
  `TerminalProgressLineBuilderModule.processing(state, width, frontierCellFilled)`
  3-arg overload exists (`:264-267`).

## Reviewer-produced verification (not reused from implementer)

- Re-ran the progress test suite via the implementer's JUnit launcher
  (`/tmp/prog03-runner/RunTests`) on freshly compiled classes
  (`/tmp/prog03-test-out` + `target/test-classes` + `target/classes` +
  `mvn dependency:build-classpath` output + explicit
  `junit-platform-launcher-6.1.3.jar`, which is not on the dependency cp):
  - Batch 1 (10 classes: BlinkClock, Nesting, Module, LineBuilder, Wiring,
    Builder, IsCustomFlag, CoreStarterModuleProgress, core-root
    TerminalProgressModuleWiring, CoreBootstrapProgress): **177/177 green**.
  - Batch 2 (7 classes: Controller, DisplayController,
    NestedSessionRenderer, PreTerminal, TransientFooter, RendererBehavior,
    Runner): **94/94 green**.
  - Total reviewer-run: **271/271 green, 0 failures** — covers and exceeds the
    implementer's claimed 260/260 + 11/11. Claim verified.

## Findings

### Acceptance criteria — all satisfied

1. **Stale assertions updated.** `ProgressModuleBuilderTest` asserts 240/360
   in both env-parse and no-arg-ctor tests; `ModulesIsCustomFlagTest` expects
   `TERMINAL_PROGRESS_DEFAULT_WIDTH == 240`; `ProgressModuleWiringTest`
   absent-module case now expects allocated width 249 (= min(250−1, 360)) and
   the configured-cap test uses maxLineWidth 500 + probe width 600 → 500 >
   built-in 360 (correctly proves the knob wins over the new cap);
   `TerminalProgressLineBuilderModuleTest` reworked to 199-width/98-cell bar
   at probe 200 and NEW `testTerminalWidthFourHundredCapsAtMaxLineWidth`
   (360 cap, 259-cell bar — math verified: 360−53−48=259);
   `testLineWidthIsIdenticalAcrossStatesAndStatuses` derives expectation from
   public `WRAP_SAFETY_MARGIN`/`MIN_LINE_WIDTH`/`MAX_LINE_WIDTH` constants.
   `CoreStarterModuleProgressTest` comment-only update (blink driver →
   shared clock); its width math needed no numeric change — verified the
   resolver supplies explicit width 80, unaffected by defaults.
   `core/.../TerminalProgressModuleWiringTest.java` (core root — the file the
   spec touches list names) inspected: only literal `80` is an explicit
   `RecordingTerminalProgressRendererResolver(80)` width param, no default
   assertions; correctly left unchanged.

2. **Per-session blink-thread assumptions removed.** Grep for
   `terminal-progress-blink-` under `src/test`: only the shared prefix
   constant (used with an explicit `!BLINK_CLOCK_THREAD_NAME.equals(name)`
   exclusion in `fetchPerSessionBlinkThreads`, correctly handling that the
   clock name itself carries the prefix) and comments. Old
   `testBlinkThreadsExitWhenTheirSessionFinalizes` (asserted exactly 2 spawned
   `terminal-progress-blink-<id>` threads) is replaced by
   `testNestedSessionsShareOneBlinkClockThreadAndStopBlinkingAfterFinalize`
   (exactly 1 daemon clock thread, 0 per-session threads, liveness transitions,
   frozen render count 1.3 s post-finalize) and NEW
   `testNestedSessionsFlipFrontierCellsInPhaseOnEverySharedTick`
   (BlinkPhaseProbe subscribed after both sessions → runs last in the same
   tick; asserts identical bar cells across rows, `#`-count 4-vs-3 tracking
   the tick phase, and phase alternation across ticks — the mandatory
   shared-phase test from prog-01 acceptance).

3. **NEW coverage present and real:**
   - Shared phase across nested sessions: `BlinkPhaseProbe` + identical-38%
     sessions → equal bar cells per tick. Sound: probe subscribes after the
     sessions, clock iterates `LinkedHashMap` in insertion order, and
     `onBlinkTick`→`renderAcceptedState`→`driveRenderLoop` runs synchronously
     on the ticker thread, so the last composite block is current-phase.
   - Exactly-one blink-clock daemon: asserted in both the clock test and the
     nesting test.
   - Unsubscribe/reaping: `testUnsubscribeStopsDispatchForThatSessionOnly`,
     `testDeadSubscriberIsReapedWithoutReceivingTicks` (dead subscriber never
     ticked), `testResubscribedSessionIdReceivesTicksAgain`, plus
     `testCompletedSessionStopsReceivingBlinkTicks` at session level.
   - Width cap 360: new 400-probe test + ProgressModuleWiringTest configured
     cap > 360.
   - Blink period knob: `installFastBlinkPeriod()` (50 ms) +
     `< 2500 ms` elapsed bound for 8 ticks — fails at the 500 ms default
     (~3.5 s), so it genuinely proves `TERMINAL_PROGRESS_BLINK_PERIOD_MS` is
     honored per-tick.

4. **KEY JUDGMENT — `testStaleFrameNeverOverwritesNewerFrame` relaxation:
   LEGITIMATE, not masking a bug.** Old test built the expected line via the
   2-arg `processing(state, 80)` (frontierCellFilled=false) and asserted exact
   equality. New code builds BOTH phase variants through the real
   `TerminalProgressLineBuilderModule.processing(state, 80, false|true)`
   and accepts either. Analysis: the test's actual subject is the
   stale-frame ordering invariant (90% state must win over the blocked 10%
   frame). The percent digit/bar-fill differ between 10% and 90%, so NEITHER
   accepted variant can match a stale 10% render — the ordering check is
   fully preserved. The only loosened dimension is the frontier glyph
   (`#`/`.`), which is genuinely nondeterministic: `buildFooterLine:535`
   reads the shared `fetchPhase()` at frame-build time and the shared clock
   flips every 500 ms, so a live frame may legitimately render either phase.
   This is a real flake introduced by prog-01's unconditional phase read,
   and accepting both variants is the correct minimal fix — it does not
   weaken the assertion below what the design guarantees. (Residual: the
   test could alternatively pin the phase, but that would require clock
   control hooks not in scope; either-phase acceptance is honest.)

5. **No production-code smuggling.** `git status`/`git diff --stat` on
   `core/src/main`: every modified/new file maps to contract-01/02,
   config-01, prog-01/02 declared touches (interfaces/commands,
   terminal/invocation, LxTerminalMetaFlagInt, TerminalConfigurations*,
   TerminalStatsCommand, ModuleBuilderControllerModule, CommandSetterModule,
   ProgressModule, ProgressModuleBuilder, LineBuilder, TerminalProgressModule,
   TerminalProgressBlinkClockModule). Zero src/main edits attributable to
   this test step.

## Non-blocking observations

- `TerminalProgressBlinkClockModuleTest` and the phase-probe test rely on
  the clock's `LinkedHashMap` insertion-order iteration (probe must run
  last). This is pinned by the prog-01 spec (§2.1 "snapshot iteration"), so
  the coupling is acceptable, but a future clock re-implementation with
  unordered iteration would silently break the probe test's determinism —
  worth a comment if the clock internals ever change (the spec comment
  already documents the ordering assumption in the probe class).
- Clock subscribers left by other test classes keep the shared ticker alive
  for the JVM lifetime; it is a daemon and every new test cleans up in
  `finally` — no leak concern for the suite.
- `testSubscribersObserveIdenticalAlternatingPhaseSequence` reads
  `firstPhases.get(size-2)`; safe because ≥8 ticks are awaited first.

## Verification evidence log addition

- Reviewer ran JUnit Platform launcher directly (same mechanism as
  implementer, classes freshly compiled at 17:30): 177/177 + 94/94 =
  **271/271 tests green, 0 failed** across all 15 progress classes +
  wiring/starter classes. Evidence produced by this reviewer, not reused.

## Recommendation

**APPROVED.** prog-03 satisfies every acceptance criterion; the flagged
`testStaleFrameNeverOverwritesNewerFrame` relaxation is legitimate and
preserves the ordering invariant. No further review pass required for this
step. Next step per plan: remaining test/docs steps, consolidated `mvn`
gate at test-05.
