# Review — doc-04b (mermaid diagram suite + architecture/ evergreen copy)

**Verdict: CHANGES-NEEDED** (one factual error in `docs/core/secrets-management.md`; one stale audit-count block worth fixing or explicitly deferring in `docs/architecture/module-orientation.md`)

Reviewer: independent subagent. Scope: `docs/architecture/{README.md,module-orientation.md}` (new), diagram additions in `docs/core/{bootstrap-and-lifecycle,network-request-sender,http-clients,secrets-management}.md`, cross-links, `tools/docs/check-links.py`, MIGRATION_MAP copy semantics.

## Verification results

### `docs/architecture/README.md` — 4 mermaid blocks, all edges spot-checked against source

- **Bootstrap flowchart (L98–132)** — verified node-by-node against
  `core/CoreStarterModule.java#processing` (L73–290): order is exact —
  `validateSeededModules` → `initTerminalProgressController` +
  `CoreBootstrapProgressModule.start` → `setEnvironment` →
  `RegistryBootstrapModule.processing` (L95–96) → `buildBasicModules` →
  `buildBasicToolsWithResult` → `initAppActivity` +
  `FileLoggingControllerModule.start` → `BASIC_STARTED` +
  `<=== L0 CORE STARTED ===>` → `CORE_AUTO_START` gate →
  `buildAdditionalModules` → SSL guard (L180–187: `SSL_ENABLED` requires
  `LxSecretStoreInt`) → `loadEnvSecrets` → `buildDefaultHttpClient` +
  `buildTrustEveryOneHttpClient` (L199–215) → early CUSTOM attempt gated on
  `BUILD_CUSTOM_HTTP_CLIENT && SSL_ENABLED && TRUST_STORE_PWD (+ KEY_STORE_PWD
  when mTLS_ENABLED)` (L222–232) → `loadRemoteSecrets` →
  `buildHttpClientsWithResult` + `initNetworkClient` →
  `assemblePerfModuleWithResult` → `completeBootstrap` (L275) → `STARTED` +
  `<=== L0 CORE LAYER LOGS ENDS HERE ===>`. Both `completeBootstrap` exit paths
  present (early `!coreAutoStart` branch L157–164 and pre-STARTED L275).
  Post-UR window accurately described in prose (L90–96) and matches
  `RegistryBootstrapModule` semantics (open = manager create + module-registry
  stores; close = root `requestLock` then phase flip, L113–132).
- **Execution engine flowchart (L312–335)** — verified against
  `ExecutionManagerModule.runWorkload` (L320–539),
  `ExecutionSchedulerModule.scheduleWorkload` (L128+),
  `ExecutionWorkerPoolModule.runSubmittedTask` (L422+): advisory ceiling
  fast-path (L330–332, `<=0` unlimited), lifecycle REGISTERED→READY→RUNNING
  (L342–343), `tryReserveInFlightSlot` CAS (L503, L1097+),
  `discardUnadmittedRun` "exactly one FAILED onWorkloadFinished" (L1172+, comment
  L500–502), `RunAggregationListener` → `activeRuns.put` + owner token (L510–515)
  before the build-error/empty-run branches (L519–529), `failAllTaskRuns`,
  `completeEmptyRun`, `SEQUENTIAL_SINGLE` vs `ExecutionStrategyInt.executeWorkload`
  split (`ExecutionSchedulerModule` L150, L406), `acquirePermit` Semaphore
  tighten-only. No fabricated edges found.
- **`ExecutionLifecycleState` stateDiagram-v2 (L341–358)** — exact match to
  `execution/LifecycleControllerModule.java` `ALLOWED_TRANSITIONS` (L28–39):
  REGISTERED→{READY,FAILED}, READY→{RUNNING,FAILED}, RUNNING→{COMPLETED,FAILED,
  STOP_REQUESTED}, STOP_REQUESTED→{STOPPING,FAILED}, STOPPING→{STOPPED,FAILED};
  STOPPED/COMPLETED/FAILED have empty exit sets — diagram shows terminal states
  with no outgoing edges. Enum has exactly the 8 depicted states.
- **Perf-plane assembly flowchart (L372–384)** — verified against
  `ModuleBuilderControllerModule.assemblePerfModuleWithResult` (L133–193): five
  typed engines (`LxPerformanceConstraintsInt`, `LxPerfMetricsInt`,
  `LxMemoryManagementInt`, `LxGcMonitoringInt`, `LxAdaptivePolicyInt`) upserted
  via add-or-replace, `PerfCoordinatorModule` registered as `LxPerfModuleInt`,
  then `perfCoordinator.start()`. Gating defaults in node labels
  (`PERF_WORKLOAD_METRICS_ENABLED` default ON, `PERF_GC_MONITOR_ENABLED`,
  `PERF_ADAPTIVE_ENABLED` default OFF) match source comments L141–172.

### `docs/architecture/module-orientation.md`

- **Universal registry role-catalog section (L76–87)** — accurate:
  `LxRegistryInt`/`LxRegistryManagerInt`/`LxRegistryEntryInt` contracts verified
  in `interfaces/registry/`; implementors `RegistryModule`,
  `RegistryManagerModule`, `RegistryEntryModule` confirmed via `implements`
  clauses; `RegistryLockState`/`RegistryEntryState`/`RegistryBootstrapPhase`
  enums confirmed in the same package.
- Fixed-root table now lists 5 roots incl. `registry-manager` keyed-only —
  consistent with `ModuleManagerModule.REGISTRY_MANAGER_KEY` and
  `RegistryBootstrapModule` (keyed store via `storeFixedRootModule`, no typed
  fixed-root).
- **Issue (secondary):** the "Orientation audit (2.0.0-beta-01)" sweep numbers
  are stale vs current `core/src/main`: claims 305 public types / 91 interfaces
  / 78 in `interfaces/`; actual counts are ~332 public top-level types / 99
  public interfaces repo-wide / 85 in `interfaces/` (UR wave + later additions
  not recounted). The section is dated "Last verified … 2026-12-16" and was
  inherited from the snapshot, but the evergreen page now mixes post-audit UR
  content with pre-audit counts. Either recount/update or annotate that the
  sweep predates the ur wave.

### `docs/core/` diagram additions

- **bootstrap-and-lifecycle.md** — `CoreLifecycleState` diagram matches the
  enum (`NOT_STARTED, BASIC_STARTED, STARTED, FAILED, SHUTTING_DOWN,
  TERMINATED`) and the de-facto write paths (`CoreStarterModule` +
  `ShutdownControllerModule`); shutdown flowchart matches
  `executeShutdownSequence` step order exactly (drain → perf monitor stop →
  perf module stop → file logging stop → `SHUTDOWN_HANDLER` → TERMINATED,
  L122–195) including per-step failure isolation.
- **network-request-sender.md** — verified: retry-policy precedence
  constructor → `CLIENTS_MODULE` env → historical defaults
  (`resolveRetryPolicy` L176–190); `getPreferredHttpClient` CUSTOM→DEFAULT→
  TRUST_EVERY_ONE→null (`ModuleManager` L426–436); stream-body buffering with
  stall guard ("no bytes received within timeout"), `maxBodyBytes` cap,
  aggregate budget (`HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`), `BODY_READ`
  stage classification, `attempt N/max`, `toFinalResult` consolidation — all
  present in `NetworkRequestSenderModule`/`HttpResponseBodyReaderModule`.
- **http-clients.md** — build order (DEFAULT → TRUST_EVERY_ONE → early CUSTOM →
  `loadRemoteSecrets` → `buildHttpClientsWithResult` → `initNetworkClient`)
  matches `CoreStarterModule` L199–252; selection flowchart matches
  `getPreferredHttpClient` exactly.
- **secrets-management.md — ISSUE (blocking):** body text L56 states the env
  loader is "Skipped when `NETWORK_MODULE` is missing or `SSL_ENABLED` is
  false." Source `NetworkSecretsEnvLoaderModule.tryToLoad` L34–36 returns
  `ProcessingResult.error(... "NETWORK_MODULE module has not been built yet.")`
  when `networkModule == null` — an ERROR that fails bootstrap (via
  `loadEnvSecrets` → `CoreStarterModule` L193–197), **not** a skip. Only
  `SSL_ENABLED=false` (L38–40) and `VAULT_USE=true` (L76–77, checked first in
  `execute()`) are success-skips. The new diagram (L160–177) also omits the
  `NETWORK_MODULE`-absent → ERROR edge (its "otherwise" branch implies the
  store path is always reached). Practically near-unreachable (a failed
  network-module build fails bootstrap earlier), but the doc asserts wrong
  behavior on a page this step touched — fix L56 and optionally add the edge.
  All other secrets-diagram claims verified: `VAULT_USE`+`SSL_ENABLED` gates on
  both env loaders, coordinate keys `NTW_VAULT_SECRET_PATH/TOKEN`,
  `/data/data` node validation, coordinate-key removal, CUSTOM→DEFAULT→
  TRUST_EVERY_ONE fallback with `*_FALLBACK_ENABLED` gates and SECURITY log.

### Tooling / structure

- `bash tools/docs/check-docs.sh` — **green**: markdownlint 0 issues / 253
  files, link check OK (5 known planned-dir violations excluded), mermaid OK
  (20 blocks).
- `PLANNED_TARGETS` in `tools/docs/check-links.py` correctly reduced to the 4
  still-planned dirs (`docs/guides|operations|testing|development`);
  `docs/architecture` exists and all links resolve.
- Copy semantics: `docs/architecture/*` is a superset copy of
  `docs/2.0.0/architecture/*` (banner + link fixes + UR content + diagrams);
  `docs/2.0.0/` originals retained. Note: `docs/2.0.0/architecture/
  module-orientation.md` itself was patched (fixed-root 4→5 + `registry-manager`
  row) — a factual correction consistent with earlier steps' edits to the
  snapshot, but technically deviates from MIGRATION_MAP's "untouched frozen
  snapshot" wording; acceptable, flagged for awareness.
- Cross-links present in `docs/README.md` (L18) and `docs/core/README.md` (L17).

## Required changes

1. `docs/core/secrets-management.md` L56: correct "Skipped when `NETWORK_MODULE`
   is missing" → `NETWORK_MODULE` absent is an `ERROR` (bootstrap fails) unless
   `VAULT_USE=true` short-circuits first; add the edge to the diagram's skip
   decision if desired.
2. (Recommended, may defer with note) Refresh or date-stamp the orientation-audit
   sweep counts in `docs/architecture/module-orientation.md` — current source
   has ~332 public types / 99 interfaces vs the documented 305 / 91.
