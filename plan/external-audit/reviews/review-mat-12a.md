# Review — mat-12a (Engineering Guarantees Registry)

- Step: `mat-12a` — EPIC mat-12 (D28), repo `DP-3510/core`, branch `dev`
- Reviewer: independent review subagent
- Date: 2026-12-17
- Verdict: **CHANGES-NEEDED** (one factual count fix; everything else verified clean)

## Scope reviewed

- `docs/testing/guarantees-registry.md` (published page, read in full)
- `plan/external-audit/research/guarantees-registry.md` (research draft, skimmed — claim IDs, `file:line` anchors, evidence column)
- `docs/testing/README.md`, `docs/README.md` (testing row), `tools/docs/check-links.py`

## Verification performed

### 1. End-to-end entry spot-checks (~12 entries across all 8 domains)

| Entry | Result |
|---|---|
| G-EXE-04 in-flight ceiling | `ExecutionManagerModule.tryReserveInFlightSlot` (:1097) + `discardUnadmittedRun` (:1172) exist; `ExecutionManagerModuleTest` has a real concurrency leg asserting `admitted == maxWorkloads` and `maxActive <= maxWorkloads` (:498-578). Covered — honest. |
| G-EXE-01/02/03 exactly-once terminal notification | `TaskRun.tryClaimTerminalNotification`/`trySetTerminalOutcome` exist (`TaskRun.java:105,122`); `ExecutionEngineIntegrationTest` asserts `workloadFinishedCount == 1` under force-finalize (:386). Covered — honest. |
| G-CON-07 GC rate-limit atomicity | `GcControllerModule.POLICY_LOCK` single check-and-record confirmed (:214-246); `GcControllerModuleTest` exists. Covered — honest. |
| G-LFC-05 `resetForTests` | `ModuleManagerModule.resetForTests` at :557 confirmed. Covered — honest. |
| G-MEM-01 bounded series registry | `PerfMetricsRegistryModuleTest` has the 300-scope bounded-retention regression asserting `seriesCount()` returns to open-scope count (:256-277). Covered — honest. |
| G-MEM-06 resource lifecycle | `HttpResponseBodyReaderModule`, reader-thread daemon lifecycle in `NetworkRequestSenderModule.readStreamBody` (:869-960), `SttyCommandExecutorModule` all present; tests exist. Covered — honest. |
| G-NET-01/03 body caps + failure taxonomy | `HttpResponseBodyBudgetModule` (new UR-wave file) wired; `readStreamBody` enforces per-response + aggregate caps with distinct error branches; `NetworkRequestFailureClassificationTest` (29 tests) asserts retryable-stage allowlist and backoff timing. Covered — honest. |
| G-SEC TLS/secret hygiene | `SecretManagerModule.SECRET_LOCK` + `Arrays.fill` zeroing confirmed (:88-92,:140,:174); `Output.isSensitiveName` + `<redacted>` confirmed; `sanitizeUri` at `NetworkRequestSenderModule:759`. Covered — honest. |
| G-API-02 env validation | Exactly 9 `builders/env/modules/*ModuleBuilder` classes — matches "all 9" claim. Covered — honest. |
| G-API-06 terminal commands | 29 `placeCommand("$ ...")` registrations, one is the Javadoc placeholder `"$ kebab-name"` → 28 real commands. Matches claim. Partial status correctly conservative (mat-09 tests present in tree, step not APPROVED). |
| G-BLD-01..07 build/release | `core/pom.xml` confirms cyclonedx `makeAggregateBom`, japicmp report-only config, pitest `mutation` profile, surefire `excludedGroups`, `benchmarks` profile (6 JMH classes); `ci.yml` `vulnerability-scan` Trivy HIGH/CRITICAL + schedule-only dep-check confirmed. G-BLD-07 correctly `documented-limitation` per mat-12b evidence. |

### 2. Status honesty — partials and documented-limitations spot-checked

- **G-NET-02 partial** — VERIFIED honest: `readStreamBody` stall guard resets on every received byte (`lastReadBytes` tracking, :891-901); a slow-drip peer can hold the caller up to the size cap. No total time cap exists. Bound named correctly.
- **G-MEM-08 partial** — honest: OOM catch inventory is the ki-10 hot-site list; `RuntimeDegradedModeModuleTest`/`ExecutionOutOfMemoryHandlingTest`/`TerminalModuleTest` exist.
- **G-MEM-07 documented-limitation** — verified: perf `stop()` paths call `schedulerSnapshot.shutdown()` with no `awaitTermination` anywhere under `modules/perf/`.
- **G-CON-05 / G-CON-06 / G-LFC-04 / G-MEM-03 / G-MEM-05 documented-limitations** — consistent with cited research files and D-decisions; no overclaim found.
- **G-API-04 partial** — status honest (matrix has 7 partial + 2 deferred-none interface rows), but see Required fix below for a stale file count.
- No `covered` row found citing a test that doesn't assert the guarantee; every test class named in the published page exists under `core/src/test` (all ~70 cited class names verified present — zero missing).

### 3. Docs conventions

- Template sections present (Purpose / status legend / per-domain tables / Related / Last verified footer `2.0.0-beta-01-SNAPSHOT — 2026-12-17`).
- All 10 Related links resolve to existing files.
- `docs/testing/README.md` index correct; `docs/README.md:23` testing row populated accurately.
- `check-links.py` `PLANNED_TARGETS` = `{docs/guides, docs/operations}` only — `docs/testing` correctly removed; edit minimal.

### 4. `bash tools/docs/check-docs.sh`

GREEN: markdownlint 258 files / 0 issues; check-links OK (258 files, 2 pre-existing KNOWN-VIOLATIONs for planned dirs); mermaid OK (20 blocks). Matches implementer claim.

## Required fix

**G-API-04 stale interface count (published page line ~119 and research draft G-API-04).**

The page states "78 `interfaces/` files + 11 `execution/spi/` interfaces". Against the current `dev` working tree (which the registry itself claims to be verified against, incl. the uncommitted UR wave):

- `find core/src/main/java/io/github/dp3510/core/interfaces -name '*.java' | wc -l` → **88**
- Contract files (`*Int.java` + `Processing.java`) → **85** (84 `Lx*Int` + `Processing`)
- The `interfaces/registry/` package (6 files: `LxRegistryInt`, `LxRegistryManagerInt`, `LxRegistryEntryInt` + 3 enums) post-dates the mat-04 matrix, which has no §1.12 and counted 78 rows.

The "78" is the mat-04 matrix row count, not the current file count, and the parenthetical "77 `Lx*Int` + `Processing`" in the research draft is also stale. Fix: state the current count (e.g. "85 contract files across 12 subpackages, incl. `interfaces/registry/` added by the UR wave; mat-04 matrix §1 covers the original 78") or similar — and keep the `partial` status as-is since the matrix thin-row counts are still the honest basis.

## Non-blocking notes

- The research draft is gitignored (`plan/`) as documented; the published page correctly describes it as the local evidence artifact.
- G-API-06's conservative `partial` (mat-09 not yet APPROVED) is the right call; all 28 `*CommandTest` classes already exist in the tree.

## Summary

Registry structure, status honesty, code/test anchors, docs plumbing, and the docs gate are all verified sound. One stale count in the G-API-04 row must be corrected before approval.
