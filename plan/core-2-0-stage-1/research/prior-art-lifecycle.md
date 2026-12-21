# Prior art and lifecycle research — Core 2.0 Stage-1 (AUD-001 / AUD-002)

Researcher: R4 (read-only; artifact persisted by orchestrator). NOTE: R4 reported the `plan/` tree absent and no git access — that was a tooling limitation of its environment. Orchestrator verified: `plan/` exists with ~25 initiative trees; all UR/external-audit deliverables ARE committed on `dev` (clean tree except `orch/`); baseline `1121ceb` on origin/main is the merge of dev tip.

## 1. Mandate and scope

Mine prior pipeline artifacts and lifecycle/bootstrap code in `DP-3510/core` to establish what the new Core 2.0 Stage-1 initiative must REUSE vs REPLACE, and surface known issues relevant to AUD-001 (execution dispatch) and AUD-002 (universal `ModuleSecInt`, polymorphic token infra with `char[]` secrets + sanitization, STRICT_PROTECTION/DYNAMIC_ACCESS one-time mode, CORE output events).

## 2. Confirmed facts

### 2.1 Universal registry — what was built (all committed)

- Contracts: `LxRegistryInt`, `LxRegistryManagerInt`, `LxRegistryEntryInt`, enums `RegistryBootstrapPhase` (IN_PROGRESS/COMPLETED), `RegistryEntryState` (ACTIVE/REMOVED), `RegistryLockState` (UNLOCKED/LOCKED) under `core/src/main/java/io/github/dp3510/core/interfaces/registry/` (CHANGELOG.md:118-129; docs/core/universal-registry.md:4,32-39).
- Implementations: `registry/RegistryModule.java` (sole `LxRegistryInt`, one `MUTATION_LOCK` per store), `registry/RegistryManagerModule.java` (registry-of-registries, `REGISTRIES_LOCK`), `registry/RegistryUnlockToken.java`, `RegistryMutationBatch`, `RegistryOperationEvent`/`Kind`/`Emitter` (docs/core/universal-registry.md:3).
- Bootstrap wiring: `core/RegistryBootstrapModule.java` — opens the bootstrap window inside `CoreStarterModule.processing()` (`CoreStarterModule.java:95-96`), creates the manager via `RegistryManagerModule.createWithRootRegistry("core-root")` (`RegistryBootstrapModule.java:42,62`), stores it under reserved fixed-root key `ModuleManagerModule.REGISTRY_MANAGER_KEY` (`RegistryBootstrapModule.java:41,70`), registers the three module-registry stores (`RegistryBootstrapModule.java:167-199`), and closes via `completeBootstrap()` which re-asserts root `requestLock()` **before** the phase flip (`RegistryBootstrapModule.java:113-127` — ordering invariant from review-ur-04 F1 is already implemented).
- Store inventory (all NON-ROOT except `core-root`): `core-module-registry`, `core-builder-registry`, `core-module-factory-registry` (eager at bootstrap), `core-terminal-command-registry`, `core-secret-registry`, `core-execution-workload-registry` (lazy via `ModuleManager.registerConsumerRegistryStore`) (docs/core/universal-registry.md:53-62).
- Log event pipeline (ur-10/11/13): immutable `LogEvent<T>`, `LxLogEventGeneratorInt`/`LxLogInterceptorInt`/`LxLogProcessorInt`/`LxLogRouterInt`/`LxLogSinkInt`, `LogEventPipelineModule.emit` intercept→process→route; registry mutations emit structured `RegistryOperationEvent` (12 kinds) whose payload never carries the entry object — so stored `char[]` secrets cannot leak into sinks (docs/core/universal-registry.md:23-28,99-107; CHANGELOG.md:130-140).
- Concurrency discipline already codified: `DeferredResult` pattern — never construct a `ProcessingResult` inside a held lock (T-0002, docs/core/universal-registry.md:131-135); quiet `*WithoutOutput` factories for pipeline plumbing (docs/core/universal-registry.md:106-107).

### 2.2 Universal registry — explicit accepted limitations (defer to Stage-1)

- **Token is capability-by-obscurity, NOT access control.** Docs state plainly: "a determined in-process caller can mint a token; enforcement is 'explicit UNLOCK + WARNING audit events'" (docs/core/universal-registry.md:114-124). `RegistryUnlockToken` is a `String registryId` holder with package-private ctor (RegistryUnlockToken.java:19-34); reusable, never single-use, "revocation is out of scope" (RegistryUnlockToken.java:16-18). `issueUnlockToken` is deliberately absent from `LxRegistryManagerInt`; reaching it requires a cast to `RegistryManagerModule` (RegistryBootstrapModule.java:134-153). → This is exactly the surface the new audit's polymorphic token infra + STRICT_PROTECTION/DYNAMIC_ACCESS mode is meant to replace/harden.
- **Tombstones are unbounded.** `remove` leaves a REMOVED entry retaining its payload for the registry lifetime; only `clearForTests()` purges (docs/core/universal-registry.md:136-139).
- **`getRegistryStore()` is dangerous-use.** Live-payload `get(key)`, bypasses consumer locks like `SECRET_LOCK` (docs/core/universal-registry.md:140-145; SecretManagerModule.java:40-49).
- **No core-level lifecycle gating.** `CoreLifecycleState` has NOT_STARTED/BASIC_STARTED/STARTED/FAILED/SHUTTING_DOWN/TERMINATED (`lifecycle/CoreLifecycleState.java:6-12`) but "the status object is still write-only telemetry that gates nothing. Registry mutations stay legal during bootstrap and shutdown, a failed bootstrap leaves partially registered modules (no rollback), and concurrent bootstrap is unguarded" (docs/operations/known-issues.md:224-229).
- **Static registry retention after shutdown** — module registries never cleared with a custom `ShutdownHandler`; `resetForTests()` is test-only (docs/operations/known-issues.md:230-235).
- **Seeded modules are removable** — seeded ≠ fixed-root; bootstrap validates the ones it cannot rebuild but "treat removal as consumer misuse" (docs/operations/known-issues.md:214-223).
- NOT-A-REGISTRY verdicts recorded for worker-pool owner tokens, perf series maps, scheduler bookkeeping CHMs, progress sessions, execution admission atomics (docs/core/universal-registry.md:291-296) — these stay CHM/atomic.

### 2.3 AUD-001 — execution dispatch state

- The admission/admission-gate half is hardened: identity re-check inside `admissionGate`, `inFlightRuns` reservation, `discardUnadmittedRun` unwind (`ExecutionManagerModule.java:540-576`).
- **The audit's claimed flaw is CONFIRMED in code.** At `ExecutionManagerModule.java:595-608`, a `scheduleWorkload` error is split on `activeRun.getTerminalTaskCount().get() == 0`. `terminalTaskCount` counts *terminal* slots, not *dispatched/submitted* slots (`ActiveWorkloadRun.java:34,57,70` — there is NO submitted/dispatched counter on `ActiveWorkloadRun`). A scheduler that submitted slots to the pool (accepted, running, not yet terminal) and then returned an error hits the `== 0` branch → `failAllTaskRuns` → `failTaskRunDispatch` claims each slot's outcome via first-wins `trySetTerminalOutcome(FAILED, ...)` (`TaskRunExecutionSupport.java:136-196`). Exactly-once notification still holds, but a live worker's honest outcome is preempted/misrecorded — the "zero-dispatch" branch is really "zero-terminal-so-far". Partial-dispatch discrimination needs a submission counter or scheduler-reported accepted/rejected accounting, not the terminal counter.
- The fix wave already landed and is pinned: `ExecutionManagerDispatchFailureRegressionTest` (DEV-001/ur-14, commit 4d3e154 per test header lines 55-67) covers zero-dispatch fail-all, partial dispatch aggregation, per-slot pool rejection, concurrent schedule failures — all pinned "exactly once". The gap the test does NOT cover is error-after-submission-with-zero-terminal (the in-flight race above).
- Other documented execution limitations: cooperative-only cancellation (opt-in abandon watchdog `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS`), permits unenforced on the cancel/shutdown path, `taskRunStates` bookkeeping is diagnostic-only (docs/operations/known-issues.md:164-210).

### 2.4 Lifecycle / bootstrap current state machine

- `CoreLifecycleState`: NOT_STARTED → BASIC_STARTED → STARTED; FAILED from any bootstrap step; STARTED → SHUTTING_DOWN → TERMINATED via `ShutdownControllerModule` (docs/core/bootstrap-and-lifecycle.md:87-92,148-165; `lifecycle/ShutdownControllerModule.java:93,115`).
- `ShutdownControllerModule` is re-entry safe (static latch, stored result, isolated steps) (docs/core/bootstrap-and-lifecycle.md:103-117).
- `RegistryBootstrapModule` ordering invariant (LOCK before COMPLETED) already correct — Stage-1 mode selection can hook `completeBootstrap()` or sit alongside it; the "one-time mode selection" concept does not yet exist.
- For AUD-002 Stage-1, bootstrap coordination surface is: `CoreStarterModule.processing()` lines 95-96 (open), ~275 (close via `completeBootstrap`), plus `RegistryBootstrapModule.issueRootUnlockToken()` (`:144`) as the current single privilege path the new token infra must subsume or wrap.
- No `ModuleSecInt`, `ProtectionMode`, `STRICT_PROTECTION`, or `DYNAMIC_ACCESS` identifiers exist anywhere in the repo (grep over all sources — only an unrelated `printPerfModuleSection` match). No universal `LxModuleInt` base contract exists; interfaces are role-based per domain (`interfaces/{lifecycle,commands,terminal,progress,logging,execution,configuration,performance,modules,environment,network,registry}`).

### 2.5 Secrets hygiene — reusable machinery for AUD-002 token secrets

- `char[]` discipline already exists: `SecretManagerModule` stores `char[]` in a NON-ROOT registry with copy-on-put/zero-on-replace serialized on `SECRET_LOCK` (SecretManagerModule.java:14-38); tombstones retain the already-zeroed array.
- Documented `String`-escape limits: Spring `Ssl` APIs, `HttpRequest` URI/headers, Jackson `asString()`, `System.getenv` (docs/operations/known-issues.md:101-137).
- Sanitization precedents: `@Sensitive` annotation + heuristic name redaction in `Output` (docs/operations/known-issues.md:139-143); `X-Vault-Token` URI-path `/***` replacement (docs/operations/known-issues.md:115-118); `RegistryOperationEvent` payloads deliberately exclude entry objects (docs/core/universal-registry.md:104-105).
- `LogStatus` already has `SECURITY` (orange) and `CORE` (bold cyan) statuses (`ProcessingResult.java:67,75,276-278`); `<=== L0 CORE STARTED ===>` banners use `LogStatus.CORE` (CoreStarterModule.java:143). AUD-002 "CORE output events" can emit through the existing `LogEventPipelineModule` rather than new plumbing.

### 2.6 Docs landscape — where AUD-002 docs go

- Evergreen tree is purpose-based (D24): `docs/{architecture,core,api,guides,operations,testing,reference,development,templates}`; `docs/2.0.0/` is a FROZEN snapshot — never edit (docs/README.md:15-26; .markdownlint-cli2.jsonc:48 freeze override).
- Convention: subsystem pages under `docs/core/` follow `templates/subsystem-page.md`; contracts get pages under `docs/api/interfaces/`; cross-cutting behavior notes (like universal-registry.md) live directly in `docs/core/`. A natural Stage-1 landing spot: `docs/core/module-security.md` (or extend `universal-registry.md` / `module-registry.md`) + an `docs/api/interfaces/` entry, plus a row in `docs/core/README.md` index.
- `docs/testing/guarantees-registry.md` (D28) is the claims→evidence registry; new guarantees must add rows with Status restricted to `covered`/`partial`/`documented-limitation`.
- `tools/docs/check-docs.sh` is BLOCKING CI: markdownlint-cli2, check-links.py (fragment anchors verified), check-mermaid.mjs (all mermaid must render), check-freshness.py (`**Last verified:** <version> — <YYYY-MM-DD>` footer mandatory on evergreen pages; frozen `docs/<version>/` exempt) (tools/docs/README.md:9-40).

## 3. Implementation implications — REUSE vs REPLACE map for Stage 1

| Audit demand | Existing asset | Verdict |
|---|---|---|
| Universal `ModuleSecInt` (not registry-tied) | Role-based `Lx*Int` contracts only; no common module contract | **NEW** — do not tie to `LxRegistryInt`; registry contracts stay as-is |
| Polymorphic token infra, `char[]` secrets, sanitization | `RegistryUnlockToken` (obscurity-only), `SecretManagerModule` char[]+zero discipline, `@Sensitive`/`/***` redaction, `RegistryOperationEvent` payload exclusion | **REPLACE** `RegistryUnlockToken` semantics (keep class for compat or reissue through new infra); **REUSE** char[] zero/copy patterns, redaction, payload-exclusion convention |
| STRICT_PROTECTION / DYNAMIC_ACCESS one-time mode | `RegistryLockState` UNLOCKED/LOCKED per store + root LOCK after bootstrap; `RegistryBootstrapPhase` one-shot flip | **REUSE** as the registry-level primitive the mode drives; **NEW** process-wide one-time mode selector (nothing comparable exists) |
| One-time selection hooked to bootstrap | `completeBootstrap()` already exactly-once + LOCK-before-COMPLETED ordering (RegistryBootstrapModule.java:99-132) | **REUSE** — extend this hook; preserve the ordering invariant |
| CORE output events | `LogStatus.CORE`, `LogEventPipelineModule`, `*WithoutOutput` factories | **REUSE** entirely |
| AUD-001 partial-dispatch fix | `terminalTaskCount`, `trySetTerminalOutcome`/`tryClaimTerminalNotification`/`tryClaimFinishedNotification` CAS claims, `failAllTaskRuns`, regression test | **REPLACE** the discriminator: needs a submitted/accepted counter (or scheduler bookkeeping), keep the CAS claims; extend regression test with in-flight-error case |
| Bootstrap coordination | `RegistryBootstrapModule` + seeded-module validation in `CoreStarterModule` | **REUSE**; note concurrent bootstrap is unguarded and no rollback (documented limitation — in scope for a later stage/AUD-005, not necessarily Stage-1) |

## 4. Contradictions, risks, open questions

- AUD-001 severity framing: code comments treat `terminalTaskCount==0` → `failAllTaskRuns` as the *designed* zero-dispatch path; the flaw is that the predicate cannot distinguish "nothing submitted" from "submitted but none terminal yet". Any fix must preserve the exactly-once claims and the runWorkload error contract the regression test pins (error on zero dispatch, success-WARNING on partial).
- Token revocation/single-use: current token is explicitly reusable and irrevocable; a one-time-mode design must decide whether existing `mutateUnlocked(token,batch)` callers (`ModuleManagerModule.storeFixedRootModule`, `CoreStarterModuleTest` paths) keep working under DYNAMIC_ACCESS.
- Mode selection timing: `completeBootstrap()` closes the window before upper-layer starters register modules — if STRICT_PROTECTION must allow L1/L2 registration, mode flip cannot be equated with root LOCK; open question for planners (where does the mode latch: bootstrap end, first module registration, or explicit call?).
- Orchestrator correction: plan/ tree and git history ARE accessible to the orchestrator (verified directly); R4's caveats reflect its read-only sandbox, not repo state.

## 5. Sources inspected

- `core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java` (full)
- `core/src/main/java/io/github/dp3510/core/core/CoreStarterModule.java` (40-159)
- `core/src/main/java/io/github/dp3510/core/registry/RegistryUnlockToken.java` (full)
- `core/src/main/java/io/github/dp3510/core/lifecycle/CoreLifecycleState.java` (full)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (540-660, 940-1100)
- `core/src/main/java/io/github/dp3510/core/execution/models/ActiveWorkloadRun.java` (full)
- `core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java` (100-199)
- `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerDispatchFailureRegressionTest.java` (1-403)
- `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (1-80)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java` (LogStatus grep)
- `docs/core/universal-registry.md`, `docs/core/bootstrap-and-lifecycle.md`, `docs/operations/known-issues.md`, `docs/README.md`, `docs/testing/guarantees-registry.md`, `tools/docs/README.md`, `CHANGELOG.md` (1-140)
- Greps: `CoreLifecycleState`, `RegistryUnlockToken|RegistryBootstrapModule|RegistryManagerModule`, `terminalTaskCount|dispatch`, `ModuleSec|STRICT_PROTECTION|DYNAMIC_ACCESS`, `interface Lx`
