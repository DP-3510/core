# Review — docs + env-example sync (audit-remediation-c)

- **Step:** docs/env-example synchronization against landed 2.0.0-beta-01-SNAPSHOT code (uncommitted changes on `dev`)
- **Stage:** review
- **Round:** 1
- **Date:** 2026-12-18
- **Reviewer:** independent subagent (did not write the code)

## Verdict: APPROVED

## Evidence inspected

### Commands run by this reviewer

- `bash tools/docs/check-docs.sh` — **OK** (markdownlint 518 files / 0 issues, internal links OK, mermaid OK 22 blocks, freshness OK 279 files / 0 warnings). Full run completed in this session.
- `git status` / `git diff` over `docs/`, `docker/`, `expl/` — all claimed edits present.
- Independent recount of env vars: `grep -rho 'parse[A-Za-z]*("[^"]*"' core/src/main/java/` → **127 unique variable names** parsed via `LxEnvironmentInt`/`Parse` across all of `core/src/main` (123 in `builders/env/modules/` + `KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN` via `parseCharArray`/secret loaders). Matches the new "127 variables / 127 pages" claims exactly; `find docs/reference/configuration/variables -name '*.md' ! -name README.md | wc -l` = **127**.
- `ModuleBuilderControllerModule.java:53-61` — `BASIC_MODULE_KEYS` = exactly 7 keys: debugging, file-logging, main, performance, performance-tuning, execution, **root-protection**. Matches every updated module list.
- `ExecutionModuleBuilder.java:105-121` — 15 `EXECUTION_MODULE_*` vars; `ExecutionModule.java:36-37` fields `EXECUTION_MODULE_PERMIT_WAIT_ENABLED`/`_MILLIS` exist with defaults `false`/`30000`.
- `ExecutionWorkerPoolModule.java:42,379-486` — `PERMIT_WAIT_SLICE_MILLIS = 50`, deadline checked once per slice after the cancellation checkpoint, WARNING `"Permit acquisition timed out"` on expiry, unbounded when disabled. The two new doc pages describe this accurately (incl. the `0` = fail-on-first-slice edge case).
- `Parse.toBytes` (`tools/Parse.java:126-208`) — decimal 1000-based KB/MB/GB, case-insensitive suffix, `BigDecimal` decimals allowed, HALF_UP rounding, negatives and overflow rejected. All five updated byte-format pages (`HTTP_RESPONSE_MAX_BODY_BYTES`, `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`, `PERF_NON_HEAP_WARNING_BYTES`, `PERF_DIRECT_MEMORY_WARNING_BYTES`, `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC`, in both `docs/2.0.0/arguments/` and `docs/reference/configuration/variables/`) state "powers of 1000, case-insensitive, decimals allowed" — accurate.
- `clients.env.example` — verified set-equality against the 26 `ClientsModuleBuilder` parse names: **no missing, no extra vars**. Defaults cross-checked in `docs/2.0.0/arguments/README.md:330-355` against builder defaults (timeouts 5000, TLSv1.3, fallback true/true/false, override false, retries 0, body-reader 4/256/false/0, 1073741824 = `ClientsModule.DEFAULT_HTTP_RESPONSE_*_BODY_BYTES`).
- `debugging.env.example` — covers all 9 `DebuggingModuleBuilder` + 17 `FileLoggingModuleBuilder` vars; the +5 additions (`DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`, `FILE_LOGGING_CORE_EVENT_OUT_PUT`, `FILE_LOGGING_CORE_EVENT_FILE_NAME`, `FILE_LOGGING_TASK_LOGS_ENABLED`, `FILE_LOGGING_TASKS_DIRECTORY_NAME`) match builder names exactly.
- `root-protection.env.example` (new) — `ROOT_PROTECTION_MODE`/`ROOT_PROTECTION_MAX_ACTIVE_TOKENS` match `RootProtectionModuleBuilder.java:60-61` (defaults `STRICT_PROTECTION`/`8`); mode values `STRICT_PROTECTION`/`DYNAMIC_ACCESS` match `RootProtectionMode.java:22,28`.
- `performance.env.example` — byte-suffix comments added on exactly the three `parseBytes` perf vars (`PerformanceTuningModuleBuilder.java:99-102`); `10MB = 10,000,000` comment is consistent with decimal semantics.
- `docker-compose.yml` — `root-protection.env` added to `env_file` list alongside existing execution/performance entries.
- `expl/docker/java-21-template-expectations.md` and both `docs/*/integration/docker-java-21.md` trees — now list all 9 `core-env/*.env.example` files; verified against `ls docker/java-21/core-env/` (9 files, no file-logging example exists — debugging.env.example covers it, consistent with trees).
- `mTLS_ENABLED` lowercase confirmed at `NetworkModuleBuilder.java:69` and in `network.env.example`, `plain-http.env.example:42`, `vault-mtls.env.example:45` — consistent.
- Footers: every changed evergreen page under `docs/` (non-`2.0.0`) carries `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18`. `docs/2.0.0/` is a frozen snapshot — footers exempt per `check-freshness.py` (verified: 0 "Last verified" in that tree, gate green).
- Stale-count sweep: `grep` for `122`, `13 vars`, `12 EXECUTION`, `the 12`, `All 13/12`, `nine configuration` across `docs/`+`expl/` — **no stale remnants**; all occurrences now read 127 / 15 / ten.

## Findings

None blocking.

## Non-blocking observations

1. `docs/core/modules/Modules.md:19` and `docs/2.0.0/components/Modules.md:19` — the `ClientsModule` row remains an abbreviated field summary (omits fallback flags, retry knobs, body-reader pool, aggregate cap). Pre-existing style, untouched by this diff; the per-var reference pages carry the full truth.
2. `Parse.toBytes` HALF_UP rounding and overflow rejection are not spelled out in the byte-format doc pages — the documented contract (integer or decimal KB/MB/GB) is correct; rounding detail is implementation-level. Acceptable.
3. `expl/environment/*.env.example` scenario files intentionally list var subsets (each file documents this in-line, e.g. `plain-http.env.example` defers to `clients.env.example` for the full list). No omission defect.
4. `docs/2.0.0/migration.md` (frozen tree) was edited to fix a real stale count (12→15 and it also picked up the previously-missing `CANCELLATION_ABANDON_TIMEOUT_MS` name) — a correct fix inside an archive page; consistent with how this repo has been maintaining that file.

## Check-docs result

`bash tools/docs/check-docs.sh` → **docs checks: OK** (all four stages green; freshness: 0 warnings).

## Follow-up

No further review pass required for this step. (STATUS.md update left to the orchestrator to avoid write races between parallel reviewers.)
