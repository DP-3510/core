# Review — ir-02 (docs actuality audit, both halves) + ir-03 (verification)

- Step ids: ir-02, ir-03
- Stage: docs / verification
- Review round: 1
- Date: 2026-12-16
- Reviewer: independent subagent

## Verdict: CHANGES_REQUESTED

The audits themselves are accurate and well-scoped — every claimed fix I spot-checked
verified against source, the diff is docs-only, `git diff --check` is clean, and a fresh
`mvn -B -ntp -f core/pom.xml clean verify` passes (BUILD SUCCESS, Tests run: 975,
Failures: 0, Errors: 0, Skipped: 0 — identical to the ir-01 baseline). One blocking
finding: the uncommitted `CHANGELOG.md` edits fixed some stale class names but left
~13 instances of the same defect, including in the current `[2.0.0-beta-01]` section.

## Evidence inspected

- `git status` / `git diff --stat`: 24 modified files, all `.md`/`CHANGELOG.md`/`README.md`
  (23 docs + CHANGELOG + root README). **No production code, no interface files.**
  `git diff --check` clean. Untracked `AGENTS.md` and `orch/` are pre-existing and not
  part of the diff (same caveat as review-ir-01: must not be swept into publication).
- Audit logs: `plan/interfaces-reorg/research/ir-02a-docs-audit.md` (12 issue groups),
  `ir-02b-docs-audit.md` (8 issues).
- Accuracy spot-checks performed by reviewer against source (all PASS):
  1. `TerminalSessionCaptureControllerModule` exists (`tools/debugging/`).
  2. `TerminalModule.placeCommand`/`normalizeCommandName`/`invokeCommand`/
     `interruptActiveCommand` exist (`terminal/TerminalModule.java`).
  3. `CoreBootstrapProgressModule.TOTAL_STEPS = 14`,
     `FULL_BOOTSTRAP_SKIPPED_STEPS = 7` — the 14-unit / 7-skipped doc claims are exact.
  4. `LxProgressControllerInt` exists at `interfaces/progress/`; no
     `LxTerminalProgressControllerInt` file remains.
  5. `LogAuditTargetResolverModule`, `ConsoleControllerModule` (+`restoreConsole()`),
     `ModuleBuilderControllerModule` (+`buildHttpClient(HttpClientKind)`),
     `TransientProgressFooterControllerModule`, `TerminalCommandControllerModule`,
     `FileLoggingControllerModule.start()` (no `startWithResult` anywhere),
     `ShutdownControllerModule.shutdown`, `PerformanceTuningModule` in `modules/`
     (not `modules.perf`), `LogOutputModule.getInstance().setSink/resetSink` +
     `LxLogSinkInt` — all verified.
  6. Command contracts: `$ env` → `EnvListCommand implements LxNonInteractiveCommandInt`;
     `$ log-audit` → `LogsAuditCommand implements LxCommandInt` (interactive) — the
     CHANGELOG correction is accurate.
  7. `HTTP_RESPONSE_MAX_BODY_BYTES` row: env parsed in `ClientsModuleBuilder`,
     default `1073741824` = `ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES`,
     linked arg page exists.
  8. known-issues seeded-modules list now matches `ModuleManagerModule` constructor
     seed set exactly (9 consumer-visible entries; `ModuleManagerModule` self-registration
     is a fixed root and correctly excluded).
  9. Interface counts: 78 files under `interfaces/` (11 subpackages), 11 `execution/spi/`
     interfaces + package-info, `lifecycle/ShutdownHandler`,
     `modules/perf/MemoryAllocationProbeInt` → 91 total — matches module-orientation.md.
  10. Subpackage FQNs resolve: `interfaces.progress.{LxProgressSessionInt,
      LxProgressControllerInt,LxProgressTaskInt,LxProgressContextualCompletionInt}`,
      `interfaces.logging.LxLogAuditVisitorInt`, `interfaces.execution.LxBatchGeneratorInt`,
      `interfaces.environment.LxEnvironmentInt`.
  11. `PerformanceMetrics` has `DIRECT_BUFFER_USED_BYTES` /
      `ALLOCATION_RATE_BYTES_PER_SEC`; `PerformanceLineBuilderModule.build` returns
      `ProcessingResult<TerminalFooterLine>`; `CoreRuntimeStatus` has the three added
      `*_AVAILABLE` fields; `CoreBootstrapModule.Builder.environment(LxEnvironmentInt)`.
  12. `expl/` diffs verified: `ShutdownControllerModule.shutdown`,
      `VaultServerAdapterModule`/`NetworkSecretsLoaderModule` names, corrected
      `../../docs` link depth, nested-session semantics text.
  13. `migration.md` edits: only right-hand (new-name) targets updated to role
      subpackages; left-column historical `interfaces.LxX` shorthand intentionally kept.
- Residual-staleness greps across `docs/`, `expl/`, `README.md`: **clean** — no flat
  `interfaces.Lx` refs outside migration.md's historical left column, no bare
  `Terminal.`/`ConsoleController`/`CoreStarter`/etc. class references. All remaining
  hits are `*Module` forms, method names, or intentional historical tables.
- `mvn -B -ntp -f core/pom.xml clean verify` re-run by reviewer: **BUILD SUCCESS**,
  975 tests, 0 failures/errors/skips.

## Blocking findings

### B1. `CHANGELOG.md` — residual stale class names throughout the edited file

The uncommitted CHANGELOG diff corrected ~10 instances (`TerminalProgressController`→
`TerminalProgressControllerModule`, `LxTerminalProgressControllerInt`→`LxProgressControllerInt`,
`CoreBootstrapProgressController`→`CoreBootstrapProgressModule` + 13→14 units,
`$ log-audit`/`LxNonInteractiveCommandInt` claim, `ConsoleControllerModule`,
`ModuleBuilderControllerModule`, `TransientProgressFooterControllerModule` ×2,
`TerminalCommandControllerModule`, `TerminalModule.invokeCommand`) but missed the same
defect class at these lines — every named class below **does not exist** (only the
`*Module` form does; verified via `find core/src/main/java -name '<X>.java'`):

| Line | Section | Current (stale) | Should be |
|------|---------|-----------------|-----------|
| 24 | `[2.0.0-beta-01]` Breaking | `CoreStarter.processing()` | `CoreStarterModule.processing()` |
| 151 | `[1.5.1]` | `TerminalProgressRunner.processing(...)` | `TerminalProgressRunnerModule.processing(...)` |
| 170 | `[1.5.1]` | `CoreStarter` | `CoreStarterModule` |
| 179, 188 | `[1.5.1]` | `PerformanceMonitor` (×2) | `PerformanceMonitorModule` |
| 232 | `[1.5.1]` Fixed | `TerminalSessionCaptureController.captureDirectWrite` | `TerminalSessionCaptureControllerModule.captureDirectWrite` |
| 272 | `[1.5.1]` Fixed | `Terminal.stop()` | `TerminalModule.stop()` |
| 274 | `[1.5.1]` Fixed | `TerminalInputStream` | `TerminalInputStreamModule` |
| 281 | `[1.5.1]` Fixed | `ShutdownController.shutdown(...)`, `PerformanceMonitor` | `ShutdownControllerModule.shutdown(...)`, `PerformanceMonitorModule` |
| 284 | `[1.5.1]` Fixed | `HttpRequestSender` | class removed entirely — rephrase against the current sender (`NetworkRequestSenderModule`/`LxNetworkClientInt`) or keep as a clearly historical reference; implementer to decide consistent with sibling edits |
| 361–362 | `[1.5.0]` Fixed | `CoreBootstrap`, `CoreStarter` | `CoreBootstrapModule`, `CoreStarterModule` |

Notes for the fix:
- Do **not** touch `[1.4.5]` (lines ~372+): explicitly historical pre-migration section;
  lines 399/411 `CoreBootstrap`/`ShutdownController` there are correct as history.
- Line 31 `tools/other/HttpRequestSender` ("moved from … to …") is a legitimate
  historical rename record — leave as-is.
- All touched sections are `- Unreleased` SNAPSHOT lines, so name corrections there are
  consistent with the audit's approach; no released-version history is being rewritten.

## Non-blocking observations

1. **Attribution gap**: neither audit log claims `CHANGELOG.md` — ir-02a explicitly
   deferred it ("owned by ir-02b"), ir-02b's file list omits it. The CHANGELOG edits
   exist in the worktree regardless of author; whoever owns publication should ensure
   B1 is fixed (or a follow-up step scheduled) before this diff is committed, and
   STATUS.md should record which step produced the CHANGELOG edits.
2. Audit open questions (sec-stats/allsec-stats description mismatch; metrics-interface
   catalog grouping; `arguments/README.md` "since 1.5.0" nuance) are reasonable
   deferrals — logged, not doc errors.
3. Root `README.md` diff is much larger than the 2 edits ir-02a logged (a substantial
   rewrite of the compatibility/feature-highlight sections). Spot-checked claims are
   accurate (`configurations_secrets_managment`→`modules_secrets_management` rename
   confirmed in migration.md §2/§8; `buildBasicModules`/`setBuildInCommands` exist only
   as `ProcessingResult`-returning forms). Likely a prior uncommitted pass; content is
   correct, but the audit log under-reports the README change surface.

## Verification evidence produced by this reviewer

- `git status`, `git diff --stat`, `git diff --check` (clean), full `git diff` of all
  24 files (read).
- ~20 targeted source greps/finds listed above.
- `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, 975/0/0/0.

## Required after fixes

One more review pass on the CHANGELOG residuals only (B1) — no re-audit of the rest
needed unless the fix touches other files.

---

# Round 2 — focused re-review of B1 (CHANGELOG residuals) — 2026-12-16

## Verdict: CHANGES_REQUESTED (round 2 — 3 residual misses found in final sweep)

The orchestrator's fix resolved every B1 table item and the second-sweep additions are
accurate, but my exhaustive backticked-identifier sweep of CHANGELOG lines 6–371 found
three remaining defects of the same class.

## Verified fixed / correct

- All B1 rows now correct: `CoreStarterModule.processing()` (:24),
  `TerminalProgressRunnerModule.processing` (:151), `CoreStarterModule` (:170, :362),
  `PerformanceMonitorModule` (:179, :188, :281), `TerminalSessionCaptureControllerModule`
  (:232), `TerminalModule.stop()` (:272), `TerminalInputStreamModule` (:274),
  `ShutdownControllerModule.shutdown` (:281), `NetworkRequestSenderModule` (:284 —
  rephrased, no longer names the removed `HttpRequestSender`), `CoreBootstrapModule` (:361).
- Second-sweep items verified: `PerformanceLineBuilderModule` exists;
  `PerformanceModule`/`PerformanceModuleBuilder`/`PERFORMANCE_MODULE` are the real
  names/key (`ModuleManager.java:214`); `PerformanceConfigurations*`/
  `PERFORMANCE_CONFIGURATIONS` confirmed absent from `src/main`; `SslSetterModule` at
  :303/:365 correct.
- `git diff --check` clean. All edits inside `- Unreleased` sections (lines <372);
  `[1.4.5]` untouched (`Environment` at :400–401/:425 correctly historical).
- Line ~31 "moved from `tools/other/HttpRequestSender`" historical rename record intact.
- `:81` `` `CommandSetter` is now `CommandSetterModule` `` correctly keeps the old name —
  it is a rename statement, same convention as migration.md left column. Acceptable.

## Method

Extracted all 155 unique backticked identifiers from CHANGELOG lines 6–371
(`sed -n '6,371p' | grep -oE '`…`' | sort -u`) and checked every class-like PascalCase
name and module-key constant against `core/src/main/java` via `find`/`grep`.

## Remaining blocking findings (same defect class as B1)

| Line | Section | Current | Should be | Evidence |
|------|---------|---------|-----------|----------|
| 210 | `[1.5.1]` | `` `Environment` `` ("override tracking in `Environment`") | `EnvironmentModule` (or `LxEnvironmentInt`) | `tools.Environment` → `tools.EnvironmentModule` per migration.md:136; no `Environment` class exists |
| 225 | `[1.5.1]` Fixed | `` `FileLogSink` `` batches writer flushes | `FileLogSinkModule` | `FileLogSinkModule` owns `FLUSH_EVERY_LINES = 10` + `flushWriters()`; no `FileLogSink` type exists |
| 286 | `[1.5.1]` Fixed | `` `CLIENTS_CONFIGURATIONS` `` module is absent | `CLIENTS_MODULE` | zero hits for `CLIENTS_CONFIGURATIONS` in `src/main`; real key/error string is `CLIENTS_MODULE` (`NetworkRequestSenderModule.java:155`) |

All other 152 identifiers verified: every `*Module`/command/interface/package/FQN name
resolves; env-var names, module keys (`PERFORMANCE_MODULE`, `PERFORMANCE_MONITOR`,
`EXECUTION_MODULE_*`, `FILE_LOGGING_*`, `PERF_*`), method names, and JDK/third-party
references (`ObjectMapper`, `JsonNode`, `ClientAuth.NEED`, `NullPointerException`,
`System.out`) all check out. `activeRuns`, `getXModule`/`setXModule`/`initXModule`,
`configs`, `Module` (suffix prose), `Processing`, `TerminalProgressState`,
`LogAuditSessionInfo`, `NetworkRequestStage`, `PerformanceMetrics`,
`PerformanceModuleBuilder`, `TerminalFooterLine`, `BuilderRegistry`,
`ModuleFactoryRegistry`, `LogSessionDirectoryNaming`, `SecretManagerModule.put`,
`ExecutionCancellationToken.checkpointVersion`, `Output.OutputStatus`,
`LogStatus.INFO/MESSAGE`, `awaitCheckpoint`, `closeScope`, `evaluateGcRequest`,
`fetchAllSeriesSnapshots`, `fetchSeriesSnapshot`, `redactSensitiveCells`,
`repeatChars`, `truncate`, `padLeft`, `padRight`, `runWorkload`,
`setEnvironmentVariable`, `storeFixedRootModule`, `use`/`useAndClear`/`get` — all
resolve to real source symbols or are legitimate prose/placeholder references.

## After fixes

Focused re-check of these three lines only; no further full sweep needed unless the
edit touches other files.

---

# Round 3 — verification of the 3 r2 residuals — 2026-12-16

## Verdict: APPROVED (round 3)

All three round-2 residuals verified fixed in `CHANGELOG.md`:

- :210 now reads `` `EnvironmentModule`: `isOverridden(key)` `` — matches
  `tools/EnvironmentModule.java` (`isOverridden`/`fetchOverriddenKeys` on `LxEnvironmentInt`).
- :225 now reads `` `FileLogSinkModule` batches writer flushes `` — matches
  `FileLogSinkModule` (`FLUSH_EVERY_LINES = 10`, `flushWriters()`).
- :286 now reads `` `CLIENTS_MODULE` module is absent `` — matches the real module key /
  error string at `NetworkRequestSenderModule.java:155`.

`git diff --check` clean. Last diff hunk ends at old line ~368; `[1.4.5]` (line 372+)
untouched. All edits confined to `- Unreleased` sections.

## Final disposition

- **ir-02 (docs actuality audit, both halves): APPROVED** — all claimed fixes verified
  accurate across three review rounds; exhaustive identifier sweep of CHANGELOG clean.
- **ir-03 (verification): APPROVED** — reviewer-produced evidence: docs-only diff,
  `git diff --check` clean, residual greps clean, `mvn -B -ntp -f core/pom.xml clean
  verify` → BUILD SUCCESS, Tests run: 975, Failures: 0, Errors: 0, Skipped: 0.
- Non-blocking carry-overs (unchanged): CHANGELOG edits' step attribution should be
  recorded in STATUS.md at publication; untracked `AGENTS.md` + `orch/` must not be
  swept into the publication commit; audit open questions (sec-stats/allsec-stats,
  metrics catalog grouping, arguments README "since 1.5.0" nuance) remain logged
  deferrals for product/plan decisions.
