# mat-12c — Docs consistency report (doc-01..doc-06 outputs vs current source)

Scope per `mat-12-decomposition.md` §1 mat-12c: verification + fix pass over the
post-migration docs tree against the CURRENT source tree (post-UR wave,
post-ki-*/mat-* fixes). Not a rewrite. Date: 2026-12-17. Branch: `dev`.
`docs/2.0.0/` frozen snapshot untouched (zero edits).

## 1. Gate result

`bash tools/docs/check-docs.sh` — GREEN end-to-end, before and after fixes:
markdownlint 0 issues / 258 files; check-links OK (258 files, 2 documented
known-violations = `docs/README.md` planned-dir links `guides/` +
`operations/`); check-mermaid OK (20 blocks).

## 2. Pages checked (spot-verification)

| Page | What was verified | Result |
|---|---|---|
| `docs/README.md` | IA table status column vs actual populated dirs; reading-order links; known-violation comment | 3 stale `*planned*` cells fixed (see §3.1) |
| `docs/MIGRATION_MAP.md` | Map targets vs actual `docs/` tree | No status column exists; residual pending copies recorded in §5 — flagged, not fixed (doc-07 scope) |
| `docs/development/onboarding.md` | Every command vs `core/pom.xml` + `docker/java-21/docker-compose.yml` + `ci.yml`: enforcer `[21,22)`/`[3.8,)` (`pom.xml:142,145`), Surefire `excludedGroups` default `slow,concurrency,integration` (`pom.xml:53,200`), profiles `slow-tests`/`concurrency-tests`/`integration-tests`/`all-tests` (`pom.xml:418-441`), `benchmarks` (6 JMH classes, `pom.xml:488-493`), `mutation` PIT (`pom.xml:520`), `security-scan` CVSS≥7 + `NVD_API_KEY` (`pom.xml:571-580`), JaCoCo path, docker-compose `env_file` list (8 files match `core-env/*.env.example`), `npm ci --prefix tools/docs` + `check-docs.sh` (ci.yml `docs` job :65-89) | Accurate — no changes |
| `docs/development/versioning.md` | Evergreen-vs-frozen rules, copy semantics, release-cut convention vs exec-mgmt `sections/17-verification-publication.md` | No contradiction — §17 owns release mechanics (branches/commits/gates), versioning.md owns docs-tree rules; disjoint. No changes |
| `docs/core/module-registry.md` | Fixed-root table vs `ModuleManagerModule.java:52-72` (5 `FIXED_ROOT_KEYS`, 4 `FIXED_ROOT_PAIRS`, `registry-manager` keyed-only), per-method guard asymmetry, `seedDefaults()`/`resetForTests()`, `LxSecretStoreInt`→`SecretManagerModule` seed (`:592`), `CoreVersion` `core-version.properties`/`"unknown"` fallback | Accurate — no changes |
| `docs/core/module-dependency-graphs.md` | Command names in mermaid + prose vs `CommandSetterModule.java:83-139`; `buildLx*` vs `build*WithResult` call graph | 4 stale items fixed (see §3.2) |
| `docs/api/README.md` + all 13 `api/` pages | Per-package type counts vs `interfaces/` tree; interface coverage | logging count 6→10 + 4 missing pipeline contracts documented; totals corrected (see §3.3) |
| `docs/api/interfaces/registry.md` | ur-wave status note | wave range updated ur-01..ur-19→ur-01..ur-20 |
| `docs/core/universal-registry.md`, `docs/architecture/*`, `docs/core/*` (remaining), `docs/reference/configuration/README.md`, `docs/testing/*`, `docs/development/README.md` | Identifier-level sweep: every `*Module`/`*Int`/`*Registry*`/env-var/`$ command` token in evergreen docs diffed against `core/src/main/java` | Clean — see §4 |

## 3. Fixes applied (all in evergreen `docs/`, zero `docs/2.0.0/` edits)

### 3.1 `docs/README.md` — stale IA status cells
- `core/` row: `*planned*` → `partially populated` (9 gap-fill pages landed via
  doc-03a/b/d; feature deep-dives still pending).
- `api/` row: `*planned*` → `populated` (doc-03b pages + doc-03c Javadoc).
- `reference/` row: `*planned*` → `partially populated` (doc-04a config
  reference landed; `reference/conventions/` + command registry pending).
- Transition-status blockquote updated: doc-03..doc-06 have landed; remaining
  `docs/2.0.0/` copies recorded as residual migration scope.

### 3.2 `docs/core/module-dependency-graphs.md` — pre-REN-04 command names + wrong method attribution
- Mermaid node labels: `$ build-modules` → `$ rb-modules`,
  `$ rebuild-tools` → `$ rb-tools`,
  `$ load-network-secrets` → `$ ld-ntw-sec`
  (registered names per `CommandSetterModule.java:136-138`; old names have no
  aliases). Label method names corrected to `buildBasicModulesWithResult` +
  `buildAdditionalModulesWithResult` and `loadEnvSecrets`+`loadRemoteSecrets`
  (`BuildModulesCommand.java:24-25`, `RebuildToolsCommand.java:16-17`,
  `LoadNetworkSecretsCommand.java:15-16`).
- Prose bullet: `buildLxModules()`/`buildLxTools()` are the
  `LxModuleBuilderControllerInt` contract entry points (`ModuleBuilderControllerModule.java:69,213`)
  composing the same sub-steps — they are NOT what the terminal commands call
  (commands invoke the `*WithResult` sub-methods directly; `buildLx*` has zero
  in-repo callers — upper-layer contract). Rewritten accordingly.

### 3.3 `docs/api/interfaces/logging.md` + `docs/api/README.md` — UR-wave interface drift
- The ur wave added 4 log-pipeline contracts
  (`LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`,
  `LxLogRouterInt` — `interfaces/logging/`, implemented by
  `LogEventGeneratorModule`/`LogEventProcessorModule`/`LogEventRouterModule`,
  consumer-implemented interceptor registered on `LogEventPipelineModule`)
  AFTER doc-03b's "100% interface coverage" pass. `logging.md` documented only
  6 of 10 package types.
- Fix: 4 new contract sections added (signatures verified against source),
  built-in-implementations header extended, `$ logs-audit` → `$ log-audit`
  (`CommandSetterModule.java:125`, `LogsAuditCommand`), Last verified →
  2026-12-17.
- `api/README.md`: logging row 6→10; registry row de-staled (`**New (ur-01,
  uncommitted)** — the UR wave will extend it` → landed description + link to
  `core/universal-registry.md`); totals corrected — **99 types** = 88 files in
  `interfaces/` (84 `Lx*Int` + `Processing` + 3 registry enums) + 11
  `execution/spi/`; noted the +7 post-mat-02 delta (3 registry + 4
  log-pipeline). Last verified → 2026-12-17.
- `docs/api/interfaces/registry.md`: status note ur-01..ur-19 → ur-01..ur-20.

## 4. UR-rename / pre-UR drift sweep — method + result

- Extracted every PascalCase identifier ending in a code-role suffix
  (`Module|Int|Registry|Manager|Store|Controller|Builder|Command|…`) from all
  evergreen docs (excluding `docs/2.0.0/`) and diffed against
  `core/src/main/java` filenames + nested-type grep. 21 unmatched tokens —
  ALL legitimate: JDK types (`BodyHandler`, `KeyStore`, `X509TrustManager`),
  consumer-side example names (`L1AppStarter`, `L2AppStarter`,
  `L2CommandSetterModule`, `L2HelpCommand`, `RemoteModuleSetter`,
  `ValidateIntegrityCommand`, `MyAdapter`, `XModule`, `XModuleBuilder`),
  glob fragments (`*ModuleBuilder`, `*TerminalProgress*RendererModule`,
  `Lx*ConfigurationInt` family), nested types (`LogStatus`, `OutputStatus`,
  private `DeferredResult<T>` in `RegistryModule`/`RegistryManagerModule`),
  and prose fragments. **No stale pre-UR class/store names found** —
  `ModuleManagerModule`/`RegistryManagerModule`/`RegistryModule` etc. are all
  current names; the UR wave kept the module-registry names and added
  `core/registry/` + `interfaces/registry/` alongside.
- Env-var sweep: every `UPPER_SNAKE` token in evergreen docs diffed against
  string literals in `core/src/main/java` — all resolve (fragments are suffix
  references or Java constant names like `DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES`,
  `TYPED_MODULES`/`ADDITIONAL_MODULES` map names, not env vars).
- Terminal-command sweep: every `$ cmd` in evergreen docs diffed against
  `CommandSetterModule.java` registrations — 4 stale names found and fixed
  (§3.2, §3.3); remaining doc-only commands are clearly-marked consumer-side
  examples in `api/interfaces/{commands,lifecycle,terminal}.md`.
- Old rename leftovers (`*_CONFIGURATIONS_*`, `ConfigurationsBuilder`,
  `buildLxConfigurationModules`, `rb-config`, `BuildConfigurationsModulesCommand`)
  in evergreen docs: **zero hits** — REN-01..08 fully propagated.

## 5. Residual issues deferred (flagged, not fixed)

1. **Unmigrated `docs/2.0.0/` areas** — per MIGRATION_MAP, still living only in
   the frozen snapshot: `usage/`→`guides/`, `integration/`→`guides/integration/`,
   `getting-started.md`/`migration.md`→`guides/`, `known-issues.md`/
   `platform-support.md`/`terminal usage`→`operations/`, `execution/`,
   `performance/`, `network/`, `logging/`, `terminal/` feature deep-dives →
   `core/` subdirs, `conventions/`→`reference/conventions/`, `components/`
   split pages→`api/`+`core/`, `arguments/` per-var pages→
   `reference/configuration/variables/` (+8 group READMEs). doc-03..06 landed
   gap-fill/index pages but did NOT execute these copies; no STATUS row owns
   them → **doc-07 (PENDING) or a new doc-* step must claim this scope**.
   `docs/README.md` now says so explicitly.
2. **`docs/MIGRATION_MAP.md` has no status column** — the decomposition
   anticipated one; the map remains a pure target table. Recommend doc-07 add
   per-row status when it consumes the map.
3. **`docs/core/README.md` lines 31-33** still describes the pending deep-dive
   migration in future tense — accurate, left as-is (covered by item 1).
4. **Uncommitted-state annotations** (`uncommitted on dev` in
   `api/interfaces/registry.md`, mat-12a's testing pages) are literally true
   today (whole initiative is uncommitted on `dev`) but will need a sweep at
   the §17 publication commit — noted for mat-12e/doc-07, not edited (the
   annotation is honest now).
5. **`docs/2.0.0/` frozen snapshot contains pre-UR names** (e.g.
   `ModuleManagerModule` references in `components/`, old command names) —
   expected: it is the frozen 2.0.0-line snapshot; per MIGRATION_MAP it is
   reconciled at the next release cut, NOT edited now. No action.

## 6. Files changed

- `docs/README.md` — IA status cells + transition blockquote
- `docs/api/README.md` — logging/registry rows + totals + Last verified
- `docs/api/interfaces/logging.md` — +4 pipeline contract sections, impl
  header, `$ log-audit` fix, Last verified
- `docs/api/interfaces/registry.md` — ur-01..ur-20 status note
- `docs/core/module-dependency-graphs.md` — 3 mermaid command labels + method
  names, `buildLx*` prose correction
- `plan/external-audit/research/docs-consistency-report.md` — this file
- `plan/external-audit/STATUS.md` — evidence log entry (mat-12c → IMPLEMENTED)

No `src/`, `pom.xml`, CI, or `docs/2.0.0/` changes. No commits.
