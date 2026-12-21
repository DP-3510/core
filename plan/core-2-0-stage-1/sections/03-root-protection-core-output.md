# Section 03 — Root Protection (STRICT_PROTECTION / DYNAMIC_ACCESS) + CORE output classification

Initiative: `core-2-0-stage-1` · Planner: PLANNER-C (root protection, protection modes, CORE output) · Scope: audit AUD-002 §4.3.4–§4.3.7, §4.4, §4.5, §4.6 (test lists), decomposed into minimal steps.

Sibling ownership: Planner B owns the `ModuleSecInt` contract and the universal token infrastructure internals (`sections/02-security-token-infra.md`, not yet written). This section designs **against the contract surface Planner B must provide**; every such dependency is marked `ASSUMPTION-B#` below. Planner A (AUD-001 execution dispatch) has **no dependency** with this section.

All paths below are relative to `core/src/main/java/io/github/dp3510/core/` unless noted. Line anchors verified against the working tree on 2026-12-17.

---

## 1. Confirmed current state (evidence)

- Root gate: `registry/RegistryModule.java:167-209` — no-arg `requestUnlock()` always rejected on root; `requestUnlock(RegistryUnlockToken)` is impl-only. Token check `isUnlockTokenApplicable` at `:931-943`.
- Atomic window: `mutateUnlocked(token, batch)` `:237-256` → `applyUnlockedBatch` `:778-846` under one `MUTATION_LOCK`; all-or-nothing snapshots `:797-799`, rollback `:852-865`, prior lock state restored `:830`.
- **Bypass that exists today:** `requestUnlock(token)` transitions root to `UNLOCKED` and it *stays* UNLOCKED; untokened `register/replace/remove` then succeed while `LOCK_STATE == UNLOCKED` (`applyTypedRegister:954` etc. check only `LOCK_STATE`). Audit §4.4 "every root mutation requires a valid token" + "no bypass via alternative public methods" is **not met** by the current shape — this section closes it (decision D4).
- Manager: `registry/RegistryManagerModule.java` — `REGISTRIES_LOCK:31`, phase flip `completeBootstrap:189-208`, `issueUnlockToken:221-244` (impl-only), root-unregister gate `lockIfUnlocked` consume `:325-336`.
- Bootstrap: `core/RegistryBootstrapModule.java` — `processing()` opens window `:56-97`; `completeBootstrap()` `:113-132` locks root BEFORE phase flip (invariant from review-ur-04 F1 — **preserve**); `issueRootUnlockToken()` `:144-158` is the only issuance path today.
- Wiring: `core/CoreStarterModule.java` — window opens `:95-102`, closes at `:160` (`CORE_AUTO_START=false`) or `:275` (full). **Both close sites funnel through `RegistryBootstrapModule.completeBootstrap()`** — the single latch point. `buildBasicModules` runs at `:106`, i.e. *before* both close sites, so a config module built there is available at latch time.
- Upper layers: L1/L2 register modules into `ModuleManagerModule.MODULE_STORE` (`core-module-registry`, **non-root**, UNLOCKED for process lifetime — `ModuleManagerModule.java:74,80`) and lazily-registered consumer stores (`ModuleManager.registerConsumerRegistryStore`, `ModuleManager.java:111-132`). **No upper-layer flow mutates `core-root`.** The root registry is a protection boundary, not a storage backend used by bootstrap.
- Logging: `LogStatus.CORE` exists as a *severity* (`ProcessingResult.java:75`) with own toggles `DebuggingModule.CORE_OUT_PUT` (`modules/DebuggingModule.java:11,26`, env `DEBUGGING_MODULE_CORE_OUT_PUT`) and `FileLoggingModule.FILE_LOGGING_CORE_OUT_PUT` (`modules/FileLoggingModule.java:22,42`). `LogEvent` (`tools/debugging/LogEvent.java:42-49`) has **no category field**. Suppression point: `LogEventProcessorModule.java:35-36`. Router: `LogEventRouterModule.java:112-151`, `dispatchLocked` `LogOutputModule.java:238-267`. Structured registry events: `RegistryOperationEvent` + `RegistryOperationKind` (13 kinds) + `RegistryOperationEventEmitter` (post-lock DeferredResult emission, returns `*WithoutOutput` — one event per outcome, no duplication).
- Config pattern: `modules/XxxModule implements LxConfigurableInt` (UPPER_SNAKE finals, no-arg `ARE_SET=false`, full ctor `ARE_SET=true`); env parsing in `builders/env/modules/XxxModuleBuilder` via `environment.parseString/parseInt/parseLong/parseBoolean`; module keys registered in `ModuleBuilderControllerModule` `BASIC_MODULE_KEYS:52-59` + `createModuleBuildEntries:328-336`; built modules placed typed via `placeModuleByType:455-462`.

---

## 2. Design decisions

### D1 — Mode machine and latch point: env config latched inside `RegistryBootstrapModule.completeBootstrap()`

**Decision.** The protection mode is selected **once**, inside `RegistryBootstrapModule.completeBootstrap()` — the single funnel both `CoreStarterModule` close sites (`:160`, `:275`) already use — and latched into `RegistryManagerModule` (the owner of `BOOTSTRAP_PHASE`, `RegistryManagerModule.java:34`).

**Why not the alternatives:**

- *Latch at bootstrap open (`processing()`, `RegistryBootstrapModule.java:56`):* rejected — the env-built config module does not exist yet at `:95` (basic modules build at `CoreStarterModule.java:106`), and open-time selection would let a failed bootstrap leave a latched mode with no phase to govern.
- *`completeBootstrap(mode)` argument:* rejected — changes the `LxRegistryManagerInt.completeBootstrap()` contract and every caller; the mode is process configuration, not a per-call parameter. Audit wants it *readable* and fixed, which a stored latch provides.
- *Dedicated selection step called by `CoreStarterModule`:* viable but adds a second funnel that both `:160` and `:275` must remember; folding selection into the existing exactly-once `completeBootstrap()` gives atomicity with the phase flip for free.

**Mode enum.** New `interfaces/registry/RootProtectionMode.java`:

```java
public enum RootProtectionMode {
    /** Token issuance restricted to the bootstrap window; every root
        mutation still requires a valid token. */
    STRICT_PROTECTION,
    /** Token issuance stays available after bootstrap under the
        centralized policy; every root mutation still requires a token. */
    DYNAMIC_ACCESS
}
```

Placed in `interfaces/registry/` (not a new `interfaces/security/`) because it is a property of the root-registry protection domain that already lives there (`RegistryBootstrapPhase`, `RegistryLockState`); Planner B's `ModuleSecInt` may reference it — flagged as a shared-surface coordination point, not a conflict (see §7).

**Config module.** New `modules/RootProtectionModule.java` (`LxConfigurableInt`, house pattern):

| field | env var | default |
|---|---|---|
| `ROOT_PROTECTION_MODE` (String, validated to enum name) | `ROOT_PROTECTION_MODE` | `"STRICT_PROTECTION"` (fail-safe default) |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` (int ≥ 1) | `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `8` — *ASSUMPTION: audit text for the default limit was not available to research; treat as planner-assumption pending audit §4.3.5 wording* |

Builder `builders/env/modules/RootProtectionModuleBuilder.java` follows `FileLoggingModuleBuilder` exactly: `parseString`/`parseInt`, `validateInputArgs` rejects unknown mode strings and limits < 1, `tryToBuild()` null-on-failure, `build()` returns `ProcessingResult<RootProtectionModule>`. Registration: new key `ROOT_PROTECTION_MODULE_KEY = "root-protection-module"` in `ModuleBuilderControllerModule`, added to `BASIC_MODULE_KEYS` (`:52-59`) and `createModuleBuildEntries` (`:336`) — built during `buildBasicModules` (`CoreStarterModule.java:106`), i.e. before both `completeBootstrap()` call sites.

**Latch mechanics in `RegistryManagerModule`:**

```java
private volatile RootProtectionMode PROTECTION_MODE;   // null until latched

// impl-only, composition root — NOT on LxRegistryManagerInt (same trust
// model as issueUnlockToken: the cast IS the privilege boundary)
public ProcessingResult<RootProtectionMode> selectProtectionMode(RootProtectionMode mode)

// read contract — added to LxRegistryManagerInt so the token layer and
// consumers can read the latched mode through the interface
public RootProtectionMode getProtectionMode()
```

Rules inside `REGISTRIES_LOCK` via the existing `DeferredResult` pattern:

- Allowed only while `BOOTSTRAP_PHASE == IN_PROGRESS`.
- First selection stores the mode and emits `RegistryOperationKind.PROTECTION_MODE_SELECTED` (new kind, §6).
- Re-selection with the **same** mode is idempotent success (INFO) — required because a failed `completeBootstrap()` (e.g. root `requestLock()` failure) leaves phase `IN_PROGRESS` and the retry must not be rejected (bootstrap-failure recovery, §4.3.6).
- Re-selection with a **different** mode is WARNING-rejected — "mode fixed after selection".
- After `COMPLETED`, selection is rejected — "no runtime re-selection".

**Orchestration in `RegistryBootstrapModule.completeBootstrap()` (`:113-132`)**, new order:

1. manager null-check, root null-check (unchanged `:115-121`).
2. Resolve configured mode: `ModuleManager.getModule(RootProtectionModule.class)` → typed fetch; absent module (tests, bare `RegistryBootstrapModule` use) → defaults `STRICT_PROTECTION` + default limit. Invalid stored value impossible (builder validates).
3. `((RegistryManagerModule) manager).selectProtectionMode(mode)` — latch **before** the lock/flip so a latch failure leaves everything untouched and retryable.
4. `rootRegistry.requestLock()` (unchanged — preserves the LOCK-before-COMPLETED invariant).
5. `registryManager.completeBootstrap()` (phase flip, unchanged).

Latch-then-lock ordering consequence: if step 4 fails, mode is latched but phase stays `IN_PROGRESS`; the retry re-runs step 3 idempotently (same mode) — no inconsistency, `completeBootstrap()` cannot create a COMPLETED-but-unprotected or latched-but-unreachable state. If step 3 fails (only possible on a *different*-mode re-entry, which cannot happen through this path), nothing changed.

**L1/L2 interaction (resolves research §4 open question):** upper layers never mutate `core-root` — they write non-root stores (`core-module-registry` etc.) which stay UNLOCKED. Latching the mode at core `completeBootstrap()` therefore does **not** interfere with L1/L2 module registration. Under `STRICT_PROTECTION`, post-bootstrap root-token *issuance* is closed — upper layers that need root mutation must obtain tokens during the window or run `DYNAMIC_ACCESS`; this is exactly the intended semantic difference (§3).

### D2 — STRICT_PROTECTION vs DYNAMIC_ACCESS: differ ONLY in token issuance/availability policy

Per the mandate and audit §4.3.4–§4.3.5, **token presentation is mandatory under both modes**; the modes differ only in *who can obtain a token and when*:

| Policy | `STRICT_PROTECTION` | `DYNAMIC_ACCESS` |
|---|---|---|
| Token issuance window | Only while `BOOTSTRAP_PHASE == IN_PROGRESS` (the composition-root window). Post-`COMPLETED` issuance for the root scope is rejected. | Issuance remains available after `COMPLETED` through the same centralized issuance path. |
| Active-token limit | `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` enforced by the token manager (Planner B) — same in both modes. | same |
| Token mandatory per root mutation | yes | yes |
| Token validity | TTL + revocation per token infra (Planner B); identical rules both modes | same |

Concrete enforcement split: the *mode latch and phase* live in `RegistryManagerModule` (this section); the *issuance gate* is a query the token layer calls — new impl-only method on `RegistryManagerModule`:

```java
// impl-only — consumed by Planner B's token manager (ASSUMPTION-B3)
public boolean isRootTokenIssuancePermitted()
// returns: BOOTSTRAP_PHASE == IN_PROGRESS
//       || (PROTECTION_MODE == DYNAMIC_ACCESS && phase == COMPLETED)
```

During `IN_PROGRESS`, issuance is permitted in both modes (the bootstrap window is the issuance window for STRICT). `PROTECTION_MODE == null` (pre-latch) can only occur while `IN_PROGRESS`, so the first clause covers it — no third state leaks.

### D3 — Root mutation authorization flow (audit §4.4, §4.3.7)

**Centralized mechanism = `RegistryModule.mutateUnlocked(token, batch)`** — already the atomic UNLOCK→ops→restore window (`:237-256`, `:778-846`). All structural root mutations go through it; there is no other privileged mutation path.

**Changes to `RegistryModule`:**

1. **Close the UNLOCKED-persistence bypass.** Add `private boolean IN_PRIVILEGED_BATCH` (set inside `applyUnlockedBatch` after token validation, cleared on every exit incl. rollback/exception paths). The six entry-mutation bodies (`applyTypedRegister:948`, `applyTypedReplace:990`, `applyTypedRemove:1028`, `applyKeyedRegister:1073`, `applyKeyedReplace:1113`, `applyKeyedRemove:1148`) gain, *before* the `LOCK_STATE` check:

   ```java
   if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
       result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
       return;
   }
   ```

   Effect: `requestUnlock(token)` still performs the lock-state transition (needed by `unregisterRegistry(root)` via `lockIfUnlocked`, `RegistryManagerModule.java:325-336`), but a persistently-UNLOCKED root authorizes **no** entry mutation — every mutation must present the token inside the atomic batch window. Guard is unconditional on `ROOT` (no phase check — `RegistryModule` does not know the phase and does not need to; the bootstrap window never legitimately mutates `core-root`, verified: no production caller mutates the root registry).

2. **Token validation inside the lock, atomically with mutation.** In `applyUnlockedBatch` (`:783-791`), after the existing shape/binding checks, ROOT validation delegates to the universal token contract (ASSUMPTION-B1/B2): a **quiet** validation call — no `ProcessingResult` inside `MUTATION_LOCK` (T-0002). The validator performs check-and-consume under the token store's own lock; documented lock ordering is `MUTATION_LOCK → TOKEN_STORE_LOCK`, and the token layer never acquires registry locks while holding its own (leaf direction — same argument as `RegistryBootstrapModule.java:29-37`).

3. **Signature migration.** `requestUnlock(RegistryUnlockToken)` (`:191`) and `mutateUnlocked(RegistryUnlockToken, batch)` (`:237`) migrate to the universal token type (ASSUMPTION-B1: e.g. `LxTokenInt`). `RegistryUnlockToken` is retired or re-issued as one implementation of that contract by Planner B (audit §4.3.9 migration off the specialized impl; 2.0 allows the break — `core/japicmp-baseline.sh` may still flag it, see Open questions). `isUnlockTokenApplicable` (`:931-943`) keeps the non-root semantics (null accepted, foreign-bound rejected) and delegates root validation to the new path.

4. **Revocation race (§4.3.7).** `revokeToken` (Planner B) takes only `TOKEN_STORE_LOCK`; `mutateUnlocked` takes `MUTATION_LOCK` then `TOKEN_STORE_LOCK`. Linearization: a mutation whose token check runs before the revoke commits is authorized-before-revocation (legal); any check after fails ("revocation prevents subsequent authorizations"). No third state.

5. **`applySeedBatch` (`:707-723`)** already fails on root (null token → `isUnlockTokenApplicable` reject inside `applyUnlockedBatch`); keep — it is the non-root store seeding path (`ModuleManagerModule.java:582-601`). **`clearForTests` (`:730-741`)** remains a documented test-only escape that bypasses the gate — recorded as accepted limitation (Open questions).

6. **Emission discipline (T-0002) unchanged:** token-validation outcome and the mutation outcome are carried in the `DeferredResult` and emitted post-lock by `toOperationResult`/`rejectOperation`/`failOperation` (`:1211-1294`) as `RegistryOperationEvent`s; the token layer's own audit events are emitted by Planner B's emitter on its public entry points. If Planner B's consume-validation needs an audit event, the contract must provide a deferred/quiet variant callable under a foreign monitor (ASSUMPTION-B4) — otherwise the root-side `MUTATION_BATCH` event's `detail` carries the token-validation reason.

**Manager-side gates unchanged:** `applyRegisterRegistry`/`applyUnregisterRegistry` (`:275-341`) keep consulting the root's own lock state; `unregisterRegistry(root)` still requires the atomic `lockIfUnlocked()` consume. Root *unregistration* is a manager operation gated by UNLOCKED state — under the new model obtaining UNLOCKED still requires `requestUnlock(token)`, so the token requirement propagates.

### D4 — Token issuance policy surface (this section's half)

- `RegistryBootstrapModule.issueRootUnlockToken()` (`:144-158`) migrates to Planner B's issuance API (ASSUMPTION-B5: e.g. `TokenManagerModule.issueToken(scope=ROOT_UNLOCK, targetRegistryId=ROOT_REGISTRY_ID, ...)`), returning the universal token type. It additionally checks `isRootTokenIssuancePermitted()` semantics via the token manager's own policy hook — exact wiring is Planner B's; this section guarantees the mode/phase/limit inputs are readable (`getProtectionMode()`, `getBootstrapPhase()`, `RootProtectionModule.ROOT_PROTECTION_MAX_ACTIVE_TOKENS`).
- `RegistryManagerModule.issueUnlockToken` (`:221-244`) is superseded by the token infra; keep deprecated one release or remove per Planner B's migration plan (coordination point).

---

## 3. CORE output classification (audit §4.5)

### D5 — Design fork resolved: option (b), a separate category dimension on `LogEvent`

**Decision: add `LogEventCategory` to `LogEvent`; keep `LogStatus` purely severity.**

Rationale:

- Audit text: "category and severity must remain separate concepts." `LogStatus.CORE` is already a shipped *severity* meaning "core lifecycle milestone" (`ProcessingResult.java:74-75`, `docs/reference/conventions/result-statuses.md:29-39` — "never use it for per-module or per-request outcomes"). Retagging management ops to `LogStatus.CORE` (option a) would (i) collide two meanings on one enum, (ii) destroy outcome severity — a denied root mutation is a WARNING-grade security event, not a milestone, (iii) violate the documented CORE-status discipline.
- Option (b) preserves severity for stream selection (`isErrorStream`, `LogEventRouterModule.java:195-204`), colored prefix, and `RegistryOperationEvent.logStatus`, while the category drives channel/gating — exactly the audit's "distinct output type/channel, NOT merely LogStatus.WARNING reuse".

**New enum** `tools/debugging/LogEventCategory.java`:

```java
public enum LogEventCategory {
    /** Routine operational output — gated by per-status *_OUT_PUT toggles. */
    ROUTINE,
    /** Core infrastructure management/security audit event — gated by
        the dedicated CORE-event channel config, never by WARNING_OUTPUT. */
    CORE
}
```

(`tools/debugging/` next to `LogEvent`; the enum is part of the event model, not a registry contract.)

**`LogEvent` changes** (`tools/debugging/LogEvent.java`): new `private final LogEventCategory category` field; existing two constructors delegate with `ROUTINE`; new full constructor adds `LogEventCategory category` (null → `ROUTINE`); `getCategory()` getter. Immutability preserved; interceptors may return a new `LogEvent` with a different category (same enrichment rule as other fields).

**`ProcessingResult` is NOT extended.** All CORE-category emission goes through event emitters that construct `LogEvent` directly — the established `RegistryOperationEventEmitter` pattern (`registry/RegistryOperationEventEmitter.java:51-85`). This avoids a second constructor axis on `ProcessingResult` and guarantees the *one-event-per-outcome, quiet-result* invariant (`*WithoutOutput` fabrics) that prevents duplication. Lifecycle milestone banners (`LogStatus.CORE` severity, e.g. `CoreStarterModule.java:143,279`, `ShutdownControllerModule.java:209`) **keep category `ROUTINE`** — they already have a dedicated severity channel; category `CORE` is reserved for management/security *operation* events. (A `BOOTSTRAP_COMPLETE` registry event legitimately carries severity `CORE` + category `CORE` — orthogonal, both apply.)

### D6 — "Created regardless of display config" + routing policy

**What "created" means (decision):** the `LogEvent` object is constructed by the emitter unconditionally; it always traverses `emit()` → interceptor chain → processor → router. "Display config controls display, not creation": per-channel toggles decide whether bytes reach console/file, never whether the event exists or is observable.

**Processor** (`LogEventProcessorModule.process:26-43`): category `CORE` events **bypass the all-channels-off suppression** — `process` returns success for them without consulting the per-status toggles. They always reach the router; the router's per-channel CORE-event toggles decide actual output. If every CORE-event toggle is off, the router writes nothing but the event was still created and seen by interceptors — the always-available audit observation point is the `LxLogInterceptorInt` chain (runs before the processor, `LogEventPipelineModule.java:111-123`). ROUTINE events keep the exact current gate (`:35-36`).

**Router** (`LogEventRouterModule.route:112-151`):

- `consoleOutput` for category `CORE` = `DebuggingModule.CORE_EVENT_OUT_PUT` (new toggle); for `ROUTINE` = existing `isConsoleOutputEnabled(logStatus)` — a CORE-category WARNING event is **never** gated by `WARNING_OUT_PUT` ("not mixed").
- `errorStream` derivation unchanged (severity-based).
- `formatEvent` unchanged — the routed line keeps the severity prefix; category is structural, not textual (decision: no new prefix; the dedicated file + toggles are the distinct channel).
- Additional named sinks (`routes` table, `:57-66`, `:132-143`) receive the same formatted line; the 4-arg sink overload below carries the category so sinks *can* filter.
- `LogOutputModule.dispatchLocked` (`:238-267`) gains a `LogEventCategory` parameter (package-private — safe).

**Sink contract** (`interfaces/logging/LxLogSinkInt.java`): add a default 4-arg overload

```java
public default void print(String output, boolean errorStream,
                          ProcessingResult.LogStatus logStatus,
                          LogEventCategory category) {
    print(output, errorStream, logStatus);
}
```

Foreign sinks keep working (default delegates). `FileLogSinkModule` overrides it; `AsyncFileLogSinkModule` (`tools/debugging/AsyncFileLogSinkModule.java:63-69,138-160`) carries `category` through `PendingLogEntry` (`:255-277`) to the delegate.

**File routing** (`FileLogSinkModule.write:79-111`, `isEnabled:156-170`, `fetchFileNames:172-193`): for `category == CORE`, gate on the new `FileLoggingModule.FILE_LOGGING_CORE_EVENT_OUT_PUT` (env `FILE_LOGGING_CORE_EVENT_OUT_PUT`, default `true`) and write to the dedicated `FILE_LOGGING_CORE_EVENT_FILE_NAME` (env, default `"core-events.log"`, validated like `isValidFileName:71-84`) **in every `FILE_LOGGING_MODE`** — a separate audit file, never mixed into `core.log`/per-type files and never gated by `FILE_LOGGING_WARNING_OUT_PUT`. `requiresImmediateFlush` (`:127-140`) returns true for category CORE. ROUTINE events are byte-identical to today.

**Config surface summary (new env vars, all via the builders/env pattern):**

| module | field | env | default |
|---|---|---|---|
| `DebuggingModule` | `CORE_EVENT_OUT_PUT` | `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` | `true` |
| `FileLoggingModule` | `FILE_LOGGING_CORE_EVENT_OUT_PUT` | `FILE_LOGGING_CORE_EVENT_OUT_PUT` | `true` |
| `FileLoggingModule` | `FILE_LOGGING_CORE_EVENT_FILE_NAME` | `FILE_LOGGING_CORE_EVENT_FILE_NAME` | `"core-events.log"` |
| `RootProtectionModule` (new) | `ROOT_PROTECTION_MODE`, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `ROOT_PROTECTION_MODE`, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `STRICT_PROTECTION`, `8` |

`DebuggingModule`/`FileLoggingModule` constructor chains gain the new params with the same compatibility-overload pattern already used for `CORE_OUT_PUT` (`DebuggingModule.java:41-51`, `FileLoggingModule.java:55-88`); `hasSameSettings`/`hasSameLifecycleSettings` (`FileLoggingModule.java:127-156`) extended accordingly.

### D7 — Emitters to migrate + new event kinds

- `RegistryOperationEventEmitter.emit` (`:62-70`): construct the `LogEvent` with `category = CORE`. Instantly classifies **all** registry operations — entry mutations, lock transitions, batches, registry-of-registries ops, `BOOTSTRAP_COMPLETE`, token-issue — as CORE output. Severity (`result.logStatus`) untouched.
- New generic management-event triple for non-registry infra ops, mirroring the registry precedent:
  - `tools/debugging/CoreOperationKind.java` — enum covering: `MODULE_REGISTERED/REPLACED/REMOVED` (module-registry facade ops), `FIXED_ROOT_STORED`, `LIFECYCLE_STATE_CHANGED`, `SHUTDOWN_STEP`, `ROOT_PROTECTION_DENIED` (generic denial carrier), `PROTECTION_MODE_SELECTED` is registry-scoped → stays in `RegistryOperationKind`.
  - `tools/debugging/CoreOperationEvent.java` — lean payload: `kind`, `subject` (module key/type/registry id), `detail`, `success`, `logStatus`; never payloads/secret material (same convention as `RegistryOperationEvent.java:33-39`).
  - `tools/debugging/CoreOperationEventEmitter.java` — public (used from `core/`, `registry/`, `lifecycle/` packages), same emit-then-quiet-result shape as `RegistryOperationEventEmitter`.
- Migration list (existing emitters retagged):
  - `ModuleManagerModule` facade denials that bypass the store (`:218,261,320,344,383,451,481,486` — fixed-root guards) and `storeFixedRootModule` outcomes → `CoreOperationEventEmitter` (they are management-state security events).
  - `ModuleManager` state setters that announce management state (`setEnvironment:170-179`, `setCoreLifecycleStatus` ~`:318`, other `set*/init*` module placements) → `CoreOperationEventEmitter` where the call is a discrete management state change; routine getter-side logs stay ROUTINE.
  - `RegistryBootstrapModule` (`processing`, `completeBootstrap`, `issueRootUnlockToken`) and `CoreStarterModule` step-failure/milestone `ProcessingResult`s that report *management state changes* → `CoreOperationEventEmitter`; pure `LogStatus.CORE` banners stay as decided in D5.
  - `ShutdownControllerModule` step-failure logs (`:149,165,178,188`) → CORE category.
  - Token issuance/revocation/secret-destruction events → **Planner B's token emitter must set `category = CORE`** (ASSUMPTION-B6; retag step included below in case ordering lands token infra first).
- New `RegistryOperationKind` values (this section): `PROTECTION_MODE_SELECTED`, `ROOT_MUTATION_DENIED` (when the batch-window guard or token check rejects — distinguishable from generic `MUTATION_BATCH` failure via `detail`), `UNLOCK_TOKEN_REVOKED` only if revocation is registry-visible (otherwise Planner B's `TokenOperationKind` owns it — coordination point).

### D8 — Concurrency / failure invariants (verify, don't re-invent)

- Sink failure isolation already holds: `dispatchLocked` catches per-sink (`LogOutputModule.java:244-266`), additional-sink loop catches (`LogEventRouterModule.java:133-143`), emitter catches pipeline throws (`RegistryOperationEventEmitter.java:74-76`). CORE events inherit this — "sink failure must not break management ops" is preserved by construction.
- Interceptor registration TOCTOU (`LogEventPipelineModule.java:63-66` contains→add) — fix to `interceptors.addIfAbsent(interceptor)` (`CopyOnWriteArrayList` supports it) in the CORE-1 step; flagged by research §2.5, tiny, same file already touched.
- "No secrets in output": payloads carry ids/kinds/`detail` strings only; `detail` must never interpolate secret values — enforced by review + the `RegistryOperationEvent` no-entry-object convention; `dataOutput` stays `false` on all management events.

---

## 4. Exact change list (file:line anchors)

**New files**

| file | purpose |
|---|---|
| `interfaces/registry/RootProtectionMode.java` | mode enum (D1) |
| `modules/RootProtectionModule.java` | protection config (`LxConfigurableInt`) |
| `builders/env/modules/RootProtectionModuleBuilder.java` | env parsing |
| `tools/debugging/LogEventCategory.java` | ROUTINE/CORE enum |
| `tools/debugging/CoreOperationKind.java` | management-event kinds |
| `tools/debugging/CoreOperationEvent.java` | management-event payload |
| `tools/debugging/CoreOperationEventEmitter.java` | management-event emitter |
| tests: `registry/RootProtectionModeTest`-style classes under `core/src/test/...` per step |

**Modified files**

| file:lines | change |
|---|---|
| `registry/RegistryManagerModule.java:31-43,189-244,275-341` | `PROTECTION_MODE` volatile; `selectProtectionMode` (impl-only, REGISTRIES_LOCK + DeferredResult); `getProtectionMode`; `isRootTokenIssuancePermitted` (impl-only); new event kinds on existing emit helpers |
| `interfaces/registry/LxRegistryManagerInt.java:96-113` | add `getProtectionMode()` (read contract) |
| `registry/RegistryModule.java:57-63,167-278,707-723,778-846,928-943,948-1186,1211-1294` | `IN_PRIVILEGED_BATCH` flag; root guard in 6 mutation bodies; token-validation delegation; signature migration to universal token type; event kinds |
| `core/RegistryBootstrapModule.java:113-158` | completeBootstrap orchestration (resolve→latch→lock→flip); `issueRootUnlockToken` → token-infra API |
| `core/ModuleManagerModule.java:442-495` + facade denials | retag management denials/stores to `CoreOperationEventEmitter` |
| `core/ModuleManager.java:170-179,~318` | retag state-setter announcements |
| `lifecycle/ShutdownControllerModule.java:149-188` | retag step failures |
| `tools/debugging/LogEvent.java:39-128` | category field + ctor + getter |
| `tools/debugging/LogEventProcessorModule.java:26-43` | CORE-category suppression exemption |
| `tools/debugging/LogEventRouterModule.java:112-151,214-224` | category-aware console toggle + 4-arg sink dispatch |
| `tools/debugging/LogOutputModule.java:238-267` | `dispatchLocked` category param |
| `tools/debugging/AsyncFileLogSinkModule.java:23,63-97,138-160,255-277` | category through queue entries |
| `tools/debugging/FileLogSinkModule.java:67-77,79-111,127-170,172-199` | category gating + `core-events.log` routing + immediate flush |
| `interfaces/logging/LxLogSinkInt.java:38-44` | 4-arg default `print` overload |
| `modules/DebuggingModule.java:9-76` | `CORE_EVENT_OUT_PUT` + ctor overloads |
| `modules/FileLoggingModule.java:13-156` | `FILE_LOGGING_CORE_EVENT_OUT_PUT`, `FILE_LOGGING_CORE_EVENT_FILE_NAME` + `hasSameSettings` |
| `builders/env/modules/DebuggingModuleBuilder.java:26-58` | parse `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` |
| `builders/env/modules/FileLoggingModuleBuilder.java:86-147` | parse the two new file vars + filename validation |
| `builders/ModuleBuilderControllerModule.java:38-59,328-336` | `ROOT_PROTECTION_MODULE_KEY` + entry |
| `tools/debugging/LogEventPipelineModule.java:63-66` | `addIfAbsent` TOCTOU fix |
| `registry/RegistryOperationKind.java:14-46` | `PROTECTION_MODE_SELECTED`, `ROOT_MUTATION_DENIED` |
| `registry/RegistryOperationEventEmitter.java:62-70` | `category = CORE` on emitted `LogEvent` |
| docs: `docs/core/universal-registry.md`, `docs/reference/conventions/result-statuses.md`, `docs/operations/known-issues.md`, `docs/testing/guarantees-registry.md`, possibly new `docs/core/module-security.md` + `docs/core/README.md` index row | doc updates (docs step) |

---

## 5. Contract assumptions on Planner B (`sections/02-security-token-infra.md`)

Marked `ASSUMPTION-B#`; names are indicative — the implementing agent must reconcile with the actual section-02 contract names before coding.

- **B1 — Universal token type.** A token contract (e.g. `interfaces/security/token/LxTokenInt` or `LxModuleSecTokenInt`) that `RegistryModule.requestUnlock`/`mutateUnlocked` can accept in place of `RegistryUnlockToken`. Required members (indicative): token id, bound scope/target, expiry, revocation state, secret material handled per `char[]` discipline.
- **B2 — Quiet in-lock validation.** A validation/consume entry point callable while the caller holds `MUTATION_LOCK`, returning a plain outcome (no `ProcessingResult` construction inside the call — T-0002), atomic against concurrent revocation under the token store's own lock. If B provides only emitting APIs, this section's RGP-4b needs a B-side quiet variant — escalate to orchestrator.
- **B3 — Issuance policy hook.** Token manager reads root-protection policy via `RegistryManagerModule.isRootTokenIssuancePermitted()` (impl-only, cast — same trust model as today) or `LxRegistryManagerInt.getProtectionMode()` + `getBootstrapPhase()`; active-token limit sourced from `RootProtectionModule.ROOT_PROTECTION_MAX_ACTIVE_TOKENS`.
- **B4 — Deferred token audit emission.** Consume-validation events either emitted by B's own post-lock path or carried in the root `MUTATION_BATCH` event `detail`.
- **B5 — Root issuance API.** Replacement for `RegistryManagerModule.issueUnlockToken`/`RegistryBootstrapModule.issueRootUnlockToken` honoring `isRootTokenIssuancePermitted`.
- **B6 — Token events are CORE category.** B's token-operation emitter (`TokenOperationEvent`-style) must construct `LogEvent` with `LogEventCategory.CORE`; new `TokenOperationKind` values for issue/validate/revoke/expire/destroy. If B lands first without the category, step CORE-3 retags it.

No dependency on Planner A (AUD-001 execution dispatch) — disjoint files.

---

## 6. Step decomposition

Verification baseline for every step: `mvn -B -ntp -f core/pom.xml test -Dtest=<TestClass>` from repo root; full gate `mvn -B -ntp -f core/pom.xml clean verify`; concurrency-tagged tests via `-Pconcurrency-tests` or `-Dtest.excluded.groups=` override; JCStress via `-Pjcstress` (not required per-step).

### Step RGP-1 — RootProtectionMode enum + RootProtectionModule config + env builder
- id: RGP-1
- stage: implementation
- title: Protection mode enum, config module, env builder, builder-controller wiring
- goal: `RootProtectionMode` (STRICT_PROTECTION/DYNAMIC_ACCESS), `RootProtectionModule` config (`ROOT_PROTECTION_MODE` default STRICT_PROTECTION, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` default 8), `RootProtectionModuleBuilder`, registered in `ModuleBuilderControllerModule` BASIC_MODULE_KEYS + createModuleBuildEntries so it builds during `buildBasicModules`.
- depends_on: []
- touches: `interfaces/registry/RootProtectionMode.java` (new), `modules/RootProtectionModule.java` (new), `builders/env/modules/RootProtectionModuleBuilder.java` (new), `builders/ModuleBuilderControllerModule.java`
- inputs: §2 D1; `FileLoggingModuleBuilder.java`, `ExecutionModuleBuilder.java` (enum-parse precedent `EXECUTION_MODULE_FAILURE_POLICY`), `ModuleBuilderControllerModule.java:38-65,323-339`
- outputs: the four files above; `ModuleManager.getModule(RootProtectionModule.class)` resolvable after basic-module build
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=RootProtectionModuleBuilderTest` green (new test: defaults, explicit STRICT/DYNAMIC, invalid mode rejected, limit<1 rejected)
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` green
- size: one module boundary (config + builder + registration)

### Step RGP-2 — Mode latch in RegistryManagerModule + issuance-permission query
- id: RGP-2
- stage: implementation
- title: PROTECTION_MODE latch, selectProtectionMode, getProtectionMode, isRootTokenIssuancePermitted
- goal: `RegistryManagerModule` holds `volatile RootProtectionMode PROTECTION_MODE`; `selectProtectionMode` (impl-only) enforces IN_PROGRESS-only + once + same-mode-idempotent + different-mode-rejected, emits `PROTECTION_MODE_SELECTED`; `getProtectionMode()` on impl + `LxRegistryManagerInt`; `isRootTokenIssuancePermitted()` impl-only query (IN_PROGRESS || DYNAMIC_ACCESS&&COMPLETED).
- depends_on: [RGP-1]
- touches: `registry/RegistryManagerModule.java`, `interfaces/registry/LxRegistryManagerInt.java`, `registry/RegistryOperationKind.java` (add `PROTECTION_MODE_SELECTED`)
- inputs: §2 D1/D2; `RegistryManagerModule.java:189-244` (DeferredResult + emit helpers to mirror)
- outputs: latched mode readable via `ModuleManager.getRegistryManager().getProtectionMode()`; selection audit event
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=RegistryManagerModuleTest,RegistryBootstrapModuleTest` green (existing) + new `RootProtectionModeLatchTest` covering: select during IN_PROGRESS ok; same-mode reselect ok; different-mode rejected WARNING; select after COMPLETED rejected; `isRootTokenIssuancePermitted` matrix (IN_PROGRESS→true both modes; COMPLETED+STRICT→false; COMPLETED+DYNAMIC→true)
- size: one class + one interface method + one enum value

### Step RGP-3 — completeBootstrap orchestration + issueRootUnlockToken migration seam
- id: RGP-3
- stage: implementation
- title: Mode resolution + latch inside RegistryBootstrapModule.completeBootstrap; issuance path retargeted
- goal: `completeBootstrap()` resolves `RootProtectionModule` config (absent → STRICT defaults), calls `selectProtectionMode`, then existing lock→flip order preserved; `issueRootUnlockToken()` retargeted to Planner B issuance API behind `isRootTokenIssuancePermitted` semantics.
- depends_on: [RGP-2, PLANNER-B token issuance contract (ASSUMPTION-B5 — external; if unavailable, land the completeBootstrap half and leave `issueRootUnlockToken` delegating to a clearly-marked TODO-free temporary path only if Planner B's step ordering allows — prefer splitting: RGP-3a completeBootstrap, RGP-3b issuance retarget)]
- touches: `core/RegistryBootstrapModule.java`, `core/CoreStarterModule.java` (only if call-site comments/ordering need updates — verify no signature change needed)
- inputs: §2 D1 ordering; `RegistryBootstrapModule.java:99-158`; `CoreStarterModule.java:157-164,266-280`
- outputs: one-time mode selection at bootstrap close on both auto-start paths; failed bootstrap leaves phase IN_PROGRESS + mode re-selectable idempotently
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=RegistryBootstrapModuleTest,CoreStarterModuleTest` green + new tests: mode latched STRICT by default; env `ROOT_PROTECTION_MODE=DYNAMIC_ACCESS` latches DYNAMIC (via `EnvironmentModule` override / `CoreBootstrapModule.builder().property(...)`); `completeBootstrap` failure (root lock failure injection) leaves retryable state; second `completeBootstrap` does not re-select
  - ordering invariant test: root `LOCKED` before phase `COMPLETED` still holds (existing ur-04 test coverage must stay green)
- size: one class orchestration change

### Step RGP-4a — Root mutation bypass closure (batch-window gate) — independent of token infra
- id: RGP-4a
- stage: implementation
- title: IN_PRIVILEGED_BATCH guard on root entry mutations
- goal: the six `apply*` mutation bodies reject on `ROOT && !IN_PRIVILEGED_BATCH` before the LOCK_STATE check; flag set/cleared inside `applyUnlockedBatch` on all exit paths; `requestUnlock(token)`/`mutateUnlocked` behavior otherwise unchanged (still `RegistryUnlockToken` until RGP-4b).
- depends_on: [] (independent — closes the bypass with today's token type; RGP-4b only swaps the token type/validation)
- touches: `registry/RegistryModule.java`
- inputs: §2 D3 item 1; `RegistryModule.java:778-846,948-1186`
- outputs: no untokened root entry mutation possible even while root UNLOCKED; all root mutations funnel through `mutateUnlocked`
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=RegistryProtectionTest,RegistryModuleTest,RegistryOperationEventTest` — update tests that relied on UNLOCKED-persistence (they must now use `mutateUnlocked(token, batch)`); new test: `requestUnlock(token)` → direct `register` rejected WARNING; batch via token succeeds; failed batch leaves LOCK_STATE/entries untouched
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` green
- size: one class, one concern

### Step RGP-4b — Universal token validation inside mutateUnlocked (Planner B dependent)
- id: RGP-4b
- stage: implementation
- title: Token type migration + atomic validate-and-mutate + revocation semantics
- goal: `requestUnlock`/`mutateUnlocked` accept the universal token contract; root validation delegates to B's quiet in-lock validator (ASSUMPTION-B1/B2/B4); revoked/expired/foreign tokens rejected; `RegistryUnlockToken` retired or adapted per B's migration; `issueUnlockToken`/`issueRootUnlockToken` retargeted.
- depends_on: [RGP-4a, PLANNER-B token contract steps (external, ASSUMPTION-B1..B5)]
- touches: `registry/RegistryModule.java`, `registry/RegistryUnlockToken.java` (deprecate/remove per B), `registry/RegistryManagerModule.java:221-244`, `core/RegistryBootstrapModule.java:144-158`, `core/ModuleManagerModule.java:465` (verify `mutateUnlocked(null,...)` non-root call unaffected), affected tests (`RegistryProtectionTest`, `RegistryConcurrencyTest`, `RegistryBootstrapModuleTest`, jcstress `RegistryModuleStressTest` if signature changes)
- inputs: §2 D3 items 2-6, §5 assumptions; B's actual contract names from `sections/02-security-token-infra.md`
- outputs: audit §4.4/§4.3.7 semantics — every root mutation token-validated atomically with the structural change; revocation linearizes correctly; no bypass via `applySeedBatch`/`clearForTests`(documented)/`lockIfUnlocked`(restrictive only)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=RegistryProtectionTest,RegistryConcurrencyTest,RegistryOperationEventTest,RegistryBootstrapModuleTest` green
  - new `RootProtectionTokenTest`: revoked token rejected; expired rejected; foreign-scope rejected; concurrent revoke-vs-mutate linearization test (concurrency tag → `-Pconcurrency-tests`); failed validation emits exactly one `MUTATION_BATCH`/denial event, no partial structure
  - jcstress registry stress still compiles/passes under `-Pjcstress` if signatures changed
- size: one class group + contract migration — if B's contract is not ready, this step stays PENDING/BLOCKED, it does not block RGP-4a or CORE steps

### Step CORE-1 — LogEventCategory + pipeline processor/router/sink-contract plumbing
- id: CORE-1
- stage: implementation
- title: Category dimension end-to-end through emit→intercept→process→route→sinks
- goal: `LogEventCategory` enum; `LogEvent.category` field/ctor/getter (default ROUTINE); `LogEventProcessorModule` CORE exemption; `LogEventRouterModule` category-aware console toggle + 4-arg sink dispatch; `LogOutputModule.dispatchLocked` category param; `LxLogSinkInt` 4-arg default; `LogEventPipelineModule.registerInterceptor` → `addIfAbsent`; `DebuggingModule.CORE_EVENT_OUT_PUT` + builder env; `FileLoggingModule` two new fields + builder envs + `hasSameSettings` extension (file-sink *behavior* lands in CORE-2).
- depends_on: []
- touches: `tools/debugging/{LogEventCategory,LogEvent,LogEventProcessorModule,LogEventRouterModule,LogOutputModule,LogEventPipelineModule}.java`, `interfaces/logging/LxLogSinkInt.java`, `modules/{DebuggingModule,FileLoggingModule}.java`, `builders/env/modules/{DebuggingModuleBuilder,FileLoggingModuleBuilder}.java`
- inputs: §3 D5/D6; `logging-pipeline.md` §2.1-2.6, §3 items 1-3,5
- outputs: category-aware pipeline; ROUTINE behavior byte-identical; CORE events never suppressed by processor, console-gated only by `CORE_EVENT_OUT_PUT`
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=LogEventTest,LogEventPipelineModuleTest,LogEventPipelineConcurrencyTest,LogEventRouterModuleTest,ProcessingResultEventPipelineTest,ProcessingResultTest,DebuggingModuleBuilderTest` (create builder test if absent), `FileLoggingModuleTest`-equivalent — all green; new `LogEventCategoryTest`: CORE event proceeds with all status toggles off; ROUTINE suppression unchanged; interceptor sees CORE event before processor; sink receives category via 4-arg overload
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` green (AsyncFileLogSinkModule/FileLogSinkModule still compile via default-method delegation until CORE-2)
- size: one pipeline concern across the debugging package + two config modules

### Step CORE-2 — File sink category routing (core-events.log) + AsyncFileLogSinkModule passthrough
- id: CORE-2
- stage: implementation
- title: Dedicated CORE-event file channel
- goal: `FileLogSinkModule` overrides 4-arg `print`: category CORE → `FILE_LOGGING_CORE_EVENT_OUT_PUT` gate + `FILE_LOGGING_CORE_EVENT_FILE_NAME` target in all modes + immediate flush; `AsyncFileLogSinkModule` carries category in `PendingLogEntry`.
- depends_on: [CORE-1]
- touches: `tools/debugging/FileLogSinkModule.java`, `tools/debugging/AsyncFileLogSinkModule.java`, `tools/debugging/FileLoggingControllerModule.java` (verify sink wiring needs no change)
- inputs: §3 D6 file-routing paragraph; `FileLogSinkModule.java:67-199`, `AsyncFileLogSinkModule.java:23-160,255-277`
- outputs: CORE-category events land in `core-events.log` when enabled; ROUTINE file output unchanged
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=FileLogSinkModuleTest,AsyncFileLogSinkModuleTest,FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest` green + new tests: CORE-category WARNING event writes `core-events.log` with `FILE_LOGGING_WARNING_OUT_PUT=false`; disabled core-event file output drops file write but event still created; filename validation rejects path separators
- size: one sink pair

### Step CORE-3 — Management-event payload + emitter migration (registry + module manager + lifecycle)
- id: CORE-3
- stage: implementation
- title: CoreOperationEvent/Kind/Emitter + retag existing management emitters to category CORE
- goal: new `CoreOperationKind`/`CoreOperationEvent`/`CoreOperationEventEmitter`; `RegistryOperationEventEmitter` emits `category=CORE`; `RegistryOperationKind` += `PROTECTION_MODE_SELECTED`, `ROOT_MUTATION_DENIED`; retag `ModuleManagerModule` facade denials, `ModuleManager` state setters, `RegistryBootstrapModule`/`CoreStarterModule` management results, `ShutdownControllerModule` step failures; Planner B token emitter retag if it exists (ASSUMPTION-B6).
- depends_on: [CORE-1, RGP-2 (for PROTECTION_MODE_SELECTED emission site), PLANNER-B token emitter if present (external, soft — retag only if file exists)]
- touches: `tools/debugging/{CoreOperationKind,CoreOperationEvent,CoreOperationEventEmitter}.java` (new), `registry/{RegistryOperationEventEmitter,RegistryOperationKind}.java`, `core/{ModuleManagerModule,ModuleManager,RegistryBootstrapModule,CoreStarterModule}.java`, `lifecycle/ShutdownControllerModule.java`, Planner B token emitter file (conditional)
- inputs: §3 D7 migration list; emitter precedent `RegistryOperationEventEmitter.java:51-85`
- outputs: every registry op, root-protection/mode change, module-registry management op, lifecycle management-state change emits exactly one CORE-category `LogEvent` with preserved severity; no duplicate lines (all returned results stay `*WithoutOutput`)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=RegistryOperationEventTest,RegistryModuleTest,RegistryManagerModuleTest,RegistryBootstrapModuleTest,ProcessingResultEventPipelineTest` green + new `CoreOperationEventTest`/`CoreOutputClassificationTest`: interceptor captures category CORE on a registry mutation; routed file line lands in `core-events.log`; message text byte-identical to pre-change for ROUTINE events (regression)
  - grep-audit: no `ProcessingResult.success/error` remains on the migrated management call sites without category (inspection criterion)
- size: one emitter trio + mechanical retag across ~6 files — split retag into CORE-3a (registry emitter + kinds) and CORE-3b (module manager/lifecycle) if the diff exceeds one session

### Step CORE-4 — Docs + guarantees registry
- id: CORE-4
- stage: docs
- title: Document root protection modes, token requirements, CORE category, new env vars
- goal: update `docs/core/universal-registry.md` (root protection section, mode machine, token requirement), `docs/reference/conventions/result-statuses.md` (category-vs-severity note), `docs/operations/known-issues.md` (remove/adjust "capability-by-obscurity" limitation if resolved, keep `getRegistryStore`/`clearForTests` notes), `docs/testing/guarantees-registry.md` rows for new guarantees, env var tables; `Last verified` footers bumped.
- depends_on: [RGP-3, RGP-4a, CORE-3] (docs describe landed behavior; RGP-4b token internals documented by Planner B's docs step)
- touches: docs files above (+ `docs/core/README.md` index if a new page is added)
- inputs: §2-§4 of this section; `docs/README.md` conventions; `tools/docs/check-docs.sh` rules (blocking CI: markdownlint, links, mermaid, freshness footer)
- outputs: updated evergreen docs
- acceptance: `bash tools/docs/check-docs.sh` green
- size: one docs concern

---

## 7. Test matrix (audit §4.6 mapping)

| audit requirement | covered by step | test |
|---|---|---|
| §4.4 every root mutation requires valid token, both modes | RGP-4a + RGP-4b | `RegistryProtectionTest` (updated), `RootProtectionTokenTest` |
| §4.4 atomic validate+mutate, no partial structure | RGP-4a/4b | failed-batch rollback tests (existing `:200-213` pattern) + token-validation-failure leaves state untouched |
| §4.4 no bypass via alternative public methods | RGP-4a | UNLOCKED-persistence rejection test; `applySeedBatch`/`requestUnlock(token)` non-authorizing test |
| §4.3.7 revocation prevents subsequent authorizations | RGP-4b | revoke-then-mutate rejected; concurrent linearization (concurrency tag) |
| §4.3.4/4.3.5 one-time mode selection, atomic, readable, no re-selection | RGP-2/RGP-3 | latch matrix test; different-mode rejection; post-COMPLETED rejection; idempotent same-mode retry after failed completeBootstrap |
| §4.3.6 RegistryBootstrap supplies config + consistent completion | RGP-1/RGP-3 | env-driven mode selection test; invalid env fails bootstrap before phase flip |
| §4.4 thread-safe | existing + RGP-4b | `RegistryConcurrencyTest`, jcstress |
| §4.5 CORE classification of all listed event classes | CORE-1/2/3 | `CoreOutputClassificationTest` per emitter; category assertions via test interceptor |
| §4.5 separate config not mixed with WARNING_OUTPUT | CORE-1/2 | CORE event with `WARNING_OUT_PUT=false` still created+routed to core channel |
| §4.5 created regardless of display config | CORE-1 | all-toggles-off: interceptor still sees event; event object emitted |
| §4.5 no duplication | CORE-3 | one pipeline event per outcome (existing emitter invariant, regression-asserted) |
| §4.5 sink failure must not break ops | existing | sink-throw tests (`LogEventRouterModuleTest`, emitter catch) stay green |
| §4.5 secrets never in output | CORE-3 + review | payload contains no entry objects/secret values; `dataOutput=false` |

---

## 8. Open questions / risks

1. **Audit §4.3.4–§4.3.5 exact wording unavailable** — STRICT-vs-DYNAMIC semantics (esp. whether DYNAMIC issuance requires an existing valid token or additional policy, and the default `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`) are planner assumptions; confirm against the audit source at the planning gate.
2. **`RegistryUnlockToken` disposition** — clean removal vs. deprecated shim depends on Planner B's token migration and `japicmp-baseline.sh` tolerance (2.0 breaks allowed per owner decision, but the baseline gate may need a bump — check `core/japicmp-baseline.sh` during RGP-4b).
3. **`clearForTests`/`getRegistryStore` escapes** — test-only bypasses of root protection remain; recorded as accepted limitation consistent with `docs/operations/known-issues.md` precedent. Confirm audit accepts test-scoped escapes.
4. **CORE category vs `LogStatus.CORE` dual use** — a `BOOTSTRAP_COMPLETE` event carries both; docs must explain orthogonality (CORE-4).
5. **Planner B contract names** — all `ASSUMPTION-B#` items must be reconciled with `sections/02-security-token-infra.md` when it lands; RGP-4b and parts of CORE-3 are soft-blocked on it.
6. **`getProtectionMode()` on `LxRegistryManagerInt`** — adds a method to a shipped 2.0-beta contract; acceptable under 2.0 but confirm Planner B is fine reading mode through the manager interface vs. a ModuleManager facade helper.
