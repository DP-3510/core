# Review r2 — ur-17 (function inventory + test-evidence extension, Part XI)

- Reviewer: independent subagent review (r2, post-fix-cycle)
- Date: 2026-12-16
- Artifact: `plan/universal-registry/research/ur-test-evidence.md` (167 lines)
- Prior review: `plan/universal-registry/reviews/review-ur-17.md` (CHANGES-NEEDED, F1–F4)
- Branch: `dev` (verified via `git branch --show-current`)

## Verdict: APPROVED

All four required fixes are correctly applied, the disputed F3 count is resolved in the implementer's favor (verified independently), and no stale numbers remain. Doc-only change; no code touched.

## Fix-by-fix verification

### F1 — §4 totals row — RESOLVED

- `ur-test-evidence.md:143` Total row now reads `4 rows / 3 root causes (G-1 spans URL-04 + URL-10; G-2 = URG-04; G-3 = URG-11)` — matches the bucket-row sum (URL-04, URL-10, URG-04, URG-11 = 4 partial rows; G-1/G-2/G-3 = 3 root causes).
- Propagation fixed: `STATUS.md:25` (ur-17 row) and `STATUS.md:56` (implementer log) both state "4 partial rows / 3 root causes". Grep for stale "3 partial"/"2 root causes"/"85" across the artifact and STATUS.md returns nothing.

### F2 — URL-05 factual error — RESOLVED

- `ur-test-evidence.md:32` now states: "Javadoc added; the status-aware default `print(output, errorStream, logStatus)` overload **pre-existed at HEAD** — no signature delta".
- Independently confirmed: `git diff HEAD -- interfaces/logging/LxLogSinkInt.java` shows javadoc additions only — zero added/removed `public` signature lines. Same kind of change as URL-06, correctly classified.

### F3 — §6 contract-count estimate — RESOLVED (implementer correct, reviewer off by one)

Independent recount on this tree:

- `find core/src/main/java/io/github/dp3510/core/interfaces -name '*.java' | wc -l` → **88** (mat-02 baseline was 78; +10 = 6 `interfaces/registry/` + 4 `interfaces/logging/` new files). ✓
- `find ... -name 'Lx*Int.java' | wc -l` → **84**; `git ls-files` at HEAD → 77 `Lx*Int`. Delta +7 = 3 registry contracts (LxRegistryInt, LxRegistryManagerInt, LxRegistryEntryInt) + 4 logging contracts (URL-01..04); the 3 registry enums are not `Lx*Int`. The reviewer's suggested "85" was itself an arithmetic error (77+7=84); the implementer's 84 is correct. 88 files = 84 `Lx*Int` + 3 enums + `Processing.java`. ✓
- `*Module` classes: exactly 8 new `*Module.java` files in ur-01..13 scope (RegistryModule, RegistryManagerModule, RegistryEntryModule, RegistryBootstrapModule, LogEventGenerator/Processor/Router/PipelineModule) → 86→94 correct **for the ur-17 scope**. Note: the working tree also contains ur-15's `HttpResponseBodyBudgetModule.java` (still IMPLEMENTING per STATUS.md), so a naive whole-tree recount yields 95 `*Module.java` files — but §6 explicitly scopes to the ur-01..13 delta and carries the "pre-merge estimates… recount mechanically at merge time" hedge. Acceptable.
- Test classes 118→127 = +9, matching exactly the 9 dedicated test classes enumerated at `ur-test-evidence.md:145`. Same scope/hedge caveat applies (ur-14..16 waves add their own test files). Acceptable.

### F4 — Package column — RESOLVED

- `ur-test-evidence.md:159` merge instructions now include an explicit **Column note**: §1 tables use 4 columns vs mat-02's 5; packages are uniform per subsection and the mat-02 owner supplies the Package value mechanically at merge. Exactly the one-line amendment suggested.

### Bonus — URG-09 public members — APPLIED

- `ur-test-evidence.md:52` URG-09 row now lists public members inline: `processing()`, `completeBootstrap()`, `issueRootUnlockToken()`, constants `REGISTRY_MANAGER_KEY`/`ROOT_REGISTRY_ID`.

## Stale-number sweep

Grep over `ur-test-evidence.md` and `STATUS.md` for "3 partial", "2 root causes", "85", "78 → 90", old count phrasing: clean. §7 deviations (lines 163–167) contain no numeric claims needing correction.

## Non-blocking observations

- §6 headline counts are explicitly hedged as pre-merge estimates with a recount instruction; the ur-15 `HttpResponseBodyBudgetModule` presence makes the literal current-tree `*Module` file count 97/95-class depending on counting rule — the merge owner must recount anyway, as instructed. No action needed.
- Everything else from r1's "what was verified" section (inventory completeness, coverage spot-checks, gap reality G-1..G-3) was already PASS and is unchanged by this docs-only fix cycle.
