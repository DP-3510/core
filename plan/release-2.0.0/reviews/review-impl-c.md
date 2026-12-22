# Review — IMPL-C (config/API hardening), release-2.0.0

- Step: IMPL-C — S5 env rename, B5, B6a/B6b, B4, S6, API-M4, docs corrections
- Stage: implementation review
- Date: 2026-12-22
- Verdict: **APPROVED** (round 2; round 1 was CHANGES_REQUESTED — see below)

## Evidence inspected

- `git status`/`git diff --stat`: 232 changed paths, ~187 files in diff stat,
  45 untracked (new docs pages, 3 stats commands, ModuleBuildingModule(+Builder),
  new tests from other agents). Scope matches the implementer report.
- Env rename completeness: enumerated every `parse*("...")` literal in
  `core/src/main` — all env names are now module-prefixed; the only
  non-`MODULE`-prefixed names are `CORE_DEFAULT_PRESET_FALLBACK` (intended),
  subsystem-prefixed families (`FILE_LOGGING_*`, `HTTP_*`, `PERF_*`,
  `TERMINAL_*`, `EXECUTION_MODULE_*`, `MAIN_MODULE_*`, `*_HTTP_CLIENT_*`,
  `BUILD_*_HTTP_CLIENT`, `CLIENTS_MODULE_IS_CUSTOM`, `*_MODULE_IS_CUSTOM`)
  and values (`PKCS12`, `STRICT_PROTECTION`). No unprefixed getenv reads
  remain; no legacy fallback anywhere (clean break confirmed).
- Secret-store keys correctly kept: `KEY_STORE_PWD`, `TRUST_STORE_PWD`,
  `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN` still used as
  `secretManager` keys in `NetworkSecretsEnvLoaderModule`,
  `VaultSecretsEnvLoaderModule`, `NetworkSecretsLoaderModule`,
  `SslSetterModule`, `CustomHttpClientBuilder`, `CoreStarterModule` — with
  explanatory comments documenting the env-name/store-key divergence.
- Spot greps for `SSL_ENABLED|VAULT_USE|VAULT_PORT|TLS_VERSION|KEY_STORE_PATH`
  etc.: remaining unprefixed occurrences are Java field names
  (`networkModule.SSL_ENABLED`) and status-row display labels
  (`NetworkStatusCommand`, `VaultStatusCommand`) — documented as intentional
  (labels are field names, not env names); tests assert the labels.
- Docker/expl updated: `docker/java-21/core-env/*.env.example`,
  `expl/environment/*.env.example`, `expl/vault/vault-expectations.md`,
  `.github/ISSUE_TEMPLATE/bug_report.yml` all use new names.
- B5: `FileLoggingControllerModule.java:112-119` refuses null/empty/`not-set`
  `FILE_LOGGING_BASE_DIRECTORY` at start with a clear ERROR (the builder-side
  guard at `FileLoggingModuleBuilder.java:38` pre-existed — file unchanged).
- B6a: `MainModule.NEVER_TERMINATE_MODE` field + 5-arg ctor (4-arg delegates
  with `false`); `MainModuleBuilder` parses `MAIN_MODULE_NEVER_TERMINATE_MODE`;
  `CoreStarterModule` and `ShutdownControllerModule` now read the module
  (call-time env reads removed); new `ModuleBuildingModule`/`ModuleBuildingModuleBuilder`
  parse `CORE_DEFAULT_PRESET_FALLBACK`, wired via `ensureModuleBuildingModule`
  in `ModuleBuilderControllerModule` (rebuilt per pass, placed via
  `placeModuleByType`, failure degrades to disabled with ERROR log).
- B6b: `SecurityStatsCommand` (`$ tok-stats`), `RootProtectionStatsCommand`
  (`$ root-stats`), `FileLoggingStatsCommand` (`$ filelog-stats`) follow the
  `*StatsCommand` conventions (absent-module-defaults pattern, INACTIVE row,
  `ARE_SET`, `fetchInteractiveInput()=false`, `TerminalCommandDocs`);
  `TerminalStatsCommand` now prints `TERMINAL_MAX_CONCURRENT_COMMANDS` +
  in-flight count; `AllStatusCommand` delegates to all four new/existing
  sections; `CommandSetterModule` registers all three (count 29→32,
  `CommandSetterModuleTest` updated with `assertCommandPlaced` rows).
  ProgressModule knobs are covered inside `TerminalStatsCommand`'s
  "Terminal progress" section — the 4th "missing stats section" from the
  audit is satisfied.
- B4: `core/pom.xml` parameterizes the two japicmp break flags via properties
  (false on dev, true under `-Prelease`); `japicmp-baseline.sh` now hard-fails
  on unresolvable ref / worktree / build failure — the current-jar empty-diff
  fallback is gone (`JAPICMP_BASELINE_REQUIRED` accepted but moot);
  `ci.yml` sets `JAPICMP_BASELINE_REQUIRED=1`.
- S6: `ModuleManager.getExecutionWorkerPool()` fully removed — zero remaining
  callers repo-wide; `registerConsumerRegistryStore` keeps the void BC
  signature and delegates to new `tryRegisterConsumerRegistryStore`
  returning `ProcessingResult<Boolean>` (SECURITY-level collision surfaced);
  `requireAdditionalModule(key, Class)` typed accessor exists and is
  referenced in the collision-contract javadoc.
- API-M4: consumer-compat floor (Java 21+, Jackson 3 BOM 3.3.1, Spring Boot 4)
  added to both `docs/2.0.0/migration.md` and `docs/guides/migration.md`;
  verified `core/pom.xml` actually imports `jackson-bom:3.3.1`.
- Docs corrections verified in `docs/2.0.0/known-issues.md` +
  `docs/operations/known-issues.md`: H1 retry claim corrected
  (`HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` default false), M3
  `--change-args` prompt-vs-CLI clarified, L2 `&&`-continuation space
  exception, L3 degraded chain-exec documented (also in `usage/terminal.md`),
  M2 `[21,)` fixed in known-issues + migration + platform-support, L1
  jackson-bom 3.3.1.
- Commands run by reviewer: `bash tools/docs/check-docs.sh` → **OK**
  (633 files, markdownlint 0 issues, links OK, mermaid OK, freshness OK);
  `mvn -q test -Dtest='*Stats*CommandTest,*StatsCommand,*Config*,*ModuleBuilder*,ModuleManagerTest,*SecretsEnvLoader*,MainModuleBuilderTest,VaultModuleBuilderTest,NetworkModuleBuilderTest,FileLogging*Test'`
  → surefire reports show 198 classes / 1942 tests, **0 failures, 0 errors**
  (timestamps confirm this run). Implementer's full-suite claim 1930/0 is
  consistent with this evidence.

## Findings (blocking)

1. **Doc over-rename: secret-store keys wrongly renamed to env names.**
   The sweep renamed SecretManager key references that must stay
   `NTW_VAULT_SECRET_*`:
   - `docs/2.0.0/known-issues.md:137` and `docs/operations/known-issues.md:145`:
     "the Vault coordinate `char[]`s (`VAULT_MODULE_SECRET_PATH`,
     `VAULT_MODULE_SECRET_TOKEN`) are zeroed in the `VaultServerAdapterModule`"
     — the store keys consumed/zeroed there are `NTW_VAULT_SECRET_PATH` /
     `NTW_VAULT_SECRET_TOKEN` (`NetworkSecretsLoaderModule.java:68,175,191-192`).
   - `docs/2.0.0/components/DataLoadControllerModule.md:16` and
     `docs/core/bootstrap/DataLoadControllerModule.md:16`: "the temporary
     `VAULT_MODULE_SECRET_PATH` and `VAULT_MODULE_SECRET_TOKEN` entries are
     removed from `SecretManagerModule`" — the removed keys are
     `NTW_VAULT_SECRET_*`.
   These directly contradict the divergence this same change documents in
   `migration.md` §6, `CHANGELOG.md`, and the per-variable pages
   (`arguments/secrets/VAULT_MODULE_SECRET_*.md` correctly state the store
   key stays `"NTW_VAULT_SECRET_*"`). Fix: revert those four spots to
   `NTW_VAULT_SECRET_*` (they describe store keys, not env vars).

2. **Missing tests for new rejection/behavior branches (protocol invariant:
   every implemented behavior and every rejection branch ships tested).**
   - B5: no test exercises the new `FileLoggingControllerModule` guard
     (enabled module + null/empty/`not-set` base directory → clean ERROR,
     no `not-set/` dir created). `FileLoggingModuleBuilderTest` is unchanged
     and no `FileLoggingControllerModuleTest` exists.
   - B6b: `SecurityStatsCommand`, `RootProtectionStatsCommand`,
     `FileLoggingStatsCommand` have no dedicated test classes — every other
     command in `available_commands/status/` has one
     (`TerminalStatsCommandTest`, `NetworkStatusCommandTest`, …). The
     absent-module INACTIVE fallback path is untested. `AllStatusCommandTest`
     was not extended to cover the four new sections either.
   - `ModuleBuildingModule`/`ModuleBuildingModuleBuilder` (new config module
     + builder) have no test; `CORE_DEFAULT_PRESET_FALLBACK`
     parse-failure → disabled degradation is untested.

## Non-blocking observations

- CHANGELOG.md ~line 31: the added line `deprecated \`ModuleManager.getExecutionWorkerPool()\` accessor (use`
  starts at column 0, breaking the bullet's two-space continuation indent
  (markdownlint did not flag it, but the list item is malformed).
- Pervasive prose conflation of env names with secret-store keys:
  e.g. `docs/2.0.0/usage/configuration.md:32-33`,
  `docs/core/network/examples/mtls-ssl-setup.md:96-97`,
  `docs/2.0.0/components/HttpClients.md:19`,
  `docs/core/secrets-management.md:134-135` now say things like
  "`NETWORK_MODULE_TRUST_STORE_PWD` in the secret store" — the store key is
  `TRUST_STORE_PWD`. Recommend a precision sweep (env name vs store key) or
  accept as tolerated shorthand; not blocking since the authoritative
  variable pages and migration table are correct.
- `fetchInteractiveInput()` default: code default is now `false` (agent A's
  S4 BC break, `LxCommandInt.java:107`), but ~15 doc locations still claim
  default `true` — `docs/2.0.0/migration.md:392,521`,
  `docs/2.0.0/usage/terminal.md:152,254`,
  `docs/2.0.0/terminal/README.md:263`, `docs/2.0.0/integration/interfaces.md:49`,
  `docs/api/interfaces/commands.md:19,37`, `docs/architecture/README.md:293`,
  `docs/core/terminal/README.md:263`, `docs/2.0.0/getting-started.md:195`,
  `docs/2.0.0/components/TerminalProgress.md:293` ("deliberately keeps the
  default true" — now stale since the adapter overrides explicitly),
  plus `docs/operations/terminal.md` and `docs/guides/*` mirrors. This is
  agent A's S4 documentation debt / W4 docs-sweep scope, not IMPL-C's —
  flagged to the orchestrator so it is not lost; IMPL-C's own migration.md
  edits do not conflict or duplicate.
- B4 interpretation note: breakBuild flags are enabled only under
  `-Prelease`; dev builds stay advisory. This satisfies "release can never
  ship an undetected API break" while keeping `mvn verify` green on
  `main-dev` — reasonable reading of the finding; CI's
  `JAPICMP_BASELINE_REQUIRED=1` is now redundant (script is always strict)
  but harmless and self-documenting.
- `docs/2.0.0/arguments/network/mTLS_ENABLED.md` was deleted and replaced
  by `NETWORK_MODULE_MTLS_ENABLED.md`; note the lowercase `mTLS` env name
  became uppercase `NETWORK_MODULE_MTLS_ENABLED` — consistent rename,
  documented in the migration table.

## Required after fixes

~~One more review pass~~ — done, see round 2 below.

---

# Round 2 — re-review after CHANGES_REQUESTED (2026-12-22)

Verdict: **APPROVED**

## Round-1 findings — resolution verified

1. **VAULT_MODULE_SECRET over-rename — FIXED.** All four flagged spots now
   correctly name the SecretManager keys `NTW_VAULT_SECRET_PATH` /
   `NTW_VAULT_SECRET_TOKEN`:
   `docs/2.0.0/known-issues.md:137`, `docs/operations/known-issues.md:145`,
   `docs/2.0.0/components/DataLoadControllerModule.md:16`,
   `docs/core/bootstrap/DataLoadControllerModule.md:16`. Independent re-grep
   over `docs/`+`expl/` for `VAULT_MODULE_SECRET` near store/remove/zero
   contexts: only remaining hit is `docs/reference/configuration/README.md:437`,
   an env-var table row describing the variable's lifecycle — correct usage.
   (Note: implementer claimed the spots were "already right"; they were not —
   they are right NOW, which is what matters.)
2. **Missing tests — FIXED, verified by execution.**
   - New `SecurityStatsCommandTest`, `RootProtectionStatsCommandTest`,
     `FileLoggingStatsCommandTest` (138/138/162 lines): contract docs +
     absent-module INACTIVE fallback + installed-module values — 3 tests each.
   - New `ModuleBuildingModuleBuilderTest` (123 lines, 9 tests): absent-module
     defaults, explicit ctor ARE_SET, fallback parse true/false/invalid,
     `MODULE_BUILDING_IS_CUSTOM` invalid + false paths, default preset.
   - `testNotSetBaseDirectoryRefusesStart` added to
     `FileLoggingIntegrationTest` (asserts start() fails, names
     FILE_LOGGING_BASE_DIRECTORY, no `not-set/` dir created).
   - Reviewer-run: `mvn -q test` (default profile) executed the FULL suite —
     surefire reports total **1989 tests, 0 failures, 0 errors** (matches the
     implementer's claim exactly; the -Dtest filter did not restrict, which
     gave stronger evidence). The 4 new classes: 3+3+3+9 = 18 tests green.
   - `FileLoggingIntegrationTest` is `@Tag("integration")` (excluded from the
     default run by repo convention); reviewer ran it explicitly with
     `-Pintegration-tests`: **30 tests, 0 failures** — the new B5 test passes.
3. **fetchInteractiveInput doc debt — FIXED.** Grep over all `docs/` hits:
   every claim now states default `false` since the 2.0.0 BC break
   (migration.md §11.2 + BC table + consumer-migration bullet, usage/terminal,
   terminal/README, integration/interfaces, api/interfaces/commands,
   getting-started, architecture/README, operations/terminal, guides mirrors;
   `TerminalProgress.md` now says the adapter "explicitly returns true").
   Remaining `default true` hits are unrelated env-var defaults.
4. **CHANGELOG indentation — FIXED** (continuation line properly indented).

## Round-2 verification commands (reviewer-produced)

- `mvn -q test -f core/pom.xml` → 209 surefire report files, 1989 tests,
  0 failures / 0 errors / 0 skipped.
- `mvn -q test -Pintegration-tests -Dtest=FileLoggingIntegrationTest` →
  30/30 green.
- `bash tools/docs/check-docs.sh` → **OK** (633 files: markdownlint 0 issues,
  links OK, mermaid OK, freshness OK).
- Greps: env-name inventory, `VAULT_MODULE_SECRET` store-key contexts,
  `fetchInteractiveInput` default claims — all clean.

## Remaining non-blocking observations (carried, none blocking)

- Prose shorthand conflating env names with store keys persists in a few
  spots (e.g. "`NETWORK_MODULE_TRUST_STORE_PWD` in the secret store" —
  store key is `TRUST_STORE_PWD`). Authoritative surfaces (migration table,
  variable pages, secrets-management.md) are correct; tolerated.
- B4 note stands: japicmp break flags strict only under `-Prelease`; dev
  stays advisory — acceptable interpretation, CI `JAPICMP_BASELINE_REQUIRED`
  is now redundant-but-harmless documentation.

## Conclusion

All round-1 blocking findings resolved with independently verified evidence.
IMPL-C scope (S5, B5, B6a, B6b, B4, S6, API-M4, docs corrections) is complete
and conforms to plan, conventions, and the DP-3510 invariants. **APPROVED.**
No further review pass required for this step.
