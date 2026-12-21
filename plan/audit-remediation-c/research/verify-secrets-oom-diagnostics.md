# Verify: secrets lifecycle, OOM latch/machinery, diagnostics sanitization (audit-remediation-c)

## 1. Mandate and scope

Verify audit findings F29, F44, F45, F46, F47 plus Part-I items F4/F9, F16, F25, F24 against actual code in `DP-3510/core` (`core/src/main/java/io/github/dp3510/core/...`).

## 2. Per-finding verdicts

### F29 — Token handle retains own secret copy after revoke/expire: CONFIRMED

- `TokenModule` holds own `TokenSecretModule` built from defensive copy of record secret at issuance (`TokenModule.java:32,59`; issued `TokenManagerModule.java:834-848` via `record.copySecret()`).
- Manager keeps NO registry of issued handles. Handle `clearSecret()` invoked only on single-use consume: `TokenManagerModule.java:1157-1158`.
- Revocation/expiry wipe ONLY stored record's master array: revokeTokenLocked :907-908, revokeTokensForTargetLocked :945-946, lazy expiry getTokenState :504-505, commitValidation :1097-1098, sweepExpiredLocked :1184-1185, failed-issuance compensation :826,:861.
- After those, held `LxTokenInt` handle retains live char[] copy until GC. Bounded impact: validation fails on state before secret compare (commitValidation :1088-1091) — stale secret cannot authorize. Memory-residue / wipe-after-use invariant violation, not auth bypass.
- `TokenModule.java:122-125` comment claims handle copy wiped "on revoke/expire/consume" — only consume does it; comment overstates.
- `TokenSecretModule` itself sound: defensive copy ctor :44, useSecret copies under monitor + zeroes finally :70-86, clear() terminal+idempotent :94-109, constant-time compare :143-167, no String.
- BC impact: wiping handles needs weak-ref handle set in TokenManagerModule (new internal state, no public API change). Alternative: fix comment + document residual window — disposition decision (audit rates P1).
- Fix sketch: `private final Set<WeakReference<TokenModule>> ISSUED_HANDLES` in TokenManagerModule populated in issueTokenLocked; `wipeIssuedHandleSecretsLocked(tokenId)` called from every transition site (inside TOKEN_LOCK); purge cleared refs during sweepExpiredLocked.

### F44 — setOutOfMemoryDetected(boolean) bidirectional: CONFIRMED

- `ModuleManager.java:173-177` public setter writes volatile flag directly; any code can reset to false. Comment :160-164 says "Not a latch — no reset path in production" — intent unenforced.
- Production callers: only RuntimeDegradedModeModule.java:60 (sets true) and ModuleManager.resetForTests() (:157, sets false — same class).
- Test callers rely on setOutOfMemoryDetected(false): RuntimeDegradedModeModuleTest:49,55; RuntimeDegradedModeIntegrationTest:98,104,271,281; PerfMetricsSeriesChurnTest:35,44; ExecutionWorkerPoolErrorPathTest:64,71; ExecutionOutOfMemoryHandlingTest:47,52,90,111 (16 sites).
- BC impact: signature public API. Mark-only semantics (`if (!v) return; FLAG=true;`) preserves signature but breaks listed tests → migrate to resetForTests(). Not a signature BC break.
- Fix sketch: mark-only setter; resetForTests() writes field directly; update 16 test call sites.

### F45 — setCoreLifecycleStatus no transition validation: CONFIRMED

- `ModuleManager.java:330-347` unconditionally storeModule(CoreLifecycleStatus...) — no previous-state read/guard. FAILED triggers extra CORE event only.
- CoreLifecycleState enum (lifecycle/CoreLifecycleState.java:6-13): NOT_STARTED, BASIC_STARTED, STARTED, FAILED, SHUTTING_DOWN, TERMINATED — STARTED-after-TERMINATED etc. all settable.
- Legit writers: CoreStarterModule (16 sites), ShutdownControllerModule.markLifecycleStatus (:202-217). Tests restore arbitrary states via same setter (ShutdownControllerModuleTest:52, TerminateCommandTest:49, ShutdownUnderLoadTest:114, CoreStarterModuleProgressTest:106) — tests DEPEND on backward transitions.
- BC impact: signature unchanged if validation logs-and-ignores illegal transitions (ProcessingResult.error inside, void kept). Test restores need test seam. Ordering rule needed; whether FAILED→STARTED (retry bootstrap) legitimate = user decision.
- Fix sketch: private `isTransitionPermitted(from,to)` validator; on rejection ProcessingResult.error(LogStatus.ERROR, "Cannot transition...") and return.

### F46 — "Full OOM protection": PARTIALLY-CONFIRMED

Existing:
- RuntimeDegradedModeModule — first-OOM latch + one bounded emergency report (:52-95), preallocated FALLBACK_RESULT (:34-35), constant fallback System.err (:31-32,88), test seam emergencyReporter (:39). Self-described "deliberately NOT a full degraded mode" (:24-27); memory reserve/admission freeze/per-module shed = deferred "B-OOM initiative".
- ModuleManager.OUT_OF_MEMORY_DETECTED volatile flag (:160-177).
- Shed guards read flag on hot paths: PerfMetricsFacade (14 sites), ExecutionTaskLogSupport:65,103,149,166, ExecutionManagerModule:1635,1667, progress-session creation.
- OOM catch sites: ExecutionTaskProcessorAdapter:114,143,182,209,225; ExecutionWorkerPoolModule:379,472,477,490,494,504,505.
- MemoryPressureMachine NORMAL→WARNING→CRITICAL hysteresis (:11-29); MemoryPressureState 3 states only; MemoryManagerModule sampler daemon + PRESSURE cleanup; AdaptivePolicyEngine/GcController/PerformanceConstraints/PerfCoordinator assembled in ModuleBuilderControllerModule:135-191.
- Shutdown machinery independent (ShutdownControllerModule, drain budgets).

Missing:
- No memory reserve; no OOM state machine (DEGRADED/EMERGENCY_SHUTDOWN); no admission control (flag only skips observability :1635,1667); no per-module shed policy beyond hardcoded observability guards; no process-level (RSS/cgroup) monitoring (MXBeans only); no OOM→shutdown wiring.
- Realistic scoping: flag→state-machine extension + admission gate + reserve release implementable in-module; process monitoring + shutdown guarantee = architectural user decisions.

### F47 — exception messages unsanitized in diagnostics: CONFIRMED

- ExceptionDiagnostics.build (:11-85) appends current.getMessage()/rootCause.getMessage() verbatim; normalizeMessage (:97-104) only replaces \n/\r — no redaction.
- Flow: ProcessingResult.error(...,Throwable) → parseStackTrace → ExceptionDiagnostics.build (ProcessingResult.java:270-272,211-216) → LogEvent (:307-311) → LogEventRouterModule.formatEvent appends stackTrace raw (:175-176) → console+file+additional sinks under OUTPUT_LOCK (:137-152).
- Existing redaction (Output.format/isSensitiveName name-heuristics + @Sensitive, tools/security/Sensitive.java) covers only data block (LogEventRouterModule:178-181) and object dumps; URI sanitization only in NetworkRequestSenderModule.
- Gap partially documented: docs/core/secrets-management.md:48, docs/operations/known-issues.md ~116-123 (known-issue note, not fix).
- BC impact: message-level redaction changes emitted log text only — no API change. Heuristic over-masking risk exists (documented limitation for Output).
- Fix sketch: scrubber applied in ExceptionDiagnostics.normalizeMessage — replace key=value/Authorization-like fragments and char[]-echoed secrets with <redacted>; quiet pure function leaf.

## 3. Part-I items

### F4/F9 — secret-store cleanup without authorization: CONFIRMED (as stated); design context

- SecretManagerModule implements LxSecretStoreInt: put :53, remove :157, clear :207, use/useAndClear :238,:270 — NO token/scope/auth check on any path. clear() wipes entire store callable by any in-process holder.
- Mutation ops mostly ProcessingResult; clear()/use()/useAndClear() void (interface-fixed) but failures logged via ProcessingResult.error.
- Wipe discipline correct: copy-on-put, zero-on-replace/remove under SECRET_LOCK (:78-93,168-181,211-227,280-298).
- getRegistryStore() (:49) exposes live store with documented DANGEROUS-USE contract (:43-48).
- Context: token-gating exists only for root registry; process-local consumer stores deliberately open. Whether LxSecretStoreInt needs auth = architectural/user decision (interface BC change).

### F16 — ignored ProcessingResult on state-changing calls: PARTIALLY-CONFIRMED

- ModuleBuilderControllerModule.java:183 existingPerfModule.stop() ignored (== F34).
- ModuleManagerModule.java:671 MODULE_STORE.replace ignored in storeFixedRootModule; :692 remove + :695 replace ignored in storeModule (void methods, silent-CHM heritage).
- TokenManagerModule.java:860 TOKEN_STORE.remove ignored in compensating cleanup.
- Most lifecycle/build callers DO check. Real but scattered, not systemic.

### F25 — one-time protection-mode selection: ALREADY-FIXED

- RootProtectionMode enum (interfaces/registry/RootProtectionMode.java): STRICT_PROTECTION/DYNAMIC_ACCESS.
- RegistryManagerModule.selectProtectionMode(...) latched; same-mode idempotent, different-mode and post-COMPLETED rejected (RootProtectionModeLatchTest; docs/testing/guarantees-registry.md:130).
- Driven once at RegistryBootstrapModule.completeBootstrap via resolveProtectionMode() (:234-247,455-466), env ROOT_PROTECTION_MODE → RootProtectionModuleBuilder.
- If F25 meant OOM protection-mode selector: does not exist (see F46).

### F24 — "completely remove the function": UNVERIFIABLE

- Finding names no function; no candidate identifiable. Needs original audit text.

## 4. Implementation implications

- F29: weak-ref handle tracking under TOKEN_LOCK; no public API change.
- F44/F45: small ModuleManager edits; test-call-site fallout (16 OOM reset sites, lifecycle restores) — migrate to resetForTests()/test seam; keep signatures for japicmp.
- F46: scoped initiative not a fix — tier it (state-machine+admission; reserve; process monitoring/shutdown = user decision).
- F47: single insertion point ExceptionDiagnostics.normalizeMessage or dedicated scrub module; log text only.
- DP-3510 discipline throughout: ProcessingResult where signature allows, LogStatus.SECURITY denials, char[] secrets, wipes inside existing locks, no SPI inside monitors, concurrency tests.

## 5. Contradictions / open questions

- TokenModule.java:122-125 comment claims wipe on revoke/expire — code doesn't (comment vs code).
- ModuleManager.java:163 "no reset path in production" while public setter permits reset — intent vs enforcement.
- F45: FAILED→STARTED (bootstrap retry) legitimate? Decide before locking transition rules.
- F46: reserve/admission/shutdown-guarantee are user-decision items.
- F24 unverifiable without audit text.
