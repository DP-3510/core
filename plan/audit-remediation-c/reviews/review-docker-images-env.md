# Review: docker-images env preset sync (uncommitted changes on `dev`)

- Step: env-var preset sync for `java-21/core-env/` in `own/other/docker-images`
- Review round: 1 — Date: 2026-… (session date)
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git status` / `git diff` / `git diff --check` in
  `/home/main/Projects/Repositories/own/other/docker-images` (branch `dev`,
  6 modified files + 1 untracked `root-protection.env`). `git diff --check`
  is clean (no whitespace errors). Repo CI (`.github/workflows/ci.yml`) only
  runs `git diff --check` — no build/lint exists to run.
- Ground truth builders (read-only):
  `core/builders/env/modules/{Clients,Debugging,Execution,FileLogging,RootProtection,Performance,PerformanceTuning,Main,Network,Vault}ModuleBuilder.java`
  and `core/modules/ClientsModule.java`,
  `core/tools/network/{NetworkRequestStage,NetworkRequestSenderModule}.java`,
  `core/tools/Parse.java` (`toBytes` KB/MB/GB decimal suffixes confirmed at
  Parse.java:138-164).

## Verified correct

1. **clients.env 10→26 vars** — all 26 `ClientsModuleBuilder` parse calls are
   covered exactly once: 3 fallback flags, `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`,
   2 `HTTP_RESPONSE_*_MAX_BODY_BYTES`, 6 `HTTP_REQUESTS_RETRY_*`, 4
   `HTTP_BODY_READER_*`. No extras, no misses.
2. **Defaults cross-checked against builders/ClientsModule constants:**
   `HTTP_RESPONSE_MAX_BODY_BYTES`/`AGGREGATE` = 1073741824 (ClientsModule.java:13,19);
   `HTTP_BODY_READER_POOL_SIZE`=4, `QUEUE_CAPACITY`=256 (lines 24,29);
   `WAIT_ENABLED`=false, `WAIT_MILLIS`=0; retry delay/backoff/jitter=0,
   stages empty, non-idempotent=false; `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`=false,
   trust fallback default false (ClientsModuleBuilder.java:141-147);
   custom/default fallback default true (lines 123-133). All match.
3. **debugging.env +5**: `DEBUGGING_MODULE_CORE_OUT_PUT`/`CORE_EVENT_OUT_PUT`
   (DebuggingModuleBuilder defaults true — `true / false` correct) and
   `FILE_LOGGING_CORE_OUT_PUT`/`CORE_EVENT_OUT_PUT`/`CORE_EVENT_FILE_NAME`
   (FileLoggingModuleBuilder defaults true/true/"core-events.log" — all match;
   filename differs from `core.log` and `terminal-session.log` as the
   validator requires).
4. **execution.env +3**: `CANCELLATION_ABANDON_TIMEOUT_MS`=0 (default 0,
   >=0 valid), `PERMIT_WAIT_ENABLED`=false, `PERMIT_WAIT_MILLIS`=30000 —
   all match ExecutionModuleBuilder.java:116-121.
5. **root-protection.env**: `ROOT_PROTECTION_MODE` values match
   `RootProtectionMode` enum (STRICT_PROTECTION/DYNAMIC_ACCESS);
   `MAX_ACTIVE_TOKENS`=8 matches builder default (line 61). Loaded in
   docker-compose.yml env_file list. Header comment style consistent.
6. **performance.env** byte-suffix comment is accurate — the three
   `PERF_*_BYTES*` vars are `parseBytes` (KB/MB/GB decimal, Parse.java:148-156).
7. **Stage-tag list** in clients.env comment matches `NetworkRequestStage`
   tags exactly (all 10 enum values).
8. **Coverage sweep**: every `parse*` env var in all 10 builders is present in
   some core-env file (VAULT_PROTOCOL/HOST/PORT and EXECUTION_MODULE_MAX_CONCURRENCY
   exist as intentional commented placeholders — pre-existing convention).
9. **Docs**: java-21/README.md tree + descriptions updated, CHANGELOG.md
   entries accurate; no stale env references in root README/docs.

## Findings (blocking)

1. **clients.env — factually wrong retry comment.** The added comment states
   "DELAY_MS > 0 enables retries". This is false: the retry attempt budget is
   `maxAttempts` (default **5**, `NetworkRequestSenderModule.java:105`), which
   is not env-configurable; `sleepBeforeRetry` (lines 916-943) skips the sleep
   when the computed delay is 0 but still retries. With the preset defaults
   (all retry vars 0) idempotent requests already retry up to 5 attempts
   immediately. There is also **no env var to disable retries at all**.
   An operator reading this preset will believe retries are off by default
   when they are on. Fix the comment to state that retries are governed by
   the attempt budget (default 5, not env-tunable) and that the `*_MS`/stage
   vars only shape delay and eligibility — or drop the enablement claim.
   (clients.env, the `# Retry policy...` block, ~line 20.)

## Non-blocking observations

- `CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3 ` retains a trailing space —
  pre-existing line, untouched by this diff; `git diff --check` is clean.
- `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES=` is the only var without a
  ` / x` alternative placeholder; acceptable since empty is the meaningful
  default, but slightly inconsistent with file convention.
- `EXECUTION_MODULE_MAX_CONCURRENCY` remains commented out by design
  (documented in-file); not a coverage gap.

## Re-review

One more pass required after the comment fix; all other items verified clean.
