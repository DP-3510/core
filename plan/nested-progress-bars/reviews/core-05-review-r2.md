# Review — CORE-05 (round 2, diff-only re-review of B1 fix)

- Step: CORE-05 — Composite display + per-session renderer facade
- Stage: EXECUTE → REVIEW
- Review round: 2 (diff-only on round-1 blocking finding B1)
- Date: 2026-12-14
- Verdict: **APPROVED**

## Scope

Round-1 verdict (reviews/core-05-review.md) was CHANGES_REQUESTED with a
single blocking finding: enhanced-for loop at
`TerminalProgressDisplayController.java:356`. This round verifies only
the fix diff and re-runs the focused tests; no functional re-review
needed per the round-1 rationale.

## Verification performed

1. **Loop fix present, semantics preserved — PASS.**
   `git diff` is empty for
   `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java`
   because the file is new/untracked in this initiative (no HEAD
   baseline); the fix was verified by direct inspection of the current
   source instead. `rebuildAndPushBlock()` now (lines ~350–368):
   - snapshots `this.SESSIONS.entrySet()` into
     `List<Map.Entry<String, SessionFrame>> sessionEntries = new ArrayList<>(...)`
     **inside** `synchronized (DISPLAY_LOCK)`, and
   - iterates it with `for (int i = 0; i < sessionEntries.size(); i++)`,
     null-checking `sessionFrame`/`liveLine` and adding live lines in
     root→leaf insertion order exactly as before.
   Collection+push still runs entirely under `DISPLAY_LOCK`; the
   snapshot actually strengthens the consistency guarantee (one
   consistent stack order even if `SESSIONS` were mutated by a
   non-locked path — none exists). No logic changed: same order, same
   null filtering, same downstream cap/`renderFooterBlock`/`commitFinal`
   behavior.

2. **No remaining enhanced-for in touched files — PASS.**
   `grep -rn -E 'for \( *[A-Za-z_][A-Za-z0-9_<>]* +[A-Za-z_][A-Za-z0-9_]* *:'`
   over all CORE-05 new/changed files
   (`tools/progress/*`, `terminal/tools/TerminalFooterBlock.java`,
   `interfaces/LxTerminalProgress{BlockRenderer,Controller,RendererResolver}Int.java`,
   and the new tests + `RecordingTerminalProgressBlockRenderer`) → no
   matches (exit 1).

3. **Tests re-run by reviewer — PASS.**
   `cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml -q test -Dtest='TerminalProgressDisplayControllerTest,NestedTerminalProgressSessionRendererTest'`
   → exit 0; fresh surefire reports:
   `TerminalProgressDisplayControllerTest` **16/16**,
   `NestedTerminalProgressSessionRendererTest` **8/8** — 0 failures,
   0 errors, 0 skipped.

## Blocking findings

None. B1 resolved.

## Verdict rationale

The single round-1 blocker is fixed exactly as prescribed (indexed
iteration over an `ArrayList` snapshot taken under the display lock),
semantics are unchanged, no other enhanced-for exists in the step's
touched files, and the focused suite is green. All round-1 functional
verifications (ordering, cap, child/last-final commit parity, lock
ordering, facade contract, caption policy, byte-equivalence) remain
valid because the fix is non-behavioral. **CORE-05 is APPROVED.**

Round-1 non-blocking observations stand unchanged and remain queued for
CORE-06/07 handoff (registerSession has no production caller yet;
double-commitFinal hardening; `hideFooter` mid-line window;
injected-backend latch; caption race cosmeticity; `FINALIZED_SESSION_IDS`
growth).
