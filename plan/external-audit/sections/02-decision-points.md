# 02 — Decision points (user must decide before dependent steps run)

Every item below is a place where the fix may defect backward compatibility or change observable contracts. Per the user's mandate, planners/implementers must NOT decide these silently — each needs an explicit user answer. Format: context → options → recommendation → blast radius → gates.

Legend: **[BLOCKS fix-XX]** = implementation step waits for this decision.

---

## D1 — TaskRun outcome overwrite race (FAILED notified, COMPLETED recorded)

- **Context** (`research/execution-notify-cancel.md` POTENTIAL RISK 1): `executeTaskRun` writes `outcome`/`state` unconditionally (`TaskRunExecutionSupport.java:232-233`) after passing the `getOutcome()==null` check at `:57`. A manager-side `failTaskRunDispatch`/`failAllTaskRuns` can mark the slot FAILED and emit the FAILED notification while the in-flight worker later overwrites the record to COMPLETED. Notification stays exactly-once, but recorded outcome diverges from notified result and the workload aggregate (`ExecutionManagerModule.java:916-935`) can count a slot COMPLETED that was reported FAILED.
- **Options**: (a) CAS/guard the terminal writes in `executeTaskRun` so a claimed terminal notification wins (recorded outcome then matches notified outcome — internal fix, no API change); (b) document last-writer-wins as accepted semantics; (c) stronger: reject execution entirely once outcome is set (changes timing semantics).
- **Recommendation**: (a) — internal, aligns record with notification, no API break.
- **Blast radius**: changes which outcome is *recorded* in a rare race; consumers reading `TaskRun.getOutcome()` after the fact see FAILED instead of COMPLETED in the race window — arguably a bug fix, but it is observable state.
- **Gates**: no current step; candidate for a follow-up step if approved.

## D2 — Late `onTaskRunFinished` after shutdown force-finalize

- **Context** (`research/execution-notify-cancel.md` POTENTIAL RISK 2): `forceFinalizeRun` claims the workload-level finished flag but never claims per-task `terminalNotificationSent`. A straggler worker completing after force-finalize still fires `onTaskRunFinished`; `RunAggregationListener` mutates already-finalized state (progress complete on interrupted session). Temporal contract "no task events after workload terminalization" is violated; counts stay correct.
- **Options**: (a) claim per-task terminal flags during `forceFinalizeRun` so late workers' notifications are suppressed (internal, matches workload-level semantics); (b) document the straggler-notification behavior as accepted; (c) additionally gate listener dispatch on run-finalized state.
- **Recommendation**: (a).
- **Blast radius**: consumers currently *may* receive task-finished events after workload shutdown finalization; suppressing them removes events some listener could theoretically rely on. No API change.
- **Gates**: no current step; follow-up candidate.

## D3 — `forceFinalizeRun` emits no `onWorkloadFinished` on shutdown

- **Context** (`research/execution-notify-cancel.md`, `ExecutionManagerModule.java:860-867`): deliberate documented decision — the finished-notification claim is taken *without* notifying consumers so stragglers are suppressed; the result is built only for logs/metrics. If the contract is "every workload gets exactly one `onWorkloadFinished`", shutdown deviates from spec.
- **Options**: (a) keep silent finalization (status quo, documented); (b) fire `onWorkloadFinished` with a synthesized CANCELLED/FAILED result on shutdown (consumers get a terminal event for every admitted run — but changes the meaning of the shutdown path and may surprise listeners during JVM exit); (c) add an explicit opt-in flag on the run/listener contract.
- **Recommendation**: (a) keep, but document the contract explicitly in `docs/2.0.0/` (fold into fix-12) — changing shutdown notification semantics this late in a beta is riskier than the gap.
- **Blast radius**: option (b) adds consumer-visible events during shutdown; option (a) preserves current observable behavior exactly.
- **Gates**: fix-12 docs wording depends on the choice.

## D4 — OOM-specific handling / degraded state / emergency low-allocation reporting

- **Context** (`research/memory-gc-oom.md` claim H): no `OutOfMemoryError` catch anywhere, no memory reserve, no degraded mode; every `catch (Throwable)` allocates `ProcessingResult`/log strings inside the OOM it reports — the report itself can throw. Scope of a real fix is a design decision: preallocated emergency results? OOM flag/quarantine? reduced logging?
- **Options**: (a) minimal — preallocated/shared emergency `ProcessingResult` + a static `OOM_DETECTED` flag consulted by hot paths, no new subsystems; (b) medium — degraded mode that sheds non-essential work (progress rendering, perf ticks) after first OOM; (c) document-only: accept that under true heap exhaustion reporting may fail, rely on fix-08 (terminal survives Error) + existing `finally` counter restoration.
- **Recommendation**: (c) for this initiative, revisit as its own initiative — a degraded-mode design deserves dedicated research; fix-08 already covers the worst operational symptom (dead terminal).
- **Blast radius**: (a)/(b) add state and branching to hot paths; risk of new bugs under exactly the conditions they target. (c) zero risk.
- **Gates**: no current step; backlog item B-OOM.

## D5 — Cooperative-only cancellation; no isolation for unresponsive tasks

- **Context** (`research/execution-notify-cancel.md` claim E): a `processTask` that never checks the token and ignores interrupts runs to completion; `requestWorkloadCancellation` (interruptThreads=false) cannot even interrupt it. Whether interrupt escalation itself is enabled at all is decision **D19** (which gates fix-03); this decision covers isolation *beyond* interrupts.
- **Options**: (a) keep cooperative model + whatever interrupt escalation D19 approves — document the contract; (b) add abandon-on-timeout semantics (task keeps running but run finalizes — breaks exactly-once/aggregation invariants, large design); (c) executor-level isolation (separate thread per task with abandon) — heavy.
- **Recommendation**: (a) — matches the documented §5.4 design; (b)/(c) are architectural changes for a separate initiative. Note: if D19 resolves to "keep dead code"/"remove", there is no escalation to build on and (a) means documenting cooperative-only cancellation.
- **Blast radius**: (b)/(c) change execution guarantees fundamentally; (a) none beyond fix-03/D19.
- **Gates**: fix-03 is gated on **D19**, not this item; (b)/(c) would be new steps only if chosen.

## D6 — Triple divergent state tracks

- **Context** (`research/execution-admission-dispatch.md` claim C): `LifecycleControllerModule` validated table vs plain-volatile `WorkloadRun.state`/`TaskRun.state` with public setters bypassing the table vs scheduler `taskRunStates` map — three tracks that can diverge (confirmed reachable: cancelled run reports STOPPED via controller while `run.getState()` says COMPLETED).
- **Options**: (a) document the divergence and which track is authoritative for which consumer (`fetchWorkloadStates` vs `getState`); (b) consolidate — route `TaskRun.state`/`WorkloadRun.state` writes through the controller or deprecate the volatile fields (API-visible: public setters exist on public model classes).
- **Recommendation**: (a) document now; (b) is an API-breaking refactor for a beta — candidate for the next major line, not this fix initiative.
- **Blast radius**: (b) removes/changes public setters on `models/TaskRun`/`WorkloadRun` — breaking for any consumer touching them.
- **Gates**: fix-12 docs wording depends on choice; no code step either way (unless (b) approved → new initiative).

## D7 — `storeFixedRootModule` hardening vs public escape hatch — **RESOLVED 2026-12-15 (option a)** — ~~[BLOCKS fix-11]~~ fix-11 ungated

- **Context** (`research/registry-lifecycle-shutdown.md` claim O): `storeFixedRootModule(Class,String,T)` is `public`, performs zero fixed-root validation, and a null module *clears* fixed-root entries. The concrete registry is obtainable by any consumer via `ModuleManager.getModule(ModuleManagerModule.class)` (self-registered, asserted by `ModuleManagerModuleTest`) → complete guard bypass, including deleting `ModuleManagerModule`, `TerminalModule`, `LxNetworkClientInt` roots. Comment says "(composition root only)" but nothing enforces it. No security boundary exists — this protects against accidents, not malice.
- **Options**:
  - (a) **Validate inside the methods**: reject non-fixed-root types/keys with WARNING (same style as `addModule`/`replaceModule` guards at `:167-172` etc.); restrict or remove null-clearing for fixed roots; keep methods public for the composition root. Downside: a determined consumer can still call it *for* fixed-root keys — but that is exactly its purpose, so validation reduces bypass surface to "only fixed-root slots, only valid types" which is the intended contract anyway.
  - (b) **Reduce visibility**: make methods package-private or move them behind a composition-root-only type — breaks any external caller (search shows intended callers are `ModuleManager`/bootstrap inside `core` package… verify at implementation; `ModuleManagerModule` lives in `io.github.dp3510.core.core` package).
  - (c) **Keep as-is**, document "composition root only" — leaves defect #12 unfixed.
- **Recommendation**: (a) — smallest change that makes the guards meaningful; keeps bootstrap working; no signature change (still `public`, still same params — only rejection behavior added for invalid input).
- **Blast radius**: consumers (or tests) currently calling `storeFixedRootModule` with non-fixed-root args, or relying on null-clearing arbitrary entries, will get WARNING + no-op. Legitimate composition-root use (populating the 4 fixed keys / 3 fixed types during bootstrap) unaffected. Also decide whether `LxProgressControllerInt.class` joins `isFixedRootType` (defect #13) — recommended yes, same decision.
- **RESOLVED (user, 2026-12-15):** option (a) — validate inside the methods. `storeFixedRootModule(Class,String,T)` rejects non-fixed-root types/keys (WARNING + no mutation, same style as `addModule`/`replaceModule` guards); **no null-clearing of fixed roots**; `LxProgressControllerInt.class` joins `isFixedRootType`; `ModuleManager.setTerminalProgressController`/`initTerminalProgressController` rerouted through the 3-arg `storeFixedRootModule(Class,String,T)` so typed+keyed entries stay atomic. fix-11 proceeds as specified.
- **Gates**: fix-11 (ungated — resolved).

## D8 — Seeded modules removable by consumers → bootstrap NPE

- **Context** (`research/registry-lifecycle-shutdown.md` claim O tail): `MainModule`, `DebuggingModule`, `CoreLifecycleStatus`, `LxSecretStoreInt`, `LxEnvironmentInt`, `HttpClientModules` are seeded but NOT fixed-root — any consumer can `removeModule`/`replaceModule` them; `CoreStarterModule.processing` then NPEs on `ModuleManager.getMainModule().CORE_AUTO_START` (`CoreStarterModule.java:98`), caught as FAILED. External mutation can crash bootstrap.
- **Options**: (a) extend fixed-root protection to seeded modules (same mechanism as D7(a) — but broadens what consumers can no longer replace; some consumers may legitimately swap `LxEnvironmentInt`/`LxSecretStoreInt` in tests); (b) make `CoreStarterModule` null-safe (validate seeded modules present, fail with clear error instead of NPE); (c) document as consumer-misuse.
- **Recommendation**: (b) — null-safe bootstrap check is internal and additive; whether seeded modules *should* be replaceable is a separate policy call (fold into D7 scope if user wants).
- **Blast radius**: (a) breaks consumers/tests that swap seeded modules (plausible in downstream test suites); (b) none — only improves the error.
- **Gates**: no current step; small follow-up candidate if (b) approved.

## D9 — Core-level lifecycle gating / shutdown guard / TERMINATED state / bootstrap rollback

- **Context** (`research/registry-lifecycle-shutdown.md` claim Q): `CoreLifecycleState` = {NOT_STARTED, BASIC_STARTED, STARTED, FAILED} — no INITIALIZING/SHUTTING_DOWN/TERMINATED; the status object is write-only telemetry gating nothing; registry mutations legal during bootstrap and shutdown; `shutdown()` has no in-progress guard; bootstrap failure leaves partial modules registered (no rollback); concurrent bootstrap unguarded.
- **Options**: (a) add the missing states + gate registry mutations and public entry points per state (real lifecycle enforcement — touches `ModuleManagerModule`, `ModuleManager`, `CoreStarterModule`, `ShutdownControllerModule`); (b) add only a shutdown-in-progress AtomicBoolean + TERMINATED status write (minimal, no gating); (c) document current advisory-state model.
- **Recommendation**: (b) now, (a) as a designed initiative — full gating changes when consumers may call `addModule`/`setEnvironment` and needs ecosystem review.
- **Blast radius**: (a) can reject consumer calls that work today (e.g., registering modules after STARTED in embedded scenarios); (b) minimal — status consumers see TERMINATED where they saw STARTED post-shutdown (new enum value is additive but observable).
- **Gates**: no current step; backlog B-LIFECYCLE.

## D10 — HTTP response size cap — **RESOLVED 2026-12-15 (option a: configurable cap)** — ~~[BLOCKS fix-05]~~ fix-05 ungated

- **Context** (`research/network-secrets-security.md` claim J): `HttpResponseBodyReaderModule` buffers the entire body in `ByteArrayOutputStream` + `toByteArray()` second copy; no `Content-Length`/byte cap; stall timeout only stops zero-byte windows — slow-drip grows memory indefinitely.
- **Options**:
  - (a) **Configurable byte cap** (additive env-config field, e.g. default 64–256 MB or unlimited-preserving?): exceed → request fails with clear error, reader thread cleaned up like the stall path. Smallest change; buffering remains for legit large bodies.
  - (b) **Streaming API**: expose the body as a stream/callback instead of buffering — eliminates the cap problem entirely but changes `tryToBufferStreamBody`/`BufferedHttpResponse` contract; retry-after-partial-body semantics need redesign. Large change.
  - (c) **Document-only**: declare "do not send unbounded responses to Core" — leaves defect unfixed.
- **Recommendation**: (a) with a generous default (e.g., `Integer.MAX_VALUE`-safe bound like 1 GB, or a named constant) — preserves behavior for all realistic consumers while bounding the attack surface; (b) is a separate design initiative.
- **Blast radius**: (a) rejects responses above the cap — consumers proxying very large payloads would see failures (mitigate: make cap configurable, default high). (b) API-breaking. (c) none.
- **RESOLVED (user, 2026-12-15):** option (a) — configurable byte cap with a safe default. Implementer picks the exact default (recommendation stands: generous bound, e.g. named constant ~1 GB or env-configurable with high default); exceeding the cap fails the request with a clear error and the same reader-thread cleanup as the stall path.
- **Gates**: fix-05 (ungated — resolved).

## D11 — Retry: no backoff/jitter; retries all failure classes incl. non-idempotent

- **Context** (`research/network-secrets-security.md` claim K): `sendWithRetries` fixed `retryDelayMs` (default 0), no jitter, retries connect/timeout/TLS/body-stall uniformly; worst case 3 HTTP clients × maxAttempts in `NetworkSecretsLoaderModule`. `ExecutionTaskProcessorAdapter` RETRY_ONCE is bounded and fine.
- **Options**: (a) additive config: optional exponential backoff + jitter fields (defaults preserve current fixed-delay behavior — safe); (b) additionally classify retryable vs non-retryable failures (TLS/auth → no retry) — changes which failures retry (behavioral); (c) document only.
- **Recommendation**: (a) additive knobs now; (b) needs failure-taxonomy design — backlog.
- **Blast radius**: (a) none if defaults unchanged; (b) consumers relying on TLS-failure retries (e.g., transient cert deployment) would see fewer attempts.
- **Gates**: no current step; small additive step possible if (a) approved — otherwise backlog B-RETRY.

## D12 — TrustEveryOne client fallback for Vault secret fetch

- **Context** (`research/network-secrets-security.md` claim L risk): `NetworkSecretsLoaderModule` falls back to the trust-everything client (empty `checkServerTrusted`, hostname verification disabled — `TrustEveryOneHttpClientBuilder.java:30-43`) for Vault fetches when secure clients fail; logs SECURITY warning when used. Credentials/secrets can transit an unauthenticated channel.
- **Options**: (a) keep fallback, keep SECURITY log (status quo); (b) remove fallback — Vault fetch fails unless a proper TLS client is configured (breaks deployments relying on the fallback, e.g., dev Vault with self-signed certs); (c) make fallback opt-in via env flag (default off = (b)-like, default on = (a)-like).
- **Recommendation**: (c) — preserves capability while making the insecure path explicit; default choice is itself a policy call for the user.
- **Blast radius**: (b) breaks existing Vault-over-insecure-TLS setups; (c) same if default flips.
- **Gates**: no current step; backlog B-VAULT unless user wants it now.

## D13 — Secret→String escapes (`char[]` hygiene defeated downstream)

- **Context** (`research/network-secrets-security.md` claim M.5): `SslSetterModule` (`new String(keyStorePwd)` into Spring `Ssl`), `VaultServerAdapterModule` (`new String(secretPath)`/`new String(secretToken)` into URI/header + retained `HttpRequest`), `NetworkSecretsLoaderModule` (Jackson `String`s before `toCharArray`), env parsing (`Parse.toCharArray` — env arrives as `String` anyway). Some escapes are unavoidable (Spring Ssl API takes `String`/`CharSequence`).
- **Options**: (a) document the limitation + minimize where cheap (e.g., clear local String refs is impossible — Strings are immutable; could reduce *copies*: reuse the fetched `char[]`→String once instead of multiple); (b) partial mitigation: wrap vault path/token usage to avoid logging (path already sanitized? — path appears in URI path which `sanitizeUri` preserves → see B-LEAK); (c) accept fully.
- **Recommendation**: (a)+(b-lite): document in `docs/2.0.0/` secrets page; fix the *logging* of the vault path if cheap (separate small step candidate).
- **Blast radius**: documentation only; code mitigations are marginal (immutable Strings can't be cleared).
- **Gates**: fix-12 docs wording.

## D14 — Static registry retention after shutdown with custom `ShutdownHandler`; no test reset hook

- **Context** (`research/registry-lifecycle-shutdown.md` claim P): `REGISTRY` never nulled, `TYPED_MODULES`/`ADDITIONAL_MODULES` never cleared on shutdown — moot with default `System.exit` handler, but with a custom handler (embedded/test/container) all modules + classes are retained forever. No `resetRegistry`/`installRegistry` for tests; isolation is manual save/restore (`ModuleManagerRuntimeTest.cleanModules`, `ShutdownControllerModuleTest:32-47`).
- **Options**: (a) additive `ModuleManager`-level test hook (e.g., package-private or clearly-marked `resetForTests`) — safe, additive, does not change runtime behavior; (b) clear registries on shutdown when custom handler is used — changes embedded-reuse semantics (a second bootstrap in same JVM currently works *because* state persists? verify — `CoreStarterModule` is largely idempotent); (c) document.
- **Recommendation**: (a) — additive test hook only; (b) risks breaking embedded restart scenarios.
- **Blast radius**: (a) none (new method, clearly test-scoped); (b) behavioral.
- **Gates**: no current step; tiny additive step if approved — otherwise backlog B-REGISTRY-RESET.

## D15 — `OUTPUT_LOCK` held over blocking I/O

- **Context** (`research/concurrency-contracts-time.md` claim S1): `LogOutputModule.print` holds `OUTPUT_LOCK` across `SINK.print` (console) and `fileSink.print` (file) — every log line serializes including blocking file writes. Architectural; root of historical ABBA risks; mitigations exist (failure-reporter thread).
- **Options**: (a) document as accepted design (async/batched sinks would be a redesign); (b) restructure sinks to be non-blocking (large change, affects every log call).
- **Recommendation**: (a) — document; revisit only if profiling shows contention.
- **Blast radius**: (b) touches the entire logging path.
- **Gates**: fix-12 docs note only.

## D16 — `success(WARNING)` vs `error(WARNING)` inconsistency

- **Context** (`research/concurrency-contracts-time.md` claim V): e.g., `AppActivityControllerModule.unsubscribe:146` uses `success(WARNING)` while `ExecutionManagerModule.java:225-226,510` uses `error(WARNING)` — consumers branching on `getSuccess()` see different outcomes for similar conditions.
- **Options**: (a) document the convention (when WARNING rides on success vs error) without changing any call site — zero risk; (b) normalize call sites — behavioral change for consumers branching on success.
- **Recommendation**: (a).
- **Blast radius**: (b) flips `getSuccess()` for affected calls — breaking for branching consumers.
- **Gates**: fix-12 docs note.

## D17 — CI API-compat gate (japicmp/revapi)

- **Context** (`research/concurrency-contracts-time.md` claim W): CI = compile + unit tests only; no API-compat check. Public surface is large (83 `interfaces/` files + `execution/spi/` 11 + `core/` + `tools/` + `execution/` + `secrets/`). CHANGELOG declares no 1.5.x compat — baseline must be beta-to-beta.
- **Options**: (a) add japicmp/revapi plugin comparing against previous beta tag, non-blocking first, then gating; (b) keep manual review only; (c) add a lightweight ABI check script instead of a plugin.
- **Recommendation**: (a) non-blocking initially — this initiative explicitly tries to avoid API breaks; a gate proves it. Requires new build plugin dependency → user approval.
- **Blast radius**: build-only; false positives possible on beta churn — start non-blocking.
- **Gates**: no code step; if approved, a small CI/build step in a follow-up.

## D18 — Closed metric-scope series retention policy — **RESOLVED 2026-12-15 (option a: evict on close)** — ~~[BLOCKS fix-07]~~ fix-07 ungated

- **Context** (`research/memory-gc-oom.md` claims F/I.2): `closeScope` keeps the series "queryable until unregistered" (`PerfMetricsRegistryModule.java:432`), but per-taskRun scope keys are unique → `SERIES` grows forever (slow heap leak).
- **Options**:
  - (a) **Evict on close**: `closeScope` removes the series from `SERIES` after `recordScopeClosed` persistence — simplest, fully bounds memory; closed scopes become non-queryable (contract change).
  - (b) **Bounded retention**: keep closed series in a bounded LRU (e.g., last N or age-based) — preserves queryability for recent scopes; adds eviction policy code.
  - (c) **Keep + document**: accept the leak as bounded-by-usage (it is NOT bounded — grows per task run forever) — only viable if workloads are few; not recommended.
- **Recommendation**: (a) — task-scope series are write-once/read-rarely; the scope summary is already persisted via `recordScopeClosed`; queryability of *closed* scopes is a convenience, not a documented consumer contract (verify `LxPerfMetricsInt` javadoc/usage at implementation). If consumers do query closed scopes, (b).
- **Blast radius**: (a) `getSeries`/metric queries for closed scopes return not-found where they previously returned data; (b) same only beyond the bound.
- **RESOLVED (user, 2026-12-15):** option (a) — evict the series on scope close. If the design requires it, aggregate remaining per-scope data to workload level BEFORE eviction (e.g., fold into the workload series / persisted scope summary via `recordScopeClosed`); closed task-run scopes become non-queryable after close.
- **Gates**: fix-07 (ungated — resolved).

## D19 — Enable tracked-thread interrupt escalation — **RESOLVED 2026-12-15 (option a: ENABLE)** — ~~[BLOCKS fix-03]~~ fix-03 ungated

- **Context** (correctness critic F1): fix-03 wires `trackCurrentThread`/`untrackCurrentThread` so `requestCancellation(reason)` (single-arg, `interruptThreads=true`) and shutdown escalation (`ExecutionManagerModule.java:558`) actually interrupt worker threads. Today this machinery is completely dead — `trackedThreads` is permanently empty (`ExecutionCancellationToken.java:280-314`, zero call sites verified). Enabling it is an observable behavioral change: consumers relying on cancellation *never* interrupting threads will see worker threads interrupted where none were before. The user mandate requires this be decided explicitly, not shipped silently inside a "defect fix".
- **Options**:
  - (a) **Enable** — implement fix-03 as planned; escalation works as the code comments and §5.4 docs already promise. Tasks honoring interrupts respond sooner; tasks ignoring them are unaffected (cooperative model preserved).
  - (b) **Keep dead code** — do not wire tracking; document that interrupt escalation is currently inoperative (honest docs, keeps status-quo runtime behavior).
  - (c) **Remove dead code** — delete `trackCurrentThread`/`untrackCurrentThread`/`interruptTrackedThreads`/`trackedThreads` and the `interruptThreads` parameter path (or keep the parameter as a documented no-op for API stability) so the contract stops promising what it cannot deliver. `interruptThreads` is on the public `LxCancellationTokenInt.requestCancellation(reason, interruptThreads)` signature — removing the parameter is API-breaking; keeping it as no-op is compatible.
- **Recommendation**: (a) — the feature was designed and documented; dead escalation is the actual defect. (c) is the honest fallback if the user does not want interrupts enabled.
- **Blast radius**: (a) worker threads get `Thread.interrupt()` on cancel/shutdown escalation — affects any consumer task that reacts to interrupts (usually desirable); risk is a consumer task whose interrupt handling is buggy. (b)/(c) zero runtime change.
- **RESOLVED (user, 2026-12-15):** option (a) — ENABLE. fix-03 wires `trackCurrentThread`/`untrackCurrentThread` on the worker execution path so single-arg `requestCancellation(reason)` and shutdown escalation actually interrupt tracked threads.
- **Gates**: fix-03 (ungated — resolved).

## D20 — `EXECUTION_MODULE_MAX_WORKLOADS` ceiling semantics — **RESOLVED 2026-12-15 (confirmed + semantics pinned)** — ~~[acknowledged by fix-01]~~

- **Context** (correctness critic F2): fix-01 makes the capacity check atomic, so `runWorkload` calls that previously *succeeded* during overshoot interleavings (check-then-act race at `ExecutionManagerModule.java:257` vs `:412`) will now be rejected with the existing ceiling error. Consumer-observable rejection behavior. The plan's position: this is the documented intent of the ceiling — recorded here as a conscious decision per the user's mandate, not assumed silently.
- **Options**:
  - (a) **Approve as intended** — ceiling enforced atomically; overshooting callers get the existing `"max concurrent workloads ceiling reached"` error (fix-01 proceeds as written).
  - (b) **Reject the fix shape** — keep the race (not recommended; defect #1 stands) or choose a different admission design (e.g., queue instead of reject — larger change, new semantics).
- **Recommendation**: (a).
- **Blast radius**: under high-concurrency bursts at the ceiling, some `runWorkload` calls now fail fast instead of being admitted — callers already handle the ceiling error (it exists today for the non-racy path).
- **RESOLVED (user, 2026-12-15):** option (a) CONFIRMED with pinned semantics — **`EXECUTION_MODULE_MAX_WORKLOADS <= 0` means NO hard limit (unlimited); any positive value is a hard enforced ceiling.** Verified against source during planning: `ExecutionModuleBuilder.java:43` already rejects env values `< 1`, but the `ExecutionModule` full constructor (`modules/ExecutionModule.java:73`) assigns unchecked, so `0` is reachable programmatically — and today `inFlightRuns.get() >= 0` at `ExecutionManagerModule.java:257` would reject EVERY workload. fix-01 must therefore implement the `<= 0 → unlimited` bypass in the admission gate (not just atomicity); the env-builder `>= 1` validation may stay as-is (env path cannot express unlimited — noted as a known limitation for fix-12 docs, or optionally relaxed to allow 0=unlimited if the user wants env parity — OPEN sub-question, non-blocking, default: keep builder as-is).
- **Gates**: fix-01 (ungated — resolved; spec updated).

---

## D21 — Maven test profiles + coverage-threshold enforcement policy — **[gates mat-06, mat-05-thresholds] RESOLVED 2026-12-16: test profiles YES, hard coverage threshold NO**

- **Context** (roadmap A P2, merged 2026-12-15): testing infrastructure wants opt-in Maven profiles for slow/concurrency/integration tiers and coverage metrics. mat-05 adds reporting only; mat-06 profiles and any threshold enforcement are build changes needing approval.
- **Options**: (a) profiles only, no thresholds, default `verify` unchanged (safest); (b) profiles + advisory coverage report in CI; (c) profiles + enforced coverage threshold (blocking — risky that a threshold blocks unrelated PRs on a beta).
- **Recommendation**: (a) now, revisit (c) after mat-04 matrix shows real numbers.
- **Blast radius**: build-internal; CI runtime if a separate CI matrix job is added (sub-decision).
- **Gates**: mat-06; mat-05 threshold portion (mat-05 itself is ungated — reporting only).

## D22 — JCStress / property-based testing adoption — **[gates mat-07] RESOLVED 2026-12-16: IMPLEMENT, sequenced AFTER all core fixes**

- **Context** (roadmap A P2): "JCStress/property-based where appropriate". Core has ~95 JUnit5 test files with hand-rolled concurrency orchestration; no jcstress, no jqwik/quickcheck dependency.
- **Options**: (a) skip — hand-rolled deterministic concurrency tests suffice (mat-07); (b) add jqwik (property-based, small dep) for parsers/config; (c) add JCStress for the highest-risk atomics (checkpointVersion, inFlightRuns, permitGate).
- **Recommendation**: (a)+(c) later — mat-07 first; JCStress only for the specific atomicity fixes if they prove flaky.
- **Blast radius**: new test-scoped dependencies (build-only, but public repo — still a decision).
- **Gates**: optional scope inside mat-07; standalone JCStress step if (c).

## D23 — Mutation testing — **[gates mat-08] RESOLVED 2026-12-16: IMPLEMENT (not optional)**

- **Context**: roadmap lists mutation testing as optional. PIT would add a heavy plugin + long runs.
- **Options**: (a) skip; (b) pilot on one package (e.g., `tools/parsers` or `secrets`); (c) full integration.
- **Recommendation**: (a) — revisit after mat-08 shows error-path coverage; mutation score on a ProcessingResult-heavy codebase has low signal-per-cost.
- **Blast radius**: build-only.
- **Resolution (user 2026-12-16)**: "do not skip, this those are tests, core must have infrastructure which will test its own since as I said before its very important" — mutation testing (PIT) is IN scope as core self-testing infrastructure. Same sequencing as D22: after core fixes land.
- **Gates**: mat-08 (no longer optional — ordering constraint added).

## D24 — Docs hierarchy: extend `docs/2.0.0/` vs new top-level split — **[gates doc-02 and all doc-* content steps] RESOLVED 2026-12-16: option (b) FULL TOP-LEVEL SPLIT**

- **User decision (2026-12-16)**: "a huge refactor of docs, must be explained everything + graphs and etc follow instruction" — the report's full purpose-based hierarchy is approved: top-level `docs/{architecture,core,api,guides,operations,testing,reference,development}/` alongside `docs/2.0.0/`. `docs/2.0.0/` migration into the new tree is IN SCOPE (doc-02 must plan the migration path; execution-management's in-flight `docs/2.0.0/` rewrite outputs become source material to port/reorganize, not a competing tree). Docs must explain everything with graphs/diagrams per the report.
- **Context** (roadmap B): required hierarchy mentions `api/`, `guides/`, `operations/`, `testing/`, `reference/`, `development/` — but `docs/2.0.0/` is version-named and being rewritten by execution-management (DOC-01..10). Two coherent shapes: (a) keep everything under `docs/2.0.0/` adding subdirs (api/, guides/, …) inside the version tree; (b) split evergreen docs to top-level `docs/{api,guides,…}` with `docs/2.0.0/` holding version-specific pages — cleaner long-term but creates a two-tree convention execution-management didn't plan for.
- **Options**: (a) single version tree extended (simpler, consistent with Req 8 "docs dir name = core version"); (b) hybrid top-level+versioned; (c) defer until execution-management DOC-* lands, then decide with the real tree in hand.
- **Resolution**: (b) — full top-level purpose-based tree; `docs/2.0.0/` content migrates into it (version-sensitive pages keep version context in-content or under a versioned subdir per doc-02's plan). This SUPERSEDES the earlier recommendation (c)→(a).
- **Blast radius**: every doc-* step's `touches` paths depend on this; wrong choice = doc rework (content-only, no API).
- **Gates**: doc-02 (and transitively doc-03..07).

## D25 — Doc-validation CI tooling + blocking policy — **[gates doc-05] RESOLVED 2026-12-16: option (b) BLOCKING/HARD**

- **User decision (2026-12-16)**: "harderd, and disciplined, core is a very important repo" — doc validation is BLOCKING in CI from introduction, not advisory. CI must be green on doc checks like it is on tests.
- **Context** (roadmap B): automated markdown/link/Mermaid validation + doc CI stage.
- **Options**: tooling — markdown-link-check (lycheeverse) vs prettier/markdownlint vs custom grep-based link checker vs mermaid-cli for diagram validation; policy — advisory (warn) first vs blocking from day one.
- **Resolution**: (b) blocking — markdownlint + link-checker + mermaid syntax validation as a required CI job. Because it blocks, the doc-05 step must FIRST clean existing violations (or the job lands only after the tree is clean — sequencing inside doc-05).
- **Blast radius**: new CI step (build change); blocking mode can turn CI red until the docs tree passes — accepted by user.
- **Gates**: doc-05.

## D26 — JMH dependency + performance regression thresholds — **[gates mat-11 detail] RESOLVED 2026-12-16: IMPLEMENT JMH benchmarks**

- **Context** (roadmap A P5): JMH baselines for hot paths; thresholds in CI are optional.
- **Options**: (a) JMH in a separate `jmh` sourceSet/test-jar (no consumer impact); (b) separate benchmark module/subproject; thresholds — none/manual vs CI-gating.
- **Recommendation**: (a) + no CI gating initially (nightly/manual), thresholds documented.
- **Blast radius**: build-scoped dependency (org.openjdk.jmh) — public repo build change.
- **Resolution (user 2026-12-16)**: "yeah add them already ... core is very important it must be organized as enterprise lib" — JMH benchmarks added now: separate `jmh` sourceSet, benchmarks for hot paths (execution dispatch, terminal rendering, metrics recording, HTTP send path), manual/nightly runs; thresholds documented, CI gating deferred.
- **Gates**: mat-11 decomposition — scope confirmed.

## D27 — Vulnerability scanning + SBOM tooling — **[gates mat-10 detail] RESOLVED 2026-12-16: IMPLEMENT**

- **Context** (roadmap A P4): vuln scanning and SBOM generation.
- **Options**: OWASP dependency-check (Maven plugin, heavy) vs GitHub-native Dependabot+dependency graph vs Trivy/Grype CI scan; SBOM — CycloneDX Maven plugin vs Syft.
- **Recommendation**: GitHub-native Dependabot alerts (zero build change) + optional Trivy scan job; SBOM via CycloneDX plugin only if release process needs it.
- **Blast radius**: CI/build additions; Dependabot is repo-settings level (needs admin, not code).
- **Resolution (user 2026-12-16)**: "do not skip implement it too" — full scope: GitHub-native Dependabot (already enabled on repo) + Trivy (or equivalent) CI vuln-scan job + CycloneDX SBOM generation in the build/release path.
- **Gates**: mat-10 decomposition — scope confirmed.

## D28 — Reproducible-builds / release-verification scope vs execution-management §17 — **[gates mat-12 detail] RESOLVED 2026-12-16: guarantees-registry approach**

- **Context** (roadmap A P6): reproducible builds + release verification overlap execution-management `sections/17-verification-publication.md` (APPROVED-EXECUTING) — must reference, not duplicate.
- **Options**: (a) defer entirely to execution-management §17; (b) external-audit adds only the guarantees-registry + evidence-collection parts §17 doesn't cover.
- **Recommendation**: (b)-minimal — mat-12 produces the guarantees registry; release mechanics stay with §17.
- **Blast radius**: process/docs only.
- **Resolution (user 2026-12-16)**: "yeah do it" — mat-12 produces the guarantees registry + evidence collection; release mechanics remain owned by execution-management §17 (no duplication).
- **Gates**: mat-12 decomposition — scope confirmed.

## D29 — JavaDoc retrofit for IDE-visible API docs (doc-01 OQ-1) — **RESOLVED 2026-12-16: retrofit Javadoc**

- **Context**: roadmap B §7.2 mandates JavaDoc on public API; house style forbids Javadoc (`//` contract comments instead) — doc-01 found 0 `/** */` blocks across 90 public contracts (78 `interfaces/` + 11 `execution/spi/` + package-info). User wants IDE-hover docs AND much richer per-interface documentation.
- **User decision (2026-12-16)**: "add java doc in order to be able to see docs inside IDE, but docs in general must be way improved, per each interface per each context, I need examples, descriptions, exploitation examples, dependencies graphs across all modules."
- **Resolution**: (b) retrofit real `/** */` Javadoc on the public API surface — every `Lx*Int` interface + `execution/spi/*Int` + key public classes (`ModuleManager`, builders, `ProcessingResult`, lifecycle/execution entry points). Javadoc must describe actual contracts (purpose, params, return, pre/post-conditions, thread-safety, side effects, `@since`) — verified against implementations, never invented. The `//` contract comments stay as the in-file summary; Javadoc carries the IDE-facing detail. House-style rule is amended for public API surfaces only (record in STYLE_GUIDE.md during doc-03).
- **Expanded scope (user)**: per-interface pages need descriptions + usage/exploitation examples; module dependency graphs across all modules (mermaid, verified against real wiring — ModuleManager registries, builder deps, fixed-root relationships).
- **Blast radius**: comment-only edits to ~90+ public files (no signature/behavior change); doc-03 scope grows — sub-split at gate if needed.
- **Gates**: doc-03.

## Decisions checklist — status after user gate (2026-12-15)

**RESOLVED:** D7 (a), D10 (a), D18 (a), D19 (a/enable), D20 (confirmed; `<=0`=unlimited, `>0`=hard ceiling), pub-01 (approved — ci.yml dev-trigger may be committed first on `dev`).
**RESOLVED-IN-PROGRESS 2026-12-16:** D1–D6, D8–D17 — user ordered ALL fixed: D1,D2,D8,D9,D11,D12,D14,D17 → ki-01..ki-08 (sections/06); D3,D4,D5,D6,D13,D15,D16 → ki-09..ki-15 (sections/07, planning). D7,D10,D18,D19,D20 already RESOLVED+implemented.
**RESOLVED 2026-12-16:** D24 = (b) full top-level docs hierarchy + `docs/2.0.0/` migration; D25 = (b) BLOCKING doc-validation CI; D29 (new, was doc-01 OQ-1) = retrofit Javadoc on public API + per-interface examples/descriptions + module dependency graphs.
**ALL RESOLVED 2026-12-16:** D21 (profiles yes / threshold no), D22 (JCStress YES — after core fixes), D23 (mutation testing YES — after core fixes), D26 (JMH YES — enterprise-grade benchmarks), D27 (vuln scan + SBOM YES), D28 (guarantees registry, §17 owns release). Ordering constraint: mat-07/mat-08 test-infrastructure steps run AFTER the ki-* wave + section-07 hard fixes complete. Note: D17 (API-compat gate) also gates part of mat-10.

| ID | Question (short) | Blocks step | Status | Outcome / recommendation |
|---|---|---|---|---|
| D1 | CAS-guard TaskRun terminal outcome writes? | follow-up | IN PROGRESS — user ordered fix (ki wave) | recommend yes (internal) |
| D2 | Suppress late task notifications after force-finalize? | follow-up | IN PROGRESS — user ordered fix (ki wave) | recommend yes |
| D3 | Keep silent shutdown finalization + document? | fix-12 wording | IN PROGRESS — user ordered fix (ki wave) | recommend keep + document |
| D4 | OOM degraded-state scope? | none (backlog) | IN PROGRESS — user ordered fix (ki wave) | recommend document-only now |
| D5 | Task isolation beyond interrupts? | none (backlog) | IN PROGRESS — user ordered fix (ki wave) | recommend no — cooperative + D19 outcome |
| D6 | Consolidate state tracks or document? | fix-12 wording | IN PROGRESS — user ordered fix (ki wave) | recommend document now |
| D7 | Harden storeFixedRootModule + fixed-root LxProgressControllerInt? | ~~fix-11~~ ungated | **RESOLVED+IMPLEMENTED** (fix-11, 366973c-era dev commits) | validate inside methods; no null-clear of fixed roots; LxProgressControllerInt fixed-root; ModuleManager setter rerouted |
| D8 | Null-safe bootstrap vs fixed-root seeded modules? | follow-up | IN PROGRESS — user ordered fix (ki wave) | recommend null-safe check |
| D9 | Lifecycle gating scope? | none (backlog) | IN PROGRESS — user ordered fix (ki wave) | recommend minimal now, full later |
| D10 | HTTP body cap approach? | ~~fix-05~~ ungated | **RESOLVED+IMPLEMENTED** (fix-05: 1 GiB cap) | configurable cap, safe default |
| D11 | Retry backoff/jitter additive knobs? | follow-up | IN PROGRESS — user ordered fix (ki wave) | recommend additive only |
| D12 | Vault trust-all fallback policy? | none (backlog) | IN PROGRESS — user ordered fix (ki wave) | recommend opt-in flag |
| D13 | Secret→String escapes: document vs mitigate? | fix-12 wording | IN PROGRESS — user ordered fix (ki wave) | recommend document + minor log fix |
| D14 | Additive test reset hook for registry? | follow-up | IN PROGRESS — user ordered fix (ki wave) | optional |
| D15 | OUTPUT_LOCK over I/O: document? | fix-12 wording | IN PROGRESS — user ordered fix (ki wave) | recommend document |
| D16 | WARNING success/error convention: document? | fix-12 wording | IN PROGRESS — user ordered fix (ki wave) | recommend document |
| D17 | Add API-compat gate to CI? | none (build) | IN PROGRESS — user ordered fix (ki wave) | recommend yes, non-blocking first |
| D18 | Closed series retention policy? | ~~fix-07~~ ungated | **RESOLVED (a)** | evict on close (aggregate to workload level first if design requires) |
| D19 | Enable tracked-thread interrupt escalation? | ~~fix-03~~ ungated | **RESOLVED (a)** | ENABLE — wire track/untrackCurrentThread |
| D20 | MAX_WORKLOADS ceiling semantics? | ~~fix-01~~ spec updated | **RESOLVED** | `<=0` = unlimited; `>0` = hard ceiling |
| pub-01 | Own/commit the uncommitted ci.yml dev-trigger edit on `dev`? | publication gate | **RESOLVED/APPROVED** | user confirmed: all changes on `dev` only; commit ci.yml dev-trigger first on `dev` |
| D21 | Test profiles + coverage thresholds? | mat-06 (+mat-05 thresholds) | **RESOLVED** profiles yes / threshold no | user 2026-12-16 |
| D22 | JCStress/property-based testing? | mat-07 | **RESOLVED** implement AFTER core fixes | user 2026-12-16 |
| D23 | Mutation testing? | mat-08 | **RESOLVED** implement AFTER core fixes | user 2026-12-16 |
| D24 | Docs hierarchy: extend docs/2.0.0 vs top-level split? | **doc-02 → doc-03..07** | RESOLVED (b) full top-level split + 2.0.0 migration | user 2026-12-16 |
| D25 | Doc-validation CI tooling + blocking? | **doc-05** | RESOLVED (b) BLOCKING doc CI | user 2026-12-16 |
| D26 | JMH dep + perf thresholds? | mat-11 detail | **RESOLVED** implement JMH sourceSet benchmarks | user 2026-12-16 |
| D27 | Vuln scanning + SBOM tooling? | mat-10 detail | **RESOLVED** implement vuln scan + SBOM | user 2026-12-16 |
| D28 | Reproducible builds vs exec-mgmt §17? | mat-12 detail | **RESOLVED** guarantees-registry; §17 owns release | user 2026-12-16 |
| D29 | JavaDoc retrofit on public API? | doc-03 | RESOLVED retrofit + per-interface examples + dep graphs | user 2026-12-16 |
