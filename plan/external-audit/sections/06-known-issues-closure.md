# Known-issues closure — user-requested review & fixes

User request 2026-12-16: "review known issues, and maybe close them" — starting with
configurable HTTP-client fallbacks (relates to open decision D12).

User decisions 2026-12-16 (post-assessment, `research/known-issues-closure-assessment.md`):
- Close ALL items the assessment marked CLOSE: D1, D2, D8, D9, D11, D12, D14, D17.
- D12 policy: `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` defaults to **false**
  (secure-by-default). The other two fallback booleans default `true`.
- Items the assessment marked KEEP-documented (D3, D4, D5, D6, D13, D15, D16) stay
  documented — no fix attempted this round.
- D9 scope pinned to the assessment's minimal option (b): shutdown re-entry guard +
  concurrent-shutdown guard; additive only, no API breaks.

## Step ki-01 — Configurable per-client HTTP fallback booleans (D12)

- id: ki-01
- stage: implementation
- title: Per-client fallback-enable booleans for the Vault secrets HTTP chain
- goal: `NetworkSecretsLoaderModule.fetchSecrets` currently tries every built client in
  fixed order (custom → default → trust-every-one). Add three booleans so operators can
  exclude any client from the fallback chain — notably the insecure trust-every-one client.
- spec:
  - New env vars in `ClientsModule` + `ClientsModuleBuilder`:
    `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED` (default `true`),
    `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` (default `true`),
    `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` (default **`false`** — user-pinned
    secure default).
  - `ClientsModule`: three new `public final boolean` fields; extend the FULL parameterized
    constructor; the shorter convenience constructor keeps its signature and delegates with
    `true, true, false` defaults (source-compatible); no-arg ctor sets `true, true, false`
    (unconfigured = secure default for trust-all, permissive for the standard clients).
  - `NetworkSecretsLoaderModule.fetchSecrets`: read `ModuleManager.getClientsModule()`.
    Null module or `ARE_SET=false` → apply secure defaults (custom+default enabled,
    trust-every-one DISABLED). ARE_SET module → use its three flags. Order preserved
    (custom → default → trust-every-one). If trust-every-one is the successful client,
    keep the existing SECURITY log.
  - Tests: builder parse/validation for the three vars (incl. trust-all default false);
    loader test proving a disabled client is skipped (trust-every-one disabled → not
    attempted even when present; all disabled → clean error; unconfigured module →
    trust-every-one excluded).
  - Docs: three new `docs/2.0.0/arguments/clients/*_FALLBACK_ENABLED.md` pages + index
    rows; CHANGELOG entry under 2.0.0-beta-01 noting the secure-default behavior change.
- backward-compat: beta API change accepted; behavior change = trust-all no longer an
  implicit fallback unless explicitly enabled (user-approved secure default).

## Step ki-02 — TaskRun terminal-outcome race + straggler suppression (D1+D2)

- id: ki-02
- stage: implementation
- title: Atomic terminal-outcome claim on TaskRun
- goal: Eliminate last-writer-wins outcome overwrite and post-finalize straggler events.
- spec (per assessment):
  - `TaskRunExecutionSupport.java` (~line 247-249): the outcome-set path must claim
    terminal state atomically — first terminal outcome wins; a second attempt is ignored
    (logged at debug/info level, not an error).
  - `ExecutionManagerModule.forceFinalizeRun` (~lines 884-926): claim each task's
    terminal outcome through the same atomic path before/while finalizing, so a racing
    task thread cannot overwrite it.
  - Straggler `onTaskRunFinished` after force-finalize must exit early at the existing
    `getOutcome()!=null` check (~line 59) — verify it actually does once claims are atomic;
    if a straggler can still emit, gate the notification on the same claim.
  - Keep D3 semantics: forceFinalizeRun still emits NO `onWorkloadFinished` (deliberate
    EXE-11 decision) — do not change that.
  - Tests: deterministic race test (two threads completing same TaskRun → exactly one
    terminal outcome recorded and one notification); force-finalize-then-straggler test
    (no post-finalize onTaskRunFinished).
- backward-compat: behavior fix only; no API change.

## Step ki-03 — Seeded-module bootstrap null-safety (D8)

- id: ki-03
- stage: implementation
- title: Validate seeded modules before bootstrap instead of NPE
- goal: Removing a seeded/required module currently produces a bootstrap NPE; produce a
  clear error instead.
- spec:
  - `CoreStarterModule.java` (~line 98 region) and the bootstrap path: before use, verify
    required seeded modules are present; on absence return
    `ProcessingResult.error(LogStatus.ERROR, ...)` naming the missing module — never NPE.
  - Inventory which modules are truly required at bootstrap vs optional; only hard-require
    the ones the bootstrap cannot function without.
  - Tests: remove each required module in turn → clean error naming it; optional-module
    removal still works.
- backward-compat: error path only; no API change.

## Step ki-04 — Retry backoff + failure-class policy knobs (D11)

- id: ki-04
- stage: implementation
- title: Configurable retry delay/backoff and retryable failure classes
- goal: Replace fixed retry delay and retry-everything behavior with configuration, keeping
  current behavior as defaults.
- spec:
  - Locate the retry path (remote loaders / request sender). Add configuration for retry
    delay (and/or exponential backoff parameters) and the set of failure classes eligible
    for retry — via env-config module in the established builder pattern.
  - Defaults MUST reproduce current behavior exactly (fixed delay, all classes retried).
  - DP-3510 style: env vars parsed via `Parse`, `ProcessingResult` flow, docs pages +
    CHANGELOG.
  - Tests: builder parse tests; retry behavior test with a non-default delay/class set.
- backward-compat: defaults unchanged; additive config only.

## Step ki-05 — Test-scoped registry reset hook (D14)

- id: ki-05
- stage: implementation
- title: `resetForTests`-style hook for ModuleManagerModule static state
- goal: Tests currently fight static registry state (the CI-order-sensitive failures that
  `035aeac` patched around). Provide an official reset.
- spec:
  - Add a clearly test-scoped reset method (e.g. `resetForTests()` or package-private
    equivalent) on `ModuleManagerModule`/`ModuleManager` restoring post-seed state —
    reuse the existing seed block rather than duplicating it.
  - Document it as test-support; do NOT expose it as a production API surface in docs
    (CHANGELOG may mention it under Added).
  - Migrate the known isolation workarounds if trivially safe; at minimum provide the hook
    + a test proving reset→reseed works.
- backward-compat: additive; no behavior change in production paths.

## Step ki-06 — Advisory API-compat check in build (D17)

- id: ki-06
- stage: implementation
- title: japicmp (or equivalent) API-compat gate, advisory first
- goal: Detect accidental public-API breaks in `verify`.
- spec:
  - Add `japicmp-maven-plugin` (or the project's established choice — check pom first)
    comparing against the last release/previous version; configured to REPORT breaks
    without failing the build initially (advisory), with a clear report artifact.
  - Pin plugin version; follow existing pom conventions. New build dependency — note in
    STATUS for user visibility.
  - Verify `mvn clean verify` stays green and produces the report.
- backward-compat: build-only; no runtime change.

## Step ki-07 — Lifecycle shutdown re-entry guard (D9 minimal)

- id: ki-07
- stage: implementation
- title: Guard concurrent/re-entrant shutdown transitions
- goal: Minimal lifecycle hardening per assessment option (b).
- spec:
  - In the lifecycle transition path (`LifecycleControllerModule.transition` /
    `ModuleManagerModule` shutdown flow): make shutdown re-entry and concurrent shutdown
    idempotent — a second shutdown attempt while one is in progress or completed returns
    the in-progress/completed result rather than erroring or double-executing.
  - Additive enum values allowed ONLY if needed for the guard; prefer reusing existing
    states. No API breaks.
  - Tests: concurrent shutdown calls → single execution; shutdown-after-shutdown → clean
    result; normal start→stop flow unchanged.
- backward-compat: additive/idempotent behavior only.

## Step ki-08 — Docs pointers for kept limitations

- id: ki-08
- stage: documentation
- title: Cross-link kept known-limitations into docs pages
- goal: The 7 KEEP-documented items already live in `docs/2.0.0/known-issues.md`; add
  pointers from the most relevant feature docs pages so readers find them.
- spec: For each of D3, D5, D6, D13, D15, D16 (and D4), add a one-line "Known limitation"
  note + link to known-issues.md on the relevant docs page (execution, cancellation,
  lifecycle, secrets, logging pages as appropriate). No content duplication.
- backward-compat: docs only.

## Ordering & waves

- Wave A (parallel, disjoint files): ki-01, ki-02, ki-03, ki-04, ki-05, ki-06, ki-07.
- Wave B: ki-08 after code steps land (docs reflect final state).
- Each step: fresh implementer → independent review → fix-cycle if needed → commit per
  user-approved grouping (proposed: ki-01 alone; ki-02; ki-03+ki-04; ki-05; ki-06; ki-07;
  ki-08 — split further only if diffs entangle).
