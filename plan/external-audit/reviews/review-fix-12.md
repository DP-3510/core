# Review — fix-12 (docs consistency pass), round 1

- Step: fix-12 — Docs consistency pass (`docs/2.0.0/**`, `CHANGELOG.md`)
- Stage: docs (implementation row per step table)
- Review round: r1
- Date: 2026-12-15
- Reviewer: independent subagent review

## Verdict: CHANGES_REQUESTED

One blocking acceptance gap (OPEN decision D4 not documented); everything else
verified accurate against committed code.

## Evidence inspected

- `git status` / `git diff --stat`: 17 modified files under `docs/2.0.0/` +
  `CHANGELOG.md`; 1 new file `docs/2.0.0/arguments/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md`.
  No production code in the diff (untracked `AGENTS.md`/`orch/` are pre-existing,
  not part of the diff).
- `git diff --check`: clean (re-run after review edits — clean).
- `git log main..dev`: fix-01..fix-11 commits `12ef508..0f5e592` present on `dev`.
- Acceptance spec: `plan/external-audit/sections/01-defect-fixes.md` fix-12
  (lines 196–210); decisions: `sections/02-decision-points.md`.

### Commands run (evidence produced by reviewer)

- `git diff CHANGELOG.md docs/2.0.0/` — full diff read (517 lines).
- `git diff --check` — clean.
- `grep`/`sed` spot-checks against committed production code (below).

## Acceptance coverage check

| Required item | Documented? | Where |
|---|---|---|
| Interrupt escalation functional (D19) | YES | `execution/multi-task-and-cancellation.md`, `execution/contracts.md`, CHANGELOG Changed |
| Secret rotation zeroing (fix-04) | YES | `components/SecretManagerModule.md`, CHANGELOG Fixed |
| Shutdown step isolation (fix-10) | YES | `components/ShutdownControllerModule.md`, `execution/multi-task-and-cancellation.md`, CHANGELOG Fixed |
| GC rate-limit atomicity (fix-06) | YES | `performance/gc-control.md`, CHANGELOG Fixed |
| HTTP body cap + `HTTP_RESPONSE_MAX_BODY_BYTES` knob, default 1 GiB (D10) | YES | new arg page, `arguments/README.md` index row, `components/NetworkRequestSenderModule.md`, `components/Modules.md`, `network/error-model.md`, CHANGELOG Fixed |
| Series evict-on-close / closed scopes non-queryable (D18) | YES | `performance/metrics-and-persistence.md`, CHANGELOG Changed |
| Registry guards + no null-clearing + `LxProgressControllerInt` typed/keyed atomicity (D7) | YES | `architecture/module-orientation.md`, `components/ModuleManager.md`, CHANGELOG Changed |
| Terminal/command-thread `Error` survival (fix-08/09) | YES | `terminal/README.md`, CHANGELOG Fixed |
| `EXECUTION_MODULE_MAX_WORKLOADS <=0` unlimited / `>0` hard ceiling (D20) | YES | `arguments/execution/EXECUTION_MODULE_MAX_WORKLOADS.md`, `execution/configuration.md`, CHANGELOG Changed |
| OPEN decisions D1–D6, D8–D17 as known limitations | **PARTIAL — D4 missing** | `known-issues.md` new "Audit-recorded limitations" section covers D1, D2, D3, D5, D6, D8, D9, D11–D17; **D4 absent** |

## Accuracy spot-checks (all verified against committed code)

- `HTTP_RESPONSE_MAX_BODY_BYTES`: env name, `ClientsModule` field,
  `DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES = 1073741824L` (1 GiB),
  `ClientsModuleBuilder` `parseLong` + `validatePositiveLong` (rejects `<= 0`),
  per-send `resolveMaxResponseBodyBytes()` fallback to default on missing
  module/non-positive — all match docs. Error text
  `Local cause [response-body-size-limit: ...]` at
  `NetworkRequestSenderModule.java:693`, stage tag `body-read`,
  `errorWithoutOutput` (no stack trace), `attempt [N/5]`, "Retrying
  immediately." — `error-model.md` example matches `buildFailureMessage`
  format exactly.
- `EXECUTION_MODULE_MAX_WORKLOADS`: advisory check gated on `> 0`
  (`ExecutionManagerModule.java:265-267`), CAS-loop reservation `:929-945`,
  env builder rejects `< 1` (`ExecutionModuleBuilder.java:43`) — docs accurate.
- Interrupt escalation: `TaskRunExecutionSupport.java:69-86` tracks/untracks
  concrete `ExecutionCancellationToken` via `instanceof` in `finally`;
  `trackCurrentThread` walks ancestors (`ExecutionCancellationToken.java:281-288`);
  single-arg `requestCancellation` → `interruptThreads=true` (`:155`) — docs accurate.
- Secret zeroing: all `synchronized (SECRETS)` blocks verified
  (`SecretManagerModule.java:43-46, 87-95, 113-117, 140-146, 163-175, 193-206`);
  `put` zeroes replaced array, action runs outside lock on private copy — docs accurate.
- Shutdown isolation: five ordered steps each in own try/catch,
  `isFailedStep` treats `WARNING` as non-fatal (`ShutdownControllerModule.java:156-166`),
  handler unconditional — docs accurate.
- GC atomicity: single `synchronized (POLICY_LOCK)` covering cooldown, window
  prune/size, verdict application, `addLast`/`lastAllowedRequestTimeMillis`
  (`GcControllerModule.java:236-258`); window = `PERF_MONITOR_INTERVAL_MS × 60`
  floored at 60 s (`:318-327`, `MIN_REQUEST_WINDOW_MS = 60_000`) — docs accurate.
- Series eviction: `closeScope` → `series.close()` → `PERSISTENCE.recordScopeClosed`
  → `SERIES.remove(key, series)` under `SERIES_LOCK`
  (`PerfMetricsRegistryModule.java:421-465`); package-private `seriesCount()`
  seam at `:151` — docs accurate.
- Registry guards: `isFixedRootType` includes `LxProgressControllerInt`
  (`ModuleManagerModule.java:89`); 4 fixed-root keys; 3-arg `storeFixedRootModule`
  validates type+key, rejects null (`:378-404`); keyed 2-arg rejects null
  (`:408-425`); `ModuleManager.setTerminalProgressController`/`init…` use the
  3-arg store (`ModuleManager.java:469,482`) — docs accurate.
- Terminal: `catch (Throwable)` at `TerminalModule.java:342` and
  `TerminalCommandControllerModule.java:249`; thread names `terminal-thread`,
  `terminal-command-<name>` — docs accurate.
- Known-limitations claims spot-checked: `CoreLifecycleState` has only
  NOT_STARTED/BASIC_STARTED/STARTED/FAILED; seeded non-fixed modules list
  matches `ModuleManagerModule.java:51-59`; `HttpClientModules` holds 3 clients;
  `OUTPUT_LOCK` held across `SINK.print` + `fileSink.print`
  (`LogOutputModule.java:192-…`); `success(WARNING)` at
  `AppActivityControllerModule.java:146` vs `error(WARNING)` in
  `ExecutionManagerModule`; `new String(...)` secret escapes in
  `SslSetterModule.java:35,42` and `VaultServerAdapterModule.java:72,78`;
  Vault trust-all fallback with `LogStatus.SECURITY` at
  `NetworkSecretsLoaderModule.java:59` — all accurate.
- Markdown/links: all new relative links and anchors resolve
  (`#trust-all-vault-fallback-is-dangerous`, `#secret-material-in-immutable-strings`,
  `#fixed-vs-replaceable-boundary`, `#drain-and-shutdown-behavior`,
  `HTTP_REQUESTS_TIME_OUT_MS.md` same-dir link, `arguments/README.md` index row
  wired at line ~83). New arg page follows the established per-variable page
  schema.
- CHANGELOG: entry present under `## [2.0.0-beta-01]` — 4 bullets appended to
  `### Changed` (MAX_WORKLOADS semantics, interrupt escalation, series eviction,
  registry hardening) and a new `### Fixed` section (checkpoint atomicity,
  admission rollback, secret zeroing, HTTP cap, GC atomicity, terminal Error
  survival, shutdown isolation). All claims verified against code above.

## Findings

### Blocking

1. **OPEN decision D4 is not documented.** Acceptance requires "Still-OPEN
   decisions (D1–D6, D8–D17) are written into docs as documented known
   limitations/conventions". `known-issues.md`'s new audit section covers D1, D2,
   D3, D5, D6, D8, D9, D11–D17 — but **D4 (OOM-specific handling / degraded
   state / emergency low-allocation reporting)** appears nowhere (verified by
   grep: only mention of `OutOfMemoryError` is the terminal-hardening example,
   not the limitation). D4's own recommendation is option (c) document-only —
   exactly what this step exists to do. Required change: add a bullet (e.g.,
   under a memory/robustness grouping in the new `known-issues.md` section or
   the execution-engine group) stating that core has no OOM-specific handling —
   no `OutOfMemoryError` catch, memory reserve, or degraded mode; under true
   heap exhaustion even `ProcessingResult`/log construction inside catch paths
   can fail; mitigation today is terminal/command-thread `Error` survival
   (fix-08) plus `finally` counter restoration; a degraded-mode design is a
   separate future initiative.

### Non-blocking observations

- `performance/gc-control.md` says the "trigger verdict" happens inside the
  lock; the predicate is evaluated before the lock and only its verdict is
  applied inside — wording is close enough to be accurate, no change needed.
- `components/ShutdownControllerModule.md` says "a `RuntimeException` or failed
  `ProcessingResult`" — code catches `Exception`; checked exceptions cannot
  propagate from these calls anyway, so the doc is not misleading.
- `execution/multi-task-and-cancellation.md` "processTask/processCycle" claim is
  accurate: `processCycle` runs inside the adapter-driven `processTask` on the
  same tracked thread.

## Verification evidence

- Produced by reviewer: `git diff --check` (clean), full diff read, ~15 targeted
  grep/sed checks against `core/src/main/java` listed above.
- Reused (not re-run): implementer's claim of behavior-match sanity checks;
  no tests apply (docs-only step).

## Follow-up

Another review pass (r2) is required after the D4 documentation bullet is added.

---

## Round 2 — 2026-12-15 — APPROVED

### Scope of r2

Verify the r1 blocking finding (missing D4 documentation) is resolved and no
other OPEN decision remains undocumented.

### Evidence inspected (produced by reviewer)

- `git diff docs/2.0.0/known-issues.md` — new `### Runtime resilience`
  subsection at `known-issues.md:179-187` with the D4 bullet.
- `git diff --check` — clean.
- `grep -rn "OutOfMemoryError" core/src/main/java` — zero hits; the "no
  `OutOfMemoryError` catch" claim is verified.
- Full re-scan of the new audit section (`known-issues.md:109-187`) against the
  OPEN decision list in `sections/02-decision-points.md`.

### r1 finding resolution

**F1 (BLOCKING, r1) — RESOLVED.** The new bullet states: no
`OutOfMemoryError` catch, memory reserve, or degraded state; catch-path
`ProcessingResult`/log-string construction can itself throw under heap
exhaustion; mitigations are fix-08 terminal/command-thread `Error` survival and
`finally`-based counter restoration; degraded-mode design (preallocated
emergency results, OOM flag, shed non-essential work) is a separate future
initiative. This matches D4's option-(c) document-only resolution
(`02-decision-points.md` D4) and the verified code state exactly.

### OPEN-decision coverage re-check (D1–D6, D8–D17)

| Decision | Covered by |
|---|---|
| D1 outcome overwrite race | "Task-run outcome overwrite race" |
| D2 straggler notification / silent force-finalize | "Straggler notification after shutdown force-finalize" (+ contracts.md, multi-task-and-cancellation.md) |
| D3 silent workload finalization | same bullet + execution docs |
| D4 OOM degraded mode | "No OOM-specific degraded mode" (NEW) |
| D5 cooperative-only cancellation | "Cooperative-only cancellation" |
| D6 divergent state tracks | "Divergent state tracks" (+ contracts.md authority note) |
| D8 seeded modules removable | "Seeded modules are removable" |
| D9 lifecycle gating | "No core-level lifecycle gating" |
| D11 retry policy | "Retry policy is fixed" |
| D12 Vault trust-all fallback | "Vault trust-all fallback" (anchor link) |
| D13 secret→String escapes | "Secret material in immutable strings" (anchor link) |
| D14 registry retention / no test hook | "Static registry retention after shutdown" |
| D15 OUTPUT_LOCK | "`OUTPUT_LOCK` covers blocking I/O" |
| D16 WARNING convention | "`success(WARNING)` vs `error(WARNING)` inconsistency" |
| D17 API-compat gate | "No API-compatibility gate in CI" |

All OPEN decisions D1–D6 and D8–D17 are now documented. Resolved decisions
(D7, D10, D18, D19, D20) are documented as shipped behavior per r1
verification — unchanged and still accurate.

### Markdown / hygiene

- New `### Runtime resilience` subsection is well-formed, consistent with the
  section's bullet style, placed before "Release publication is not yet
  complete".
- `git diff --check` clean. No production code in the diff. No commits made.

### Verdict (r2): APPROVED

All fix-12 acceptance criteria are satisfied: every shipped behavior change is
documented accurately (r1 spot-checks, unchanged), the CHANGELOG entry is
present and accurate, the new argument page is indexed, and all OPEN decisions
are recorded as known limitations/conventions. No further review pass required.
