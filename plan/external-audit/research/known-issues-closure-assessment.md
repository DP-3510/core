# Known-issues closure assessment — D1–D6, D8–D17

Research pass over the 15 OPEN audit-recorded limitations in `docs/2.0.0/known-issues.md`
("Audit-recorded limitations and conventions"), cross-checked against
`plan/external-audit/sections/02-decision-points.md` and current source on `dev`.
Goal: decide which documented quirks can be closed with bounded, backward-compatible
fixes and which should remain documented contracts.

## Summary table

| Item | Quirk (short) | Verdict | Effort | Compat impact |
|---|---|---|---|---|
| D1 | TaskRun terminal outcome last-writer-wins race | **CLOSE — fix (a)** | S | Observable only in race window; recorded outcome now matches notified outcome (bug fix) |
| D2 | Straggler `onTaskRunFinished` after force-finalize | **CLOSE — fix (a)** | S | Removes consumer-visible events in shutdown race; no API change |
| D3 | `forceFinalizeRun` emits no `onWorkloadFinished` | **KEEP documented (a)** | S (docs) | None — deliberate design (EXE-11 finding 2) |
| D4 | No OOM degraded mode | **KEEP documented (c)** | L if ever done | Dedicated future initiative |
| D5 | Cooperative-only cancellation | **KEEP documented (a)** | S (docs) | None — matches §5.4 design; D19 already resolved |
| D6 | Three divergent state tracks | **KEEP documented (a)** | S (docs) | Consolidation is API-breaking; defer to next major |
| D8 | Seeded modules removable → bootstrap NPE | **CLOSE — fix (b)** | S | None — better error message only |
| D9 | No lifecycle gating / shutdown guard / TERMINATED | **CLOSE — minimal (b)** | S–M | New enum values additive; concurrent `shutdown()` now guarded |
| D11 | Fixed retry delay, retries all failure classes | **CLOSE — additive knobs (a)** | S | None if defaults unchanged |
| D12 | Trust-all HTTP client is implicit Vault fallback | **CLOSE — opt-in flag (c)** | S | Default choice is a policy call; default-off breaks insecure-Vault setups |
| D13 | Secret→`String` escapes defeat `char[]` hygiene | **KEEP documented (a)** | S (docs) | None — immutable Strings cannot be cleared |
| D14 | No registry reset hook for tests | **CLOSE — additive hook (a)** | S | None — new test-scoped method only |
| D15 | `OUTPUT_LOCK` held across blocking I/O | **KEEP documented (a)** | L if redesigned | Architectural; async sinks = logging redesign |
| D16 | `success(WARNING)` vs `error(WARNING)` split | **KEEP documented (a)** | S (docs) | Normalizing flips `getSuccess()` — breaking |
| D17 | No API-compat gate in CI | **CLOSE — non-blocking japicmp (a)** | S | Build-only; false positives possible on beta churn |

**Recommended close-first order:** D1, D2 (same file family, real correctness bugs),
D8 (trivial robustness), D11, D14, D17 (small additive), then D9-b/D12 pending the two
policy sub-decisions. Everything else stays as documented conventions.

---

## D1 — TaskRun outcome overwrite race

`TaskRunExecutionSupport.executeTaskRun` computes the terminal outcome and then writes
`taskRun.setOutcome/setState` unconditionally (`TaskRunExecutionSupport.java:247-249`),
while `failTaskRunDispatch`/`failAllTaskRuns` can concurrently mark the same slot FAILED
and claim the notification (`:154-157`, `:174-175`). The `getOutcome()==null` early-out
at `:59` only protects the *start* of the worker, not the terminal writes, so a slot
notified FAILED can later record COMPLETED; `fireWorkloadFinished` aggregation
(`:349-367`) then counts it COMPLETED. Notification itself stays exactly-once via
`tryClaimTerminalNotification`.

**Fixability: MODERATE (bounded).** Option (a): make the terminal write conditional.
`TaskRun.outcome` is `volatile` (`models/TaskRun.java:26`); add an atomic
compare-and-set (e.g. `AtomicReference<TaskRunOutcome>` or a `synchronized`
`trySetOutcomeIfUnset`) and, when the CAS loses, read the already-recorded outcome and
build the `TaskRunResult` snapshot from *that* outcome instead of the locally computed
one. The existing `tryClaimTerminalNotification()` at `:78` already prevents a second
notification, so no listener-side change is needed. The same CAS should guard the
exception-path writes at `:268-271`. Small, localized, no API change.

**Fix sketch:** `execution/models/TaskRun.java` (+1 CAS method),
`execution/TaskRunExecutionSupport.java` (guard `:247-249` and `:268-271`, derive result
from recorded outcome on CAS loss). Test: deterministic interleaving test — block
`processTask`, call `failTaskRunDispatch`, release, assert recorded outcome == FAILED and
exactly one notification. Backward compat: only the race-window recorded value changes,
and it changes *toward* the notified truth — a bug fix.

**Decision: (a). Effort: S–M.**

## D2 — Straggler `onTaskRunFinished` after shutdown force-finalize

`forceFinalizeRun` (`ExecutionManagerModule.java:884-926`) claims the workload-level
`tryClaimFinishedNotification()` *without firing* (`:898`) but never touches the
per-task-run `terminalNotificationSent` flags. A worker that was mid-`processTask`
during shutdown drain can finish afterwards, pass `tryClaimTerminalNotification()` in
`runTaskRunAndNotify` (`:78`), and fire `onTaskRunFinished` on a run whose listeners
were already force-finalized — `RunAggregationListener` then mutates finalized state.
Counts stay correct; the temporal contract "no task events after workload terminal"
is violated.

**Fixability: MODERATE (bounded).** Option (a): inside `forceFinalizeRun`, iterate
`run.getTaskRuns()` and for each slot with `getOutcome()==null`, CAS-set a terminal
outcome (FAILED, reason `shutdown-drain-exceeded`) **and** claim
`terminalNotificationSent` without notifying. Because `runTaskRunAndNotify` checks
`taskRun.getOutcome() != null` at `:59` before doing any work, a straggler worker will
then return early — suppressing both the notification *and* the wasted re-execution
path. This also makes the recorded per-task outcomes consistent with the synthesized
`aggregateWorkloadResult` instead of leaving them null.

**Fix sketch:** `ExecutionManagerModule.forceFinalizeRun` (~`:898` region) + possibly a
`TaskRun.trySetTerminalOutcomeIfUnset(...)` helper shared with D1. Test: start a run
with a blocking task, trigger `requestGlobalShutdown(0)`/force-finalize, release the
task, assert no `onTaskRunFinished` and task outcome is FAILED. Backward compat: removes
events consumers could theoretically observe; no API change. Note interaction with D3:
if D3 stays silent on `onWorkloadFinished`, per-task suppression is still correct —
the run-level contract is "force-finalize is terminal for this run".

**Decision: (a). Effort: S–M.**

## D3 — `forceFinalizeRun` emits no `onWorkloadFinished` on shutdown

The shutdown path claims the finished-notification slot *without* firing
(`ExecutionManagerModule.java:893-898`, comment cites "EXE-11 review finding 2"). The
synthesized `WorkloadRunResult` is built only for logs/metrics/task-progress cleanup.
Every *normally* completed run still gets exactly one `onWorkloadFinished`; only the
shutdown-drain-exceeded path deviates.

**Fixability: WONTFIX-RECOMMENDED.** Option (b) — firing a synthesized
CANCELLED/FAILED `onWorkloadFinished` during JVM-exit shutdown — changes observable
shutdown semantics and can invoke arbitrary consumer listener code at the worst
possible moment (listeners may touch already-stopped modules). The comment shows this
was a deliberate review decision, not an oversight. Option (c) (opt-in flag) adds
contract surface for a corner case. Keep (a); the contract is already documented in
`known-issues.md` and should additionally be stated in
`docs/2.0.0/execution/contracts.md`/`observability.md` so consumers know shutdown
finalization is silent by design.

**Decision: (a) — keep + document. Effort: S (docs only).**

## D4 — OOM-specific handling / degraded state

No `OutOfMemoryError` catch, memory reserve, or degraded mode exists anywhere; every
`catch (Throwable)` allocates its `ProcessingResult` inside the OOM it reports, so the
report itself can throw. The `Error`-survival work in fix-08 (terminal/command threads
survive `Error`) plus `finally`-based counter restoration already covers the worst
operational symptom.

**Fixability: LARGE / WONTFIX-now.** Option (a) (preallocated emergency results + OOM
flag) and (b) (degraded mode shedding progress/perf work) are real designs touching hot
paths — and a degraded-mode mechanism that misbehaves *under* heap exhaustion is worse
than none. This deserves its own research initiative with profiling evidence, per the
original D4 recommendation. Keep (c): document the limitation (already done in
`known-issues.md` "Runtime resilience") and revisit as B-OOM.

**Decision: (c). Effort: L if ever attempted; S to keep documented.**

## D5 — Cooperative-only cancellation; no isolation for unresponsive tasks

A `processTask` that never calls `checkpoint()`/`awaitCheckpoint()` and ignores
`Thread.interrupt()` runs to completion; `requestWorkloadCancellation` cannot evict it.
Interrupt escalation itself was already resolved by **D19 = ENABLE** (fix-03 wired
`trackCurrentThread`/`untrackCurrentThread` in `TaskRunExecutionSupport.runTaskRunAndNotify:69-71,85-86`),
so engine worker threads *are* now interruptible — what remains impossible is
abandoning a task that ignores interrupts.

**Fixability: WONTFIX-RECOMMENDED.** Option (b) abandon-on-timeout breaks the
exactly-once notification and aggregation invariants that D1/D2 fixes depend on;
option (c) executor-per-task isolation is an architectural change with real cost
(thread pools, orphaned work, JVM-exit semantics). This matches the documented §5.4
design: cancellation is cooperative *by contract*. The honest closure is documentation —
state explicitly in `docs/2.0.0/execution/multi-task-and-cancellation.md` that tasks
MUST honor interrupts/checkpoints and that the engine guarantees prompt cancellation
only for cooperative tasks.

**Decision: (a) — document the contract. Effort: S.**

## D6 — Triple divergent state tracks

Three tracks exist: `LifecycleControllerModule`'s validated transition table
(authoritative, exposed via `fetchWorkloadStates()`), the volatile
`WorkloadRun.state`/`TaskRun.state` fields with public setters (diagnostic, can
diverge — confirmed reachable), and the scheduler's internal `taskRunStates`
bookkeeping (`ExecutionSchedulerModule.java:42,148-188`).

**Fixability: TRIVIAL to document; LARGE to consolidate.** Option (b) — routing the
public setters through the controller or deprecating the fields — is API-breaking on
public model classes (`models/TaskRun`, `models/WorkloadRun`) and is explicitly a
next-major candidate. Option (a) is the right close for this line: document which track
is authoritative for which consumer (`fetchWorkloadStates()`/listeners for lifecycle
truth; `getState()` is diagnostic only). Already partially covered in
`known-issues.md`; add a pointer in `docs/2.0.0/execution/contracts.md`.

**Decision: (a). Effort: S (docs).**

## D8 — Seeded modules removable → bootstrap NPE

`ModuleManagerModule` seeds `MainModule`, `DebuggingModule`, `FileLoggingModule`,
`PerformanceModule`, `ExecutionModule`, `CoreLifecycleStatus`, `LxSecretStoreInt`,
`LxEnvironmentInt`, `HttpClientModules` into `TYPED_MODULES` (`ModuleManagerModule.java:51-59`)
but they are not fixed roots, so a consumer `removeModule`/`replaceModule` can delete
them; `CoreStarterModule.processing` then NPEs at
`ModuleManager.getMainModule().CORE_AUTO_START` (`CoreStarterModule.java:98`).

**Fixability: TRIVIAL.** Option (b): null-safe bootstrap — before dereferencing,
validate the seeded modules the bootstrap actually needs and return a clear
`ProcessingResult.error` ("seeded module [MainModule] was removed") instead of an NPE
caught generically as FAILED. One validation block at the top of
`CoreStarterModule.processing` (or a `validateSeededModules()` helper). Whether
`LxEnvironmentInt`/`LxSecretStoreInt` *should* be consumer-replaceable is a separate
policy question (option a) — downstream test suites plausibly swap them, so do NOT
extend fixed-root protection without ecosystem review.

**Fix sketch:** `core/CoreStarterModule.java` — early validation of
`getMainModule()`, `getSecretManager()`, `getEnvironment()` (and any other seeded
module dereferenced unconditionally) with per-module error results. Test: remove
`MainModule` via `ModuleManagerModule`, run bootstrap, assert clean error not NPE.
Compat: none — only the failure mode improves.

**Decision: (b). Effort: S.**

## D9 — Core-level lifecycle gating / shutdown guard / TERMINATED

`CoreLifecycleState` has only `{NOT_STARTED, BASIC_STARTED, STARTED, FAILED}`
(`lifecycle/CoreLifecycleState.java`); the status object is write-only telemetry,
registry mutations are legal during bootstrap/shutdown, `shutdown()` has no
in-progress guard, failed bootstrap leaves partial modules, concurrent bootstrap is
unguarded.

**Fixability: MODERATE for the minimal slice; LARGE for full gating.** Option (b) —
the recommended minimal close — is bounded: (1) add `SHUTTING_DOWN` and `TERMINATED`
to `CoreLifecycleState` (additive enum values — observable but compatible);
(2) in `ShutdownControllerModule.shutdown`, guard re-entry with an
`AtomicBoolean shutdownInProgress` and write `SHUTTING_DOWN`/`TERMINATED` through
`ModuleManager.setCoreLifecycleStatus` at the right points; (3) optionally an
`AtomicBoolean bootstrapInProgress` guard in `CoreStarterModule.processing`. Full
option (a) — gating every `addModule`/`setEnvironment` call per state — risks rejecting
consumer calls that work today in embedded scenarios and needs ecosystem review; keep
it as the B-LIFECYCLE backlog initiative.

**Fix sketch:** `lifecycle/CoreLifecycleState.java`, `lifecycle/CoreLifecycleStatus.java`
(if needed), `lifecycle/ShutdownControllerModule.java` (`shutdown` ~`:50`),
`core/CoreStarterModule.java`. Tests: double-`shutdown()` returns early;
`CoreLifecycleStatus` reports TERMINATED after shutdown. Compat: new enum values are
additive; concurrent-shutdown callers now get a no-op/success instead of double
execution — a behavior change but strictly safer.

**Decision: (b) now, (a) deferred. Effort: S–M.** Two policy sub-points for the user:
whether `shutdown()` re-entry should return success or a WARNING, and whether
`TERMINATED` should also gate `runWorkload` (recommend: no gating in this slice).

## D11 — Retry: fixed delay, retries all failure classes

`NetworkRequestSenderModule.sendWithRetries` (`:199`) uses a constant `retryDelayMs`
(default 0, `:446-447` `Thread.sleep(retryDelayMs)`), no exponential backoff or jitter,
and retries connect/timeout/TLS/body-stall uniformly including non-idempotent requests.

**Fixability: TRIVIAL (additive).** Option (a): add optional backoff fields — e.g.
`retryBackoffBaseMs`/`retryBackoffMaxMs`/`retryJitterMs` — computed per-attempt as
`min(base * 2^(attempt-1), max) + jitter`, defaulting to `0`/disabled so current
fixed-delay behavior is bit-identical when unset. Wire through the existing
`NetworkRequestSenderModule` constructor/config (same pattern as `retryDelayMs` at
`:76-80`) and the env builder that feeds it. Failure-class classification (option b) is
a separate taxonomy design — keep as backlog. Jitter can be `ThreadLocalRandom` —
check style rules (no streams/lambdas; `java.util.concurrent.ThreadLocalRandom` is fine).

**Fix sketch:** `tools/network/NetworkRequestSenderModule.java` (fields + sleep
computation ~`:352,:446`), `modules/ClientsModule.java` or whichever config carries
`retryDelayMs`, its env `builders/env/...` parse, +1 unit test asserting delay sequence
with a fake clock or injected sleeper. Compat: none when defaults are 0/unset.

**Decision: (a). Effort: S.**

## D12 — TrustEveryOne client fallback for Vault secret fetch

`NetworkSecretsLoaderModule.fetchSecrets` (`:23-63`) always appends
`TRUST_EVERY_ONE_HTTP_CLIENT` to the candidate list; `TrustEveryOneHttpClientBuilder`
(`builders/clients/TrustEveryOneHttpClientBuilder.java`) builds a client with empty
`checkServerTrusted` and hostname verification disabled. When secure clients fail, the
Vault fetch — carrying `X-Vault-Token` (`VaultServerAdapterModule.java:78`) — can transit
an unauthenticated channel. A `SECURITY` log fires on use (`:58-59`), which is good but
post-hoc.

**Fixability: TRIVIAL.** Option (c): gate the fallback behind an explicit env flag, e.g.
`VAULT_ALLOW_INSECURE_FALLBACK` / extend `ClientsModule`/`VaultModule` with
`VAULT_INSECURE_FALLBACK_ENABLED` parsed via `Parse.toBoolean` in the env builder.
When disabled, the trust-every-one client is simply not added to `httpClients[]`
(`:43-47`) — a ~5-line change plus config plumbing. **The default is the policy call:**
- default ON = pure status quo plus an opt-out knob (zero compat risk, weakest security posture);
- default OFF = secure-by-default but breaks deployments relying on the fallback
  (self-signed dev Vault) — those users must set the flag.
Recommend default OFF for a security posture fix *if* the user accepts the migration
note; otherwise ON and document. Either way the SECURITY log stays.

**Fix sketch:** `modules/VaultModule.java` or `ClientsModule.java` (new `public final
boolean`), `builders/env/...` parse, `NetworkSecretsLoaderModule.java:43-47` guard,
`docs/2.0.0` network/secrets page + CHANGELOG. Test: flag off → only secure clients
tried; flag on → fallback present. Compat: depends on chosen default (see above).

**Decision: (c). Effort: S. Sub-decision needed: default value.**

## D13 — Secret→`String` escapes defeat `char[]` hygiene

`SslSetterModule.java:35,42` does `new String(keyStorePwd)` into Spring's `Ssl` API
(which only accepts `String`/`CharSequence`); `VaultServerAdapterModule.java:72,78`
builds `new String(secretPath)`/`new String(secretToken)` for the URI and
`X-Vault-Token` header (the `char[]`s themselves are zeroed at `:99-102`, but the
Strings live on); `NetworkSecretsLoaderModule` round-trips Jackson `String`s before
`toCharArray` (`:88,100-101`); env vars arrive as `String` regardless.

**Fixability: WONTFIX for the Strings themselves — TRIVIAL for the cheap part.**
Immutable `String`s cannot be cleared on the JVM; the Spring `Ssl` API makes the
keystore/truststore password escape *unavoidable*. Option (a)+(b-lite) is the honest
close: document the limitation precisely (which secrets can and cannot be erased, and
why), and audit the one *fixable* leak — whether the Vault secret path/token appear in
logs/URIs beyond the intended request (`sanitizeUri` preserves the path per the audit;
verify `VaultServerAdapterModule` error messages don't echo the full URI with token —
the token is a header so it should be safe; the path is not secret-grade but worth a
check). Do NOT churn code to "reduce copies" — the marginal benefit is near zero and
each `new String` site is already minimal.

**Decision: (a)+(b-lite) — document + one log-hygiene check. Effort: S.**

## D14 — Static registry retention after shutdown; no test reset hook

`ModuleManagerModule`'s `TYPED_MODULES`/`ADDITIONAL_MODULES` are never cleared on
shutdown; with a custom `ShutdownHandler` (embedded/test/container hosts) every module
and class stays reachable for the JVM lifetime. Tests isolate state by manual
save/restore (`ModuleManagerRuntimeTest.cleanModules`,
`ShutdownControllerModuleTest:32-47`).

**Fixability: TRIVIAL.** Option (a): add an explicitly test-scoped reset — e.g.
a package-private or clearly-named `@VisibleForTesting`-style
`ModuleManager.resetRegistryForTests()`/`ModuleManagerModule.resetForTests()` that
clears the maps and re-seeds defaults (mirroring the constructor's seeding at
`ModuleManagerModule.java:51-65`). Additive, zero runtime behavior change, and it would
have simplified the collateral-test repairs fix-11 already had to do via the
`TestSupport.uninstallFixedRootModule` reflection seam. Option (b) — clearing on
shutdown — risks breaking embedded restart (second bootstrap in the same JVM) and is
not recommended.

**Fix sketch:** `core/ModuleManagerModule.java` (reset method reusing the seed block —
extract seeding into a private `seedDefaults()` called by both constructor and reset),
`core/ModuleManager.java` (static delegate), optionally migrate one existing test to
prove it. Compat: none — new method only; document "test/embedded use only".

**Decision: (a). Effort: S.**

## D15 — `OUTPUT_LOCK` covers blocking I/O

`LogOutputModule.print` holds `OUTPUT_LOCK` across `SINK.print` (console) and
`fileSink.print` (file) (`LogOutputModule.java:192-206`), so every log line serializes
including blocking file writes. The lock exists because stream write paths run under
arbitrary caller locks — the comment at `:15-23` documents the ABBA history and the
failure-reporter thread (`:107-157`) is the existing mitigation for the worst
recursion/deadlock case.

**Fixability: WONTFIX-RECOMMENDED.** Option (b) — non-blocking/async sinks — is a
logging-path redesign: it changes ordering guarantees (console/file interleaving),
shutdown flush semantics, and every `ProcessingResult` construction site implicitly.
The audit itself calls this "accepted design." The realistic trigger for revisiting is
profiling evidence of `OUTPUT_LOCK` contention, which does not exist. Keep (a): the
limitation is already documented in `known-issues.md`; add one line in
`docs/2.0.0/components/LogOutputModule.md` noting the serialization is deliberate and
why (lock-ordering safety over the stream wrappers).

**Decision: (a). Effort: S (docs); L if ever redesigned.**

## D16 — `success(WARNING)` vs `error(WARNING)` inconsistency

Similar expected-but-unusual conditions return `success(WARNING)` in some places
(e.g. `AppActivityControllerModule.unsubscribe:146` — subscription not found →
`success(WARNING)` + `false` data) and `error(WARNING)` in others (e.g.
`ExecutionManagerModule`, `SecretManagerModule:94`, most of `tools/progress/*`).
Consumers branching on `getSuccess()` see different outcomes for analogous conditions.

**Fixability: TRIVIAL to document; BREAKING to normalize.** Option (b) — flipping call
sites — changes `getSuccess()` for affected calls, which is exactly the kind of silent
contract change this audit forbids. Moreover the split is arguably *meaningful*: the
codebase pattern is `error(WARNING)` when the operation could not do what was asked
(retry scheduled, secret missing, progress already final) vs `success(WARNING)` when
the operation completed but the target wasn't there (unsubscribe of unknown id returns
`false` data). Option (a): document the convention — "WARNING rides on `error` when the
requested action failed or was refused; on `success` when the action completed with a
negative/empty result — branch on `getLogStatus()`/`getData()` when the distinction
matters." Add to `docs/2.0.0/conventions/` or the ProcessingResult docs page.

**Decision: (a). Effort: S (docs).**

## D17 — No API-compatibility gate in CI

`.github/workflows/ci.yml` runs compile + unit tests (+ jacoco report upload); no
japicmp/revapi. The public surface is large (83 `interfaces/` files + `execution/spi/`
+ `core/` + `tools/` + `execution/` + `secrets/`). CHANGELOG declares no 1.5.x compat —
the baseline must be beta-to-beta tags.

**Fixability: TRIVIAL (build-only).** Option (a): add `japicmp-maven-plugin` (or
revapi) to `core/pom.xml` `verify`/`package` phase, `breakBuildOnModifications=false`
initially (report-only), `oldVersion` pointing at the previous `2.0.0-beta-XX` tag or
the last release. japicmp is the lighter choice for Maven and needs only the previous
artifact from the repo — but since betas may not be published yet, an alternative is
comparing against the previous git tag's built jar or `org.eclipse.jgit`-free
`japicmp` with `oldVersion` = last tag. **Requires user approval**: new build plugin
dependency on a public repo. Start non-blocking for one or two beta cycles, then
consider gating once beta churn settles. Option (c) lightweight script is a fallback
if plugin deps are rejected.

**Fix sketch:** `core/pom.xml` plugin block + optional `.github/workflows/ci.yml` step
to upload the japicmp HTML report as an artifact. No production code touched. Test:
run `mvn verify` locally, confirm report generates; intentionally no break threshold.
Compat: build-only; false positives on intentional beta API changes are expected —
that's why it starts advisory.

**Decision: (a), non-blocking first. Effort: S.**

---

## Items intentionally left open (summary of reasoning)

- **D3, D4, D5, D6, D13, D15, D16** stay as documented conventions: each fix either
  contradicts a deliberate design decision (D3 silent shutdown, D15 lock ordering,
  D5 cooperative model), is unfixable on the JVM (D13 immutable Strings), is
  API-breaking (D6 consolidation, D16 normalization), or is an architectural program
  of its own (D4 OOM degraded mode). For all of these the right "closure" is precise
  documentation in `docs/2.0.0/` — most is already written by fix-12; D3/D5/D6 need a
  pointer into the execution docs pages, D13 into the secrets/Sensitive docs, D15 into
  `components/LogOutputModule.md`, D16 into conventions docs.

## Suggested implementation grouping (if approved)

1. **Wave A — correctness bugs (D1+D2 together):** shared `TaskRun` terminal-outcome CAS;
   `forceFinalizeRun` claims per-task terminal slots. One review unit, `execution/` only.
2. **Wave B — small additive hardening:** D8 (bootstrap validation), D11 (retry knobs),
   D14 (test reset hook), D17 (japicmp advisory). Independent files, parallelizable.
3. **Wave C — policy-gated:** D9-b (lifecycle minimal states + shutdown guard),
   D12-c (Vault fallback flag — needs the default-value decision first).
4. **Wave D — docs-only closure:** D3, D5, D6, D13, D15, D16 wording pass into the
   `docs/2.0.0/` pages + known-issues cross-references.
