# Review — CORE-06 (round 1)

- Step: CORE-06 — Controller session registry + nesting
- Stage: EXECUTE → REVIEW
- Review round: 1
- Date: 2026-12-14
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java` (full read, 484 lines)
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java` (full read — CORE-05 handoff surface: `registerSession`, `commitSessionFinal`, `rebuildAndPushBlock`)
- `core/src/main/java/io/github/dp3510/core/tools/progress/NestedTerminalProgressSessionRenderer.java` (full read — `fetchSessionId`/`fetchDisplayController` getters)
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressRendererResolver.java` (display-aware overload)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressRendererResolverInt.java` (default-method backward compat)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java` (diff — additive overloads + `fetchActiveStates`)
- `git diff` of `TerminalProgressControllerTest.java` (+256), `TerminalProgressRunnerTest.java`, `CoreStarterProgressTest.java`, `TerminalProgressLineBuilder.java`, `TerminalProgress.java`
- Callers: `TerminalProgressRunner`, `TerminalProgressCommandAdapter`, `CoreBootstrapProgressController` (no signature changes needed; no interrupt cascade — adapter marks/interrupts only its own session)
- Contract: `plan/nested-progress-bars/sections/core-nested-bars.md` §1–§3 CORE-06 row; STATUS.md implementer notes
- Style: `/home/main/.codex/skills/dp3510-java-style/SKILL.md` rules

## Commands run (own evidence)

1. `mvn -B -ntp -f core/pom.xml -q test -Dtest='TerminalProgress*Test,CoreStarterProgressTest,CoreBootstrapProgressControllerTest'`
   → exit 1. Tests run: 179, Failures: 1, Errors: 0. Sole failure:
   `CoreStarterProgressTest.testBasicModuleFailureFinalizesFailedAtAttemptedPercentage:275`
   — ETA suffix `· ~00:00:0X left` appended to the last expected percent frame.
   All `TerminalProgress*Test` green: ControllerTest 26/26, RunnerTest 11/11,
   TerminalProgressTest 42/42, LineBuilderTest 46/46, DisplayControllerTest 16/16,
   NestedRendererTest 8/8, CommandAdapterTest 13/13, CoreBootstrapProgressControllerTest 7/7.
2. `mvn -B -ntp -f core/pom.xml -q test -Dtest='CoreStarterProgressTest#testBasicModuleFailureFinalizesFailedAtAttemptedPercentage'`
   → fails identically in isolation.
3. Clean-HEAD verification: `git worktree add /tmp/core-head-check HEAD` (db959fe),
   same single-test run → **fails identically** (`· ~00:00:04 left`). Worktree removed.
   Confirms the implementer's claim: pre-existing ETA-timing flake in committed code
   (`buildEtaSuffix` exists at HEAD; the CORE-06 diff does not touch the ETA path or
   this test). Not a CORE-06 blocker.

## Acceptance criteria check (contract §3 CORE-06 row + §1/§2)

- **Registry replaces `activeProgress`**: `SESSIONS` `ArrayList<ProgressSession>` under
  `CONTROLLER_LOCK`; `ProgressSession{progress,parent,depth}`; all registry access
  (`hasActiveProgress`, `fetchActiveState`, `fetchActiveStates`, `fetchLiveSessionCount`,
  `startProgressInternal`) purges finals first via `purgeFinalSessionsUnsafe`. PASS.
- **Ordering root→leaf**: list order = start order; a parent must be live at child start,
  so ancestors always precede descendants; display row order pinned by
  `registerSession` inside the lock before `renderInitial` (first frames). PASS.
- **Implicit parent = deepest non-final**: `fetchInnermostSessionUnsafe` picks max `depth`,
  latest-started wins ties (`>=`) — correct even for explicit-parent-to-ancestor shapes
  (verified by `testFetchActiveStateReturnsInnermostSessionNotLatest`). PASS.
- **Explicit parent identity-validated**: `fetchSessionByProgressUnsafe` requires the
  exact `TerminalProgress` instance in this controller's live registry (finals already
  purged → completed/foreign parents rejected with `LogStatus.WARNING`). PASS.
- **`hasActiveProgress`/`fetchActiveState`/`fetchActiveStates` semantics**: any-live /
  deepest-live / root→leaf snapshot; state initialized in `TerminalProgress` constructor
  (never null) so no null-state window between `SESSIONS.add` and `renderInitial`. PASS.
- **Display wiring**: `fetchDisplayController()` lazy singleton per controller; resolver
  called with the display-aware overload; only facades whose `fetchDisplayController()`
  is that same instance get `displaySessionId` → `registerSession` before first frame.
  Resolvers inheriting the interface default (`processing()` → standalone renderer, e.g.
  `RecordingTerminalProgressRendererResolver`) get `displaySessionId == null` → identical
  legacy behavior; verified — only core + tests implement the resolver interface. PASS.
- **No interrupt cascade**: `TerminalProgressCommandAdapter.interrupt()` still marks only
  its own session + worker thread; blink drivers are per-session daemon threads that
  self-terminate on final/not-live (plan-acknowledged fan-out risk). PASS.
- **Backward compat**: all pre-existing signatures unchanged; `LxTerminalProgressInt`
  untouched; second start now nests (intended behavior change) — tests updated
  accordingly (`testSecondNonFinalSessionNestsAsChildOfInnermost`,
  `testRunNestsUnderActiveSessionAndExecutesTask`,
  `testBootstrapProgressNestsUnderActiveSession`). PASS.
- **Style**: `ProcessingResult<T>` returns, validators before IMPL, indexed `for` loops
  only (no enhanced-for/streams/lambdas/`var`/`Optional` — grep-verified), params one per
  line, `catch`/`else` on new lines, English messages with periods, UPPER_SNAKE fields,
  kebab module keys n/a. `private static final class ProgressSession` matches
  `SessionFrame` precedent. PASS.

## Findings

Blocking: none.

Non-blocking observations (no action required for this step):

1. `ProgressSession.parent` is stored but never read — `depth` carries all used
   semantics. Harmless dead state; could be dropped or kept for future tree queries.
2. `resolveRenderer`/`fetchDisplayController` run before parent validation, so a
   rejected explicit-parent start still consumes a facade session id and may lazily
   create the display controller. Harmless (id gap only, object GC'd).
3. Display row order for an explicit parent that is not the current leaf is start
   order, not strict tree order (e.g. a new child of the root renders below a deeper
   branch). Consistent with the plan's start-order registry; pinned by
   `testFetchActiveStateReturnsInnermostSessionNotLatest`.
4. `NestedTerminalProgressSessionRenderer.isLive()` reflects display-backend liveness +
   the facade's own `sessionFinalized` flag rather than consulting the session state
   machine directly — adequate per CORE-05 contract; CORE-07 lifecycle tests should
   keep covering the orphan/final edges.
5. Blink-driver fan-out (N daemon threads) remains as flagged in plan risks §4 —
   out of CORE-06 scope.

## Test-update audit

- `TerminalProgressControllerTest`: 19 → 26 tests; rejection tests correctly rewritten
  to nesting assertions; new coverage for root→leaf order, innermost-not-latest,
  explicit-parent validation (foreign/completed/valid), child-outlives-parent, lazy
  purge via `fetchLiveSessionCount`, single-session stack, and composite display wiring
  with `RecordingTerminalProgressBlockRenderer` (2-row block → child final → 1-row
  block → last final → exactly 1 commit). Matches intended behavior change.
- `TerminalProgressRunnerTest`: `testStartupRejectionPreventsTaskExecution` →
  `testRunNestsUnderActiveSessionAndExecutesTask`; asserts task runs, blocker stays
  live, final commit only after blocker completes. Correct.
- `CoreStarterProgressTest`: `testBootstrapProgressNestsUnderActiveSession` asserts the
  bootstrap bar nests, emits "Core bootstrap progress completed." and the final-state
  line while the blocker stays live. Correct.

## Verification-evidence note

Implementer claimed full suite 509 green; my focused re-run produced 179 tests with the
single pre-existing ETA flake (confirmed on clean HEAD db959fe — unrelated to this step;
the ETA path is committed code untouched by the CORE-06 diff). No full-suite re-run was
performed by me; the flake's pre-existence is independently verified.

## Follow-up

- No re-review required for CORE-06. The ETA-suffix flake in
  `CoreStarterProgressTest.testBasicModuleFailureFinalizesFailedAtAttemptedPercentage`
  is a real (pre-existing) test defect on `dev` — ETA code vs exact-string assertion —
  and should be queued as a separate fix (likely CORE-08 docs/test-hardening or a
  dedicated fix step), since it will keep flaking focused runs.
