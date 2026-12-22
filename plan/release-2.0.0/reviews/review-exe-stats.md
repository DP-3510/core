# Review — EXE-STATS residual fix (ExecutionStatsCommand + docs corrections)

- **Step:** EXE-STATS KNOBS + DOCS-CORRECTION (release-2.0.0)
- **Stage:** review r1
- **Date:** 2026-12-22
- **Verdict:** APPROVED

## Evidence inspected

### Code — `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/ExecutionStatsCommand.java`

- New `printExecutionConfigurationSection()` (lines 104–119) prints
  `EXECUTION_MODULE_ARE_SET`, `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`,
  `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` via
  `ModuleManager.getExecutionModule()`; wired into `printStatsSection()`
  between the existing Execution and Metrics-series sections (line 71).
- `resolveExecutionModule()` (lines 121–134) mirrors
  `BatchDistributionStrategyModule.resolveExecutionModule()`
  (BatchDistributionStrategyModule.java:338–351) exactly: registered module
  wins, `null` or failed lookup → `new ExecutionModule()` defaults
  (1024/30000, ARE_SET=false — ExecutionModule.java:57–68). Printed values
  therefore always match what the next `createBatchDistributor()` resolves.
- Section follows file conventions: `LinkedHashMap` rows +
  `Output.printSection`, per-section try/catch converting to
  `ProcessingResult.error(LogStatus.EXCEPTION, ...)` — consistent with
  `printExecutionSection`/`printMetricsSeriesTable`.
- `fetchCommandDocs()` long description updated (line 61) to mention the
  `EXECUTION_MODULE_BATCH_*` bounds; class javadoc documents build-time /
  `$ rb-modules` semantics.
- No secret material involved (ints/boolean); no redaction concern.
- `getExecutionModule()` is a plain registry lookup
  (ModuleManager.java:380–382 → `getModule`), not a lazy constructor —
  consistent with the class's "never the lazy getter" contract.

### Tests — `ExecutionStatsCommandTest.java`

- `testProcessingPrintsBatchConfigurationDefaultsWithoutModule`
  (`removeModule(ExecutionModule.class)` → asserts section header + keys +
  `1024`/`30000`) and `testProcessingPrintsConfiguredBatchBounds` (18-arg
  ctor with 777/1234 → asserts verbatim values) cover both branches.
- Fixture saves/restores `ModuleManager.getExecutionModule()` via the
  existing generic `restoreTyped` — argument order of the 18-arg ctor in the
  test matches `ExecutionModule.java:182–201` exactly.
- **Reviewer-run verification:** `mvn test -Dtest='ExecutionStatsCommandTest,*Stats*CommandTest'`
  from `core/core` → **Tests run: 29, Failures: 0, Errors: 0**
  (ExecutionStatsCommandTest 6/6; PerfStats 7, AdditionalModulesStats 4,
  FileLoggingStats 3, RootProtectionStats 3, TerminalStats 3,
  SecurityStats 3). BUILD SUCCESS.

### Docs — build-time semantics

Spot-checked three corrected pages plus index/mirror spots:

- `docs/reference/configuration/variables/execution/EXECUTION_MODULE_BATCH_QUEUE_CAPACITY.md`
  and `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS.md` (plus the two
  `docs/2.0.0/arguments/execution/` mirrors — verified identical wording):
  Purpose now states the value is an `ExecutionModule` field latched at
  module build, `$ env-edit` needs `$ rb-modules` rebuild, and the
  distributor resolves via `ModuleManager.getExecutionModule()` — "never a
  live env read". Used-by/Stored-in rows and Type/overflow-policy claims
  match `ExecutionModuleBuilder` (parseInt `< 1` fails build;
  parseLong any value) and `WorkloadBatchDistributor.offerBatch`
  (offer-with-timeout when `> 0`, blocking `put` when `<= 0`,
  error `ProcessingResult` on timeout — BatchDistributionStrategyModule.java:252–267).
- `docs/2.0.0/migration.md` §6 env bullet (~line 313) and its
  `docs/guides/migration.md` mirror: both `BATCH_*` knobs described as
  `ExecutionModule` fields parsed once by `ExecutionModuleBuilder`,
  rebuild required, latched-module resolution per run — matches code.
- `docs/2.0.0/known-issues.md` (~line 333) and
  `docs/operations/known-issues.md` (~line 452): bounded-queue entries now
  state block-with-timeout-then-fail-fast and the rebuild requirement.
- Group READMEs (`arguments/execution/README.md`,
  `variables/execution/README.md`), master indexes (`variables/README.md`,
  `arguments/README.md`), and `reference/configuration/README.md` updated;
  configuration README now says "three exceptions" (line 10) with the two
  BATCH vars no longer listed as live-resolved.
- Grep sweep: no remaining "live-resolved"-style claim for the two vars —
  the only `live env read` hits are negations ("never a live env read").
- **Reviewer-run verification:** `bash tools/docs/check-docs.sh` →
  markdownlint 0 issues, check-links OK, check-mermaid OK,
  check-freshness OK → **"docs checks: OK"** (SKIP lines are pre-existing
  renamed SSL/Vault page skips, unrelated).

### Scope

Minimal: one new section + resolver + docs/javadoc strings in the command;
two tests + fixture save/restore; docs corrections confined to files that
asserted the stale semantics (the earlier docs-sweep review's blocking
finding). No unrelated edits.

## Findings

None blocking.

## Non-blocking observations

- The defaults test asserts substring `1024`/`30000`, which could
  theoretically match unrelated output rows; acceptable given the section
  header + key assertions anchor it.
- `EXECUTION_MODULE_ARE_SET` prints `false` for the absent-module fallback
  (default ctor sets `ARE_SET=false`, ExecutionModule.java:68) — arguably
  informative (distinguishes "no module" from "built module"), consistent
  with the field's purpose; no change needed.

## Re-review required

No — APPROVED as-is.
