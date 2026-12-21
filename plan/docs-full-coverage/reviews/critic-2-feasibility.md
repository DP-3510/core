# PLAN CRITIC 2 — feasibility/scale — docs-full-coverage

**Verdict: GAPS-FOUND** — architecture sound, scale math honest; four
concrete gaps + dg-01 size underestimate.

## Step sizing

- content-01/02 ~120 pages each exceed ceiling → split interfaces/execution
  into 3 steps (~80). content-23 at ceiling ok.
- content-32/33 (~30 each, shallow commands) → merge into one ~60 step.
- `interfaces/execution/README.md` owner unnamed → content-01c (last).
- README ownership must be named for EVERY multi-step package:
  execution→01c, core→14, execution runtime→17, execution/models→19,
  modules/perf→22, debugging→27, progress→29, commands→32.
- Acceptance contradiction: non-owner steps can't write package README —
  fix acceptance to "rows reported to owner" for split groups.

## Sharpest gap — pending-file split-type collision

Bare `FQN` → `FQN/<slug>` expansion for split types (ModuleManager,
execution/models, debugging) requires parallel steps editing the same
line. Fix adopted: `--emit-pending` emits member-slug lines directly —
collision-free, no expansion step.

## Broken dependency edges

- dg-03 acceptance RUNS the checker → depends_on [dg-01] (critic-1 M1 was
  wrong; section 01's `—` was the bug).
- content-01…37 need dg-05 (already fixed via critic-1 G2).

## dg-01 size

~850–950 lines real (fixtures ~250–300). Recommended split: engine dg-01 +
self-test fixtures dg-01b. Extra fixtures needed: anonymous-class public
members (~35 sites incl. field initializers), `throws` (6 methods), `<T>`
overload ordinals (61 generic methods, ~15 ProcessingResult overloads),
non-public nested types (TokenStateSource, MutationKind, etc.),
`@SuppressWarnings` prefixes. Implicit-public blind spot → dg-06
convention line ("gate sees declared `public` only").

## Content quality

Trivial template absorbs ~500+ pages; ProcessingResult/LogStatus per-member
semantics is densest step (content-24 ~90); `Used by` needs `N/A` escape.
