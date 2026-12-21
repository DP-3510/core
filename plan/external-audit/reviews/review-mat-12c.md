# Review — mat-12c (docs consistency pass)

**Verdict: APPROVED**
Date: 2026-12-17. Reviewer: independent subagent. Branch: `dev`.
Artifacts reviewed: `plan/external-audit/research/docs-consistency-report.md`,
STATUS.md mat-12c entry, the 5 edited evergreen docs pages.

## Verification results

### 1. Command-name fixes — VERIFIED against source
`core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java`:
- `:136` `$ rb-tools` → `RebuildToolsCommand`, `:137` `$ rb-modules` →
  `BuildModulesCommand`, `:138` `$ ld-ntw-sec` → `LoadNetworkSecretsCommand`,
  `:125` `$ log-audit` → `LogsAuditCommand`. Doc now uses exactly these names;
  zero stale `build-modules`/`rebuild-tools`/`load-network-secrets`/
  `logs-audit` strings remain in evergreen `docs/` (remaining `buildLx*` hits
  are legitimate `LxModuleBuilderControllerInt` contract references in
  `api/interfaces/modules.md`, `architecture/module-orientation.md`, and the
  corrected explanatory bullet in `module-dependency-graphs.md:485-490`).
- Method attribution: `BuildModulesCommand.java:24-25` calls
  `buildBasicModulesWithResult()` + `buildAdditionalModulesWithResult()`;
  `LoadNetworkSecretsCommand.java:15-16` calls `loadEnvSecrets()` +
  `loadRemoteSecrets()`; `buildLxModules`/`buildLxTools` confirmed as the
  `LxModuleBuilderControllerInt` entry points in
  `builders/ModuleBuilderControllerModule.java:69,213`. Matches the doc fix.

### 2. Log-pipeline interfaces — VERIFIED
All 4 contracts exist in `interfaces/logging/`:
`LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`,
`LxLogRouterInt`, with signatures matching the new doc sections
(`generate` → `ProcessingResult<LogEvent<T>>`, `intercept`/`process` →
`ProcessingResult<LogEvent<?>>`, router `registerRoute`/`unregisterRoute`/
`route`). Implementing modules confirmed on disk:
`tools/debugging/LogEvent{Generator,Processor,Router,Pipeline}Module.java`.

### 3. Counts — VERIFIED by direct count
`interfaces/` = 88 files = 84 `Lx*Int` + `lifecycle/Processing.java` + 3
`interfaces/registry` enums; `execution/spi/` = 11 interfaces (+package-info).
Total 99 — doc math is exact. `logging` row 6→10 and `registry.md`
ur-01..ur-19→ur-20 confirmed in the files.

### 4. docs/2.0.0 untouched by this step — VERIFIED
`git status` shows pre-existing `docs/2.0.0/` modifications, but mtimes are
16:10–18:54, all BEFORE the mat-12c edits at 20:07–20:10 (report + 5 doc
pages). Zero edits attributable to this step.

### 5. Spot-checks of "verified accurate" claims — PLAUSIBLE/CONFIRMED
- `module-registry.md` fixed-root table vs `ModuleManagerModule.java:52-72`:
  5 `FIXED_ROOT_KEYS` (module-registry, terminal, terminal-progress-controller,
  network-request-sender, registry-manager), 4 `FIXED_ROOT_PAIRS`,
  registry-manager keyed-only — doc table matches exactly.
- `docs/README.md`: core/api/reference rows correctly updated to
  populated/partially-populated with accurate gap descriptions; guides/ +
  operations/ remain `*planned*`; transition blockquote correctly records
  residual migration scope; known-violation comment still accurate (check-docs
  reports exactly those 2 violations).

### 6. Gate — GREEN
`bash tools/docs/check-docs.sh` re-run by reviewer: markdownlint 0 issues /
258 files, check-links OK (258 files, 2 documented known-violations),
check-mermaid OK (20 blocks). "docs checks: OK".

### 7. Flagged residual scope — ACCURATELY DESCRIBED
Confirmed: `docs/2.0.0/` retains `usage/`, `integration/`, `getting-started.md`,
`migration.md`, `known-issues.md`, `platform-support.md`, `execution/`,
`performance/`, `network/`, `logging/`, `terminal/`, `conventions/`,
`components/`, `arguments/` — none migrated to the top-level tree. STATUS.md:73
shows doc-07 is a PENDING EPIC whose spec (sections/05:174-185) covers
"maintenance cadence, review ownership, freshness checks" — it does NOT
explicitly claim the migration-copy scope, so the flag that "doc-07 or a new
doc-* step must claim this scope" is correct and necessary. MIGRATION_MAP
status-column absence confirmed. "uncommitted on dev" annotations are
literally true today; deferral to publication sweep is reasonable.

## Minor observations (non-blocking)
- Report §3.3 says `registry.md` documented "6 of 10" for logging and the
  registry row count of 6 is consistent with `interfaces/registry` contents.
- The deferred items are honestly flagged rather than silently absorbed —
  appropriate for a consistency pass whose spec is verify+fix, not migration.

## Conclusion
All claimed fixes verified against source; no `docs/2.0.0/` edits by this
step; gate green; residual migration scope accurately flagged for the
orchestrator/doc-07 to own. **APPROVED.**
