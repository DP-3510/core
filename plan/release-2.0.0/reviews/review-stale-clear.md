# Review — stale clearFooterBlock fix (TerminalProgressDisplayControllerModule)

- Step: JCSTRESS FINDING FIX (W3 follow-up) — stale `clearFooterBlock()` after teardown `commitFinal`
- Stage: implementation review, round 1
- Date: 2026-12-23
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayControllerModule.java`
  (uncommitted diff vs HEAD; the file also carries the already-reviewed H1/H2
  push-drain rework — this review scopes to the `footerBlockVisible` /
  `DisplayPushAction.none()` delta on top of it)
- `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayControllerModuleTest.java`
  — new `testNoClearFooterBlockAfterTeardownCommit` (lines ~208–239)
- `core/src/test/java/io/github/dp3510/core/jcstress/TerminalProgressDisplayStressTest.java`
  — outcome-4 comment updated to "unreachable regression tripwire" (lines 47–52, 254)
- Commands run by reviewer:
  - `mvn -q test -Dtest='TerminalProgressDisplayControllerModuleTest'` (in `core/`)
    → surefire report: **Tests run: 16, Failures: 0, Errors: 0** — reproduces
    implementer's claim independently.
  - `mvn -q test-compile` → clean; `TerminalProgressDisplayStressTest*.class`
    present in `target/test-classes` (jcstress scenario compiles).

## Verification against the checklist

1. **Flag lifecycle — correct.** `footerBlockVisible` is written only under
   `DISPLAY_LOCK`: set `true` solely after `renderFooterBlock` returns success
   (module :469–472), cleared after successful `commitFinal` (:436–437) and
   successful `clearFooterBlock` (:451–454). Read only inside
   `snapshotPushAction` under the same lock (:402). Failure paths keep the
   flag (failed commit/clear → retry still possible on the next empty
   snapshot; failed render never sets it). No path leaves it stale-true in a
   way that suppresses a needed clear: the only footer-producing action is
   RENDER, and every footer-removing action (COMMIT, CLEAR) clears it on
   success. Stale-false is impossible for a displayed block because the flag
   is set in the same serialized drain pass that rendered it.
2. **Extra drain pass — fixed.** `snapshotPushAction` consumes
   `teardownPending` and returns COMMIT; the flag is cleared only after
   `commitFinal` returns success (:423–437), i.e. strictly after the commit.
   The coalescer's follow-up pass then snapshots the emptied map with
   `footerBlockVisible == false` → `DisplayPushAction.none()` →
   `executePushAction` returns an honest success at :418–419 **before**
   `ensureBackendRenderer()` (:443) — no backend resolution, no backend call.
3. **New session generation — covered.** The new unit test registers `next`
   after the teardown commit, asserts 0 clears / 1 commit, then renders and
   commits `next` (2 commits total, 0 clears) — passes.
4. **Lock discipline — clean.** Flag touched only under `DISPLAY_LOCK`;
   `none()` short-circuits before backend resolution; zero lambdas; all
   results are honest `ProcessingResult`s (noop reports a truthful
   "no backend action" message, not a fake render/clear).
5. **Failure semantics — sane.** `clearFooterBlock` failure keeps the flag →
   the next empty-snapshot push retries the clear (retry requires a further
   mutation to trigger a drain — same as pre-fix behavior where the error
   was simply returned; acceptable). `renderFooterBlock` failure never arms
   the flag. `commitFinal` failure keeps the flag so a later clear stays
   possible, matching the comment at :428–431.
6. **Pre-existing quirk (duplicate commitFinal on finalized id) — assessed
   below.**
7. **Tests — reproduced** (16/16 green, see Evidence).
8. **Scope — confirmed.** Only the 3 declared files carry this delta; the
   surrounding file diff is the previously-reviewed H1/H2 work.

## Findings

### Non-blocking

- **Pre-existing wart (not introduced by this fix):** `unregisterSession` /
  `commitSessionFinal` on an already-finalized id while `SESSIONS` is empty
  re-arms `teardownPending` → a second `commitFinal` is executed against a
  freshly resolved backend (`AUTO_RESOLVE_BACKEND` drops the renderer after
  each commit). `unregisterSession` passes `null` (likely benign), but a
  repeated `commitSessionFinal(id, line)` could emit a duplicate final line
  to scrollback. Requires a caller double-finalize bug; existed before this
  change (old code committed under `DISPLAY_LOCK` the same way). Recommend a
  follow-up guard: only arm teardown when the removed id was actually live,
  or reject finalize/unregister of ids not in `SESSIONS`. Out of scope here.
- The `footerBlockVisible` flag is per-controller, not per-backend
  generation; analyzed all interleavings (failed commit + dropped backend +
  next-gen render/commit) — no stale-clear or lost-clear regression results.
  The only residual is the pre-existing failed-commit lease leak noted above,
  unchanged by this fix.

### Blocking

None.

## Recommendation

Approve. No further review pass required for this step. The duplicate-commit
quirk should be logged as a follow-up item (candidate for the known-issues
or a small hardening step) at the orchestrator's discretion.
