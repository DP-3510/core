# Review — ur-20 (acceptance sweep + publication prep, Part XV)

- Reviewer: independent subagent (final gate)
- Date: 2026-12-16
- Branch: `dev` (uncommitted working tree — publication correctly deferred)
- Verdict: **APPROVED**

## 1. `clean verify` claim — verified without re-running

- `core/target/surefire-reports/*.txt`: **137 report files**, all timestamps
  Dec 16 18:59–19:00 in a single contiguous window (earliest `1797443958`,
  latest `1797444001`) — consistent with one `clean verify` run.
- Summed `Tests run` across all `.txt` reports: **total=1135, failures=0,
  errors=0, skipped=0** — matches the implementer claim exactly.
- `core/target/classes` and `core/target/test-classes` exist, timestamped
  18:59 (post-clean build).
- `core/target/japicmp/japicmp-compat-report.{diff,html,md,xml}` generated
  19:00; `core/pom.xml:287-289` confirms all `breakBuildOn*` are `false`
  (advisory, non-gating). Baseline-sha mechanism present at pom.xml:253-275.

## 2. `research/acceptance-evidence.md` — spot-checked 8+ mappings

All cited artifacts exist on disk and support the claims:

- **C1/C3/C4**: `interfaces/registry/` (6 files) + `core/registry/` impls +
  test counts verified — `RegistryModuleTest` 8, `RegistryManagerModuleTest`
  7, `RegistryProtectionTest` **9** (doc says 8 — trivial undercount, in the
  safe direction), `RegistryConcurrencyTest` 7, `RegistryOperationEventTest`
  10, `RegistryBootstrapModuleTest` 12 — all present.
- **C2**: `RegistryBootstrapModule` is genuinely wired —
  `CoreStarterModule.java:95` instantiates it; `ModuleManager` exposes
  `getRegistryManager`/`registerConsumerRegistryStore` (3 call sites).
- **C6/C15**: `ExecutionManagerDispatchFailureRegressionTest` (3 @Test) and
  `ExecutionWorkloadRegistryStoreTest` (2) exist.
- **C16**: `HttpResponseBodyBudgetModule.java` + `HttpResponseBodyReaderModuleTest`
  (8) exist; CHANGELOG `[2.0.0-beta-01]` section carries the ur-* bullets
  (verified lines 6-167).
- **C9/C12/C17/C18**: line counts match exactly —
  `concurrency-model.md` 469, `log-channel-inventory.md` 201,
  `break-inventory.md` 204, `ur-test-evidence.md` 169,
  `dev-defects-verification.md` 165.
- **Reconstruction caveat is honest**: the header (lines 7-12) explicitly
  states the source spec text is not in the repo and criteria were rebuilt
  from the plan mapping; every pointer is checkable. This satisfies the
  "none claimed without evidence" acceptance rule.
- **No hand-waved criterion found** among C1–C20; residual gaps (G-1..G-3,
  `getRegistryStore` widened surface, tombstone retention) are explicitly
  documented as tracked/non-blocking in §D.

## 3. `docs/api/interfaces/registry.md` — edit verified accurate

Header now reads "implemented (ur-01..ur-19 wave, uncommitted on `dev`)"
with correct pointers to `RegistryBootstrapModule` wiring and
`ModuleManager.getRegistryManager()`/`registerConsumerRegistryStore`
usage (lines 4-13, 117-128). Contract signatures match the real interfaces;
the stale "no production call sites" claim is gone. Footer notes the ur-20
sweep. Accurate.

## 4. STATUS rows + review files

- Review files exist for every step ur-01..ur-19 (28 files incl. r1/r2 fix
  cycles); verdicts confirmed: ur-14 APPROVED, ur-15 APPROVED, ur-16-r2
  APPROVED, ur-17-r2 APPROVED, ur-18 APPROVED, ur-19 CHANGES-NEEDED→
  orchestrator-upgraded APPROVED (fix verified in-file, line 75).
- **Minor hygiene note (non-blocking):** STATUS.md rows for ur-14, ur-17,
  ur-18, ur-19 read `IMPLEMENTED` rather than `APPROVED` even though their
  review files carry APPROVED verdicts; ur-20 itself is `IMPLEMENTED`
  pending this review. The implementer's "ur-01..19 APPROVED" phrasing is
  thus loosely worded vs. STATUS literal text, but the evidence file says
  "APPROVED/IMPLEMENTED per STATUS.md" which is accurate.

## 5. Publication checklist — correct vs repo rules

`acceptance-evidence.md` §E records (not executes): user approval → split
commits on `dev` → push on explicit request → wait green CI on `dev` →
promote to `main` only after green CI → tag `2.0.0-beta-01`. Matches
`AGENTS.md` (dev-first, no main until green CI) and the global git-workflow
rule (split logical commits, never sweep unrelated work, no main commits).
`git status` confirms ~300 modified/untracked files uncommitted on `dev` —
nothing was committed or pushed by this step. Correct.

## 6. Findings / observations

- No Part XV criterion appears uncovered or hand-waved; every C-row maps to
  verified on-disk artifacts.
- Non-blocking nits: RegistryProtectionTest has 9 tests vs. documented 8;
  four STATUS rows could be flipped IMPLEMENTED→APPROVED for consistency.
- The uncommitted wave is large (~300 files); the split-commit plan in §E is
  the right shape and must be executed carefully at publication time.

**Verdict: APPROVED** — ur-20 satisfies its acceptance criteria; publication
remains correctly gated on explicit user request.
