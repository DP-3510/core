# REN-03 review — env var literal renames

- Step: REN-03 (stage: implementation, review round 1)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (independently produced)

- `git status` / `git log`: HEAD unchanged at `295d4cd`, no commits; working-tree
  changes are cumulative REN-01..03. REN-03-scoped diffs verified in:
  `builders/env/modules/{Debugging,Main,Network,Performance}ModuleBuilder.java`,
  `terminal/available_commands/status/{Debugging,Main,Runtime,Network}StatusCommand.java`,
  `tools/debugging/audit/LogLineParser.java` (comment),
  `docker/java-21/core-env/{debugging,main,network}.env.example`,
  `expl/environment/{basic-bootstrap,file-logging,plain-http,vault-mtls}.env.example`,
  plus quoted-literal-only updates in 9 test files.
- Mapping conformance vs sections/02 §2 table (line-by-line):
  - `INFO_OUT_PUT`/`MESSAGE_OUT_PUT`/`WARNING_OUT_PUT`/`ERROR_OUT_PUT`/
    `EXCEPTION_OUT_PUT`/`SECURITY_OUT_PUT`/`TOGGLE_TIME_HOURS` →
    `DEBUGGING_MODULE_*` — all 7 parse call sites + status labels + docker/expl
    examples match table exactly.
  - `APP_NAME`/`APP_PORT`/`CORE_AUTO_START`/`IS_APP_ACTIVE` → `MAIN_MODULE_*` —
    matches table rows 90–94. `APP_PORT` is parsed in `NetworkModuleBuilder.java:62`
    as `parsePort("MAIN_MODULE_APP_PORT", ...)` — table row 91 assigns it to
    MainModule, so following the table (not the parsing location) is correct.
  - `PERF_STATS_LOG_ENABLED`/`PERF_STATS_LOG_INTERVAL_MS` →
    `PERFORMANCE_MODULE_STATS_LOG_*` — matches table rows 95–96 (PERF_ dropped).
  - `APP_VERSION`: confirmed NOT env-parsed (flows via `CoreStarter` ctor arg →
    `ModuleManager.setAppVersion()`); correctly unchanged. Status-command row
    label `"APP_VERSION"` kept — it is a display label, not an env var.
- Unchanged vars per OQ-R5 MINIMAL verified present and unprefixed:
  `FILE_LOGGING_*` (FileLoggingModuleBuilder parse calls intact),
  `NTW_VAULT_SECRET_PATH`/`NTW_VAULT_SECRET_TOKEN` (VaultSecretsEnvLoader:29-36,
  NetworkSecretsLoader unchanged literals), `HTTP_REQUESTS_TIME_OUT_MS`
  (ClientsModuleBuilder:81,105 — table row 98 marks it unchanged),
  `VAULT_*`/`KEY_STORE_*`/`TRUST_STORE_*`/`SSL_*`/`mTLS_ENABLED`/`*_HTTP_CLIENT_*`.
  Grep for over-prefixing (`FILE_LOGGING_MODULE_`, `VAULT_MODULE_`,
  `NETWORK_MODULE_HTTP`, `CLIENTS_MODULE_`) → empty.
- POJO FIELD names unchanged: `modules/DebuggingModule.java` fields
  `TOGGLE_TIME_HOURS`, `INFO_OUT_PUT`, …; `MainModule.APP_NAME`;
  `PerformanceModule.PERF_STATS_LOG_*` all keep old names — §2 maps env vars
  only; consistent with REN-01/02 precedent.
- Boundary greps (own evidence):
  - Quoted old literals `"(INFO_OUT_PUT|...|PERF_STATS_LOG_INTERVAL_MS)"` over
    `core/src docker expl/environment` → EMPTY.
  - Boundary-aware old-name grep over `docker expl/environment` (excluding
    `FILE_LOGGING_` compounds) → EMPTY. Zero bare old env names remain.
  - Residual whole-word hits in `core/src` are Java field identifiers
    (`debuggingModule.INFO_OUT_PUT`, `status.APP_NAME`, test field assertions)
    and unchanged `HTTP_REQUESTS_TIME_OUT_MS` — all intentional.
- Boundary steps respected: `core/pom.xml` still `1.5.1-beta-01-SNAPSHOT`
  (REN-05 untouched), `docs/1.5.0/` still present, `configurations_secrets_managment/`
  package still present (REN-04 untouched), `expl/README.md` prose untouched
  (REN-07 scope), test class names unchanged (REN-06 scope).
- Build (own evidence): `mvn -B -ntp -f core/pom.xml clean test-compile` →
  BUILD SUCCESS (134 main + 84 test sources, 5.0s).

## Findings

None blocking.

## Non-blocking observations

1. Status-command row labels were updated to the new env names
   (`put("DEBUGGING_MODULE_INFO_OUT_PUT", ...)`) — correct judgment: these
   strings display env-var names to operators. `APP_VERSION`/`CORE_VERSION`
   labels kept since they are not renamed env vars. Documented in implementer
   notes; acceptable.
2. `LogLineParser.java:61` comment updated to new var name — appropriate
   comment-literal sync, within REN-03 "docs/comments" scope.
3. Implementer's note that the naive acceptance grep
   `grep -rln "INFO_OUT_PUT|CORE_AUTO_START|IS_APP_ACTIVE" docker/java-21
   expl/environment` still matches via `FILE_LOGGING_INFO_OUT_PUT` substring is
   accurate — verified boundary-aware; REN-07/REN-08 auditors should use the
   boundary-aware form.

## Re-review required?

No. Step is complete and verified.
