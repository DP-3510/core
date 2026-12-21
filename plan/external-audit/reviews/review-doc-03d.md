# Review — doc-03d (module dependency graphs)

**Verdict: CHANGES-NEEDED** (two minor defects; the page itself is accurate and well-anchored)

Reviewer: independent subagent. Scope: `docs/core/module-dependency-graphs.md` (new, 510 lines),
index/cross-link edits, `docs/architecture/` side-fixes, `plan/external-audit` STATUS +
`research/feature-doc-matrix.md` edits. Branch `dev`, all changes uncommitted (docs tree is
untracked `??` — consistent with the program's no-commit rule).

## What was verified

### 1. Edge claims spot-checked against source (~15 anchors, all real)

| Doc claim | Source check | Result |
|---|---|---|
| `CoreBootstrapModule.start()` → `CoreStarterModule.processing()`, `initTerminal` gated by `startTerminal` | `core/CoreBootstrapModule.java:27-49`, terminal block :35-42 | OK |
| `CoreStarterModule.processing` 4-phase order, `CORE_AUTO_START` early-return + `completeBootstrap()` | `core/CoreStarterModule.java:73-290`; gate/early return :154-164; perf assembly call ~:252-257 | OK |
| `initTerminalProgressController` / `initNetworkClient` / `initAppActivity` / `initPerformanceMonitor` fixed-root or typed lazy installs | `core/ModuleManager.java:447-463, 551-566, 581-595, 616-633` — all confirmed, fixed-root via `storeFixedRootModule` where claimed | OK |
| `initExecutionManager` order pool→scheduler→cycle→resolver→metrics→token→manager, ctor(workerPool, scheduler, cycleController, resolver) | `core/ModuleManager.java:861-902` — exact match; null-check error :879-882 | OK |
| `ExecutionManagerModule` 4-arg ctor, per-run `LifecycleControllerModule` (:341,:424), `ExecutionTaskProcessorAdapter` (:445), `activeRuns` CHM deliberately not a registry, `core-execution-workload-registry` `RegistryModule` (:128), runtime lookups (:1368,:1397,:1380-1384,:1461,:1493,:1523) | `execution/ExecutionManagerModule.java` — all line anchors confirmed | OK |
| SPI lists are ctor-injected lists, not registry slots (2 `ExecutionStrategyInt`, 2 `TaskSchedulerInt`, 4 `LxDataStrategyInt`) | `core/ModuleManager.java:792-798, 821-825` — confirmed | OK |
| `assemblePerfModuleWithResult` 5 typed upserts + coordinator, upsert-by-type re-run stops previous `LxPerfModuleInt` | `builders/ModuleBuilderControllerModule.java:133-193` (upsert :178-186 region, `existingPerfModule.stop()` confirmed) | OK |
| `BASIC_MODULE_KEYS` x6 / `ADDITIONAL_MODULE_KEYS` x3 split | `ModuleBuilderControllerModule.java:52-65` | OK |
| Perf engines resolve siblings live; `PerfCoordinatorModule.fetchEngine` order + reverse `stop()` | `modules/perf/PerfCoordinatorModule.java:74-98, 101-165, 173`; sibling lookups `MemoryManagerModule.java:305`, `GcControllerModule.java:416`, `PerfMetricsRegistryModule.java:765,805,825`, `AdaptivePolicyEngineModule.java:230,269,297` | OK |
| Secrets pipeline: env loader reads `LxSecretStoreInt`+`NetworkModule`+`VaultModule`; remote loader CUSTOM→DEFAULT→TEE fallback w/ `*_FALLBACK_ENABLED` + SECURITY log | `loaders/env/secrets/*.java:30-32,50-53,74`; `loaders/remote/secrets/NetworkSecretsLoaderModule.java:22-72` | OK |
| `VaultServerAdapterModule` reads `VaultModule`+`ObjectMapper`, `secretManager.get`, per-client `new NetworkRequestSenderModule(client)`; fixed-root sender is no-arg resolving `getPreferredHttpClient()` CUSTOM→DEFAULT→TEE | `tools/adapters/VaultServerAdapterModule.java:32-33,59-60,74`; `tools/network/NetworkRequestSenderModule.java:69-76,115-122`; `core/ModuleManager.java:426-436` | OK |
| `SecretManagerModule` seeded as `LxSecretStoreInt` (:592), `HttpClientModules` holder (:605), `FIXED_ROOT_PAIRS` (:67-72) | `core/ModuleManagerModule.java` — confirmed | OK |
| Terminal internals (`TerminalCommandControllerModule` ctor arg, `CommandSetterModule` → `core-terminal-command-registry`, lazy `ConsoleControllerModule`, input streams, scanner loop); commands re-entering wiring (`$ build-modules`, `$ rebuild-tools`, `$ load-network-secrets`, `$ terminate`, `$ perf-stats`) | `terminal/TerminalModule.java:55-73,137-187,250-266`; command files confirmed (`BuildModulesCommand.java:20-25`, `RebuildToolsCommand.java:16-17`, `LoadNetworkSecretsCommand.java:15-16`, `TerminateCommand.java:11`, `PerfStatsCommand.java:45-46`) | OK |
| Consumer boundary: `ProcessingControllerModule(LxProcessingInt)` ctor-injected by consumer; `SslSetterModule implements WebServerFactoryCustomizer` (Spring SPI) | `processing/ProcessingControllerModule.java:15-20`; `setters/SslSetterModule.java:16` | OK |
| `registerConsumerRegistryStore` lazy registration (:111-132) | `core/ModuleManager.java:111-132` | OK |

No fabricated or stale edges found in the edge-verification table.

### 2. Taxonomy + duplication

- 5 edge kinds (composition / registry store / fixed root / lazy init / runtime lookup) are
  defined in a table at lines 16-22 with mechanism + source anchors, and applied consistently
  in the ~30-row verification table (lines 417-450). Consistent.
- `docs/core/universal-registry.md` has 4 mermaid diagrams (architecture overview, registry
  state machine, logging pipeline, module migration map) — different scope; no duplication.
  The new page explicitly defers store/phase semantics to module-registry.md +
  universal-registry.md rather than re-documenting them. Good boundary discipline.

### 3. Mermaid

- 6 ```mermaid blocks; `check-mermaid.mjs` renders all 20 blocks repo-wide OK (ran
  `bash tools/docs/check-docs.sh` — full suite green: markdownlint 0/253, links OK with the
  5 documented known-violations, mermaid OK).
- Complex graph 1 (bootstrap) eyeballed: subgraph syntax, `<br/>` labels, `-.->` dotted edge,
  and chained edges (`CS --> DLC --> ESEC`) are all valid mermaid.

### 4. Index / cross-links / side-fixes

- `docs/core/README.md:29` index row added; `docs/core/module-registry.md:163` cross-link
  added — both resolve (check-links green).
- `docs/architecture/README.md`: unlabeled fence now ```` ```text ```` (line 15); all
  `module-orientation.md` references are same-dir relative (lines 45, 199, 305) and the
  target file exists. `docs/architecture/module-orientation.md` links back to the frozen
  `../2.0.0/` snapshot correctly. Side-fix state is sane; the parallel agent's files are
  still present and unmodified underneath.

## Defects requiring changes

### D1 — feature-doc-matrix coverage summary is stale (inconsistent with its own row edit)

`plan/external-audit/research/feature-doc-matrix.md`:
- Row 116 (dep-graphs deliverable) correctly flipped `gap` → `documented`.
- But the **Coverage summary** table (lines ~135-137) still reads `documented 54 / partial 8 /
  gap 4`. Actual row-status count is now **55 documented / 8 partial / 3 gap** (verified by
  counting all 66 status cells). The dep-graphs row moved gap→documented without updating the
  totals. Fix: update summary to 55/8/3 (note: rows 117-118 still reflect doc-04b's deferred
  state — that belongs to doc-04b's own matrix update, not this step, but the totals must at
  least be internally consistent with the rows as they stand).

### D2 — Diagram 2 (ModuleManager lazy-init) contains two non-edges presented as dependencies

`docs/core/module-dependency-graphs.md` lines 158-160:

```
EWP --> ESS
ESS --> ECC
ECC --> EPR
```

- `EWP --> ESS` is real: `initExecutionScheduler()` calls `getExecutionWorkerPool()`
  (`ModuleManager.java:781`).
- `ESS --> ECC` and `ECC --> EPR` are **not** wiring edges: `initCycleController()`
  (`ModuleManager.java:815-840`) builds 4 no-arg data strategies and never touches the
  scheduler; `initExecutionResolver()` (:842-859) has no dependency on the cycle controller.
  These edges only reflect the *sequencing* inside `initExecutionManager` (:867-872), which the
  prose directly below the diagram already states correctly ("its dependency order is pool →
  scheduler → cycle controller → resolver → metrics → cancellation token → manager"). On a page
  whose entire purpose is dependency edges "verified against source," two ordering artifacts
  drawn as edges are misleading. Suggested fix: drop `ESS --> ECC` and `ECC --> EPR`, or
  relabel them (e.g. a note/dashed edge annotated "initExecutionManager order only").

## Minor observations (non-blocking)

- Diagram 4 node `RSEC` compresses `loadRemoteSecrets()`'s two sequential loader calls
  (`VaultSecretsEnvLoaderModule` then `NetworkSecretsLoaderModule`,
  `loaders/DataLoadControllerModule.java:55-70`) into one node labeled "A -> B". Acceptable,
  but a reader could misread it as VaultSecretsEnvLoaderModule invoking the remote loader —
  it does not; both are called by the controller. One clarifying word would help.
- Doc footer `Last verified: 2.0.0-beta-01-SNAPSHOT — 2026-12-17` is consistent with sibling
  pages.
- No `src/` changes, no commits — confirmed (`git status` shows only docs/plan/tools churn
  from the wider program; this step's files are all under `docs/` + `plan/`).

## Commands run

- `bash tools/docs/check-docs.sh` → green (markdownlint 0/253, links OK/5 known violations,
  mermaid 20 blocks OK).
- Source spot-checks via `sed`/`grep` across ~20 files listed above.
