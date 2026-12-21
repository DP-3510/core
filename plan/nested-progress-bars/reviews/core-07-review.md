# CORE-07 review — Nested lifecycle, logging & regression tests

- Step: CORE-07 (EXECUTE → REVIEW), initiative `nested-progress-bars`
- Review round: r1, date 2026-12-14
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressNestingTest.java` (new, untracked, 850 lines, 14 tests) — read in full.
- Contract: `plan/nested-progress-bars/sections/core-nested-bars.md` CORE-07 row; required coverage list in `sections/ecosystem-verification.md` §3.2 items 1–9.
- Production wiring verified by reading `tools/progress/TerminalProgressRendererResolver.java`, `TerminalProgressController.java:399-411`, `NestedTerminalProgressSessionRenderer.java`, `TerminalProgressDisplayController.java`.
- Cross-checked caption-policy and resolver-facade coverage in `TerminalProgressDisplayControllerTest` / `NestedTerminalProgressSessionRendererTest` (CORE-05 artifacts), command-adapter interrupt coverage in `TerminalProgressCommandAdapterTest`, resolver backend selection in `TerminalProgressRendererResolverLifecycleTest`.
- Reviewer-run verification (produced by this review, not reused):
  `cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml -q test -Dtest='TerminalProgressNestingTest,TerminalProgress*Test'` → exit 0. Fresh surefire reports: TerminalProgressNestingTest 14/14, TerminalProgressControllerTest 26/26, TerminalProgressDisplayControllerTest 16/16, NestedTerminalProgressSessionRendererTest 8/8, TerminalProgressTest 42/42, TerminalProgressLineBuilderTest 46/46, TerminalProgressRunnerTest 11/11, TerminalProgressRendererBehaviorTest 8/8, PreTerminalProgressRendererTest 12/12, plus TerminalProgressModuleWiringTest 3/3, TerminalProgressRendererResolverLifecycleTest 3/3, TerminalProgressCommandAdapterTest 13/13 — 0 failures, 0 errors. The known pre-existing `CoreStarterProgressTest` ETA flake does not appear in this `-Dtest` set.

## Findings

No blocking findings.

### Coverage vs contract (all required items present and non-vacuous)

1. Parent live while child runs → `testParentAndChildRowsRenderRootToLeafWhileChildRuns` asserts root→leaf `fetchActiveStates()` order, innermost `fetchActiveState()`, one block with exactly 2 lines at `] 42 %` / `] 50 %`. Real assertions, not vacuous.
2. Child completes → parent row remains → `testChildCompletionRemovesItsRowAndParentKeepsRendering` asserts commit count stays 0 while parent lives, block shrinks to the single parent row, parent re-render at `] 55 %`, exactly 1 backend commit after last final (lease release pinned via `fetchCommitInvocationCount`).
3. Parent completion with live children → three dedicated tests pin the approved no-cascade semantics: `testParentCompletionLeavesOrphanedChildRenderingItsOwnRow`, `testParentCompleteFailedDoesNotCascadeToLiveChild`, `testParentInterruptedCompletionDoesNotCascadeToChild` — each asserts child stays RUNNING/non-interrupted, keeps its own row (`] 25 %`), and finalizes independently.
4. Per-session `advanceSteps`/`markInterrupted`/`completeFailed`/`completeInterrupted` → `testPerSessionAdvanceInterruptAndFailureStayIndependent` covers all four on two sessions, including the pinned actual behavior that `completeFailed` on an already-interrupted session finalizes INTERRUPTED.
5. Sibling bars → `testSiblingSessionsUnderOneParentKeepStartOrder` covers implicit-parent nesting plus an explicit-parent sibling; asserts start order in both `fetchActiveStates()` and rendered rows, and that completing one sibling removes only its row.
6. Backward compat → `testSingleSessionRendersOneRowBlocksAndCommitsOnce` asserts every rendered block is exactly 1 row and a single backend commit.
7. Degraded modes → `testHeadlessSimpleBackendKeepsStateWithoutVisibleFrames` and `testDetachedPreTerminalBackendKeepsStateWithoutVisibleFrames` share `runDetachedBackendScenario`: full state machine, both sessions finalize, captured console output contains zero `\r` frame bytes and exactly two `] 100 %` final lines (this also pins once-per-session final emission on the degraded path). Resolver-level backend selection itself is pre-existing coverage in `TerminalProgressRendererResolverLifecycleTest` (green).
8. Logging non-regression → `testAppConsoleWriteBetweenNestedFramesKeepsScrollbackAndRedraws` drives the real `PreTerminalProgressRenderer` end-to-end: app `System.out.println` between nested frames produces exactly one scrollback occurrence of the marker, byte-exact whole-block erase `ESC[1A ESC[J`, ordering assertion `lastIndexOf("] 42 %") > lastIndexOf("] 25 %")` proving the surviving parent row repaints after the child's FAILED final line, and stream restoration (`assertSame`) after the last commit. `testSessionCaptureReceivesNestedLiveFramesAndFinalLines` uses production capture-first ordering (`TerminalSessionCaptureController.start` before the footer wraps the streams) and asserts the session file exists with sanitized content: app line once, `] 42 %`/`] 25 %`/`] 100 %`, both captions, and `assertFalse(sessionContent.contains("\u001B"))`.
9. Blink threads → `testBlinkThreadsExitWhenTheirSessionFinalizes` uses identity-based tracking (robust against other test classes' threads in the shared JVM), asserts exactly 2 `terminal-progress-blink-*` daemons spawn synchronously with the sessions, and polls `isAlive()` with a bounded 10 s deadline / 50 ms interval — deterministic enough; blink tick is ~sub-second so 10 s is ample headroom, and the loop breaks early on success.
10. Visible-row cap → `testVisibleRowCapCollapsesAncestorsWithSummaryRow` builds `MAX_VISIBLE_PROGRESS_ROWS + 2` = 10 sessions, asserts the block is exactly 8 lines with leading `… +3 more` summary, `fetchActiveStates()` still returns all 10, and a single backend commit after all finalize.

### Wiring review

The inner `FacadeResolver` test double returns real `NestedTerminalProgressSessionRenderer` facades bound to one real `TerminalProgressDisplayController` over a real/recording backend — identical in shape to the production `TerminalProgressRendererResolver.processing(displayController)` overload, which itself is covered by `NestedTerminalProgressSessionRendererTest.testResolverReturnsDistinctSessionFacadesForOneDisplay`. `TerminalProgressController`, `TerminalProgress`, `TerminalProgressDisplayController`, `PreTerminalProgressRenderer`, `TransientProgressFooterController`, and `TerminalSessionCaptureController` are all production code under test; no mocks bypass the feature. `@AfterEach` restores `System.out`/`System.err` so a failed assertion cannot leak wrapped streams.

### Style

Conforms to project test conventions: import section headers (`// java`, `// mvn`, `// own`), `// SUPPORT` / `// TESTS` section comments, empty-arg constructor with blank line, indexed `for` loops (no enhanced-for), JUnit 5 asserts, try/finally cleanup via `finalizeSessionSafely`, ProcessingResult-returning helpers. English/messages and formatting consistent with sibling test files.

## Non-blocking observations

1. The interactive e2e path asserts `] 100 %` presence but not an exact once-per-session count; the once-per-session discipline is pinned on the degraded path (`countOccurrences(...) == 2`) and single-bar suites cover the general rule. Acceptable as-is.
2. The blink-exit test's 10 s poll is generous; a pathological CI stall could flake it, but identity tracking and early-break make this unlikely. No change requested.
3. `FacadeResolver` duplicates ~10 lines of production resolver logic (session-id allocation). Justified: the production overload is covered separately, and injecting the real resolver would couple these tests to `ModuleManager` terminal state.

## Required next action

None for CORE-07. Proceed to publication/consumer wave per pipeline; CORE-08 already APPROVED.
