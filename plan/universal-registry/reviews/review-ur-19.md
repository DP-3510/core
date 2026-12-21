# Review — ur-19 (universal-registry architecture docs + Mermaid)

- Reviewer: independent subagent
- Date: 2026-12-16
- Verdict: **CHANGES-NEEDED** — two factual errors in the registry state-machine deliverable (D2); everything else verified clean.
- Reviewed: `docs/core/universal-registry.md` (new, 315 lines), `plan/universal-registry/research/diagrams.md` (new), `docs/core/README.md` (index row), `docs/2.0.0/logging/README.md` (anchor fix), against `core/src/main/java/io/github/dp3510/core/**` and `docs/templates/subsystem-page.md`, `plan/universal-registry/sections/01-architecture-plan.md` ur-19 (~550-575), `docs/MIGRATION_MAP.md`.

## 1. Technical accuracy of the page

**Contracts — accurate.** The page lists 6 registry contracts (`LxRegistryInt`, `LxRegistryManagerInt`, `LxRegistryEntryInt`, `RegistryBootstrapPhase`, `RegistryEntryState`, `RegistryLockState`) and 5 logging pipeline contracts (`LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`, `LxLogRouterInt`, `LxLogSinkInt`). `interfaces/registry/` contains exactly those 3 interfaces + 3 enums; `interfaces/logging/` has 10 files but the other five (`LxLoggerInt`, `LxLogFileReaderInt`, `LxLogLineParserInt`, `LxLogAuditTargetResolverInt`, `LxLogAuditVisitorInt`) are file/audit utilities, not pipeline stages — the 5 listed are precisely the stages `LogEventPipelineModule` wires (generator/interceptor/processor/router/sink). Correct.

**Store inventory — accurate with one labeling caveat.** The table has 8 rows but only **7 actual `RegistryModule` stores**: `core-root` + `core-module-registry` + `core-builder-registry` + `core-module-factory-registry` + `core-terminal-command-registry` + `core-secret-registry` + `core-execution-workload-registry`. The 8th row, `registry-manager` (keyed fixed root), is **not a store** — it is a keyed-only fixed-root entry written into `core-module-registry`'s `MODULE_STORE` via the 2-arg `storeFixedRootModule(REGISTRY_MANAGER_KEY, registryManagerModule)` at `core/RegistryBootstrapModule.java:70`, with `REGISTRY_MANAGER_KEY = "registry-manager"` at `core/ModuleManagerModule.java:47` and membership in `FIXED_ROOT_KEYS` at `:57`. The row is explicitly labeled "(keyed fixed root)" and "composition-root only", so it is not deceptive, but the section header "Registry store inventory" loosely includes a non-store row. Non-blocking; consider "store and fixed-root inventory" or a footnote.

**Behavior notes — one error (see §2).** The rest verified: one-`ProcessingResult`-per-mutation + `RegistryOperationEventEmitter` structured events without payload (`registry/RegistryOperationEventEmitter.java:51` `emit` confirmed); LOCKED-mutation WARNING rejection (`RegistryModule.java:954` guard confirmed); DeferredResult/T-0002 pattern (confirmed in `applyUnlockedBatch` comment ~:763-776); tombstones + `clearForTests` (`:730`, `:633-635`); `getRegistryStore()` dangerous-use accessors exist on all six named modules (`ModuleManagerModule.java:94`, `BuilderRegistry.java:45`, `ModuleFactoryRegistry` store, `TerminalModule`, `SecretManagerModule.java:49`, `ExecutionManagerModule.java:150`); manager gates (`RegistryManagerModule.java:286-293` root-register gate, `:325-330` `lockIfUnlocked` consume — both confirmed verbatim); pipeline drop semantics (`LogEventPipelineModule.java:109-135` — interceptor drop WARNING, processor suppress, router report — confirmed).

## 2. Mermaid diagrams vs source — FINDINGS

Spot-checked ~20 anchors across all 4 diagrams; all line anchors resolve to the claimed constructs. **Two claim errors in D2 (state machine):**

### ERROR 1 (blocking) — false `mutateUnlocked`-on-LOCKED edge

`docs/core/universal-registry.md:211`:

```
LOCKED --> LOCKED : mutateUnlocked rejected — WARNING, no transition
```

This is **false**. `mutateUnlocked(token, batch)` (`registry/RegistryModule.java:237-258`) has **no LOCK_STATE pre-check**; `applyUnlockedBatch` (`:792-809`) does `if (this.LOCK_STATE == RegistryLockState.LOCKED) this.LOCK_STATE = RegistryLockState.UNLOCKED;` — it **force-unlocks a LOCKED registry**, applies the batch, and restores `priorState` (`:830`, `:864`). That is the entire purpose of the atomic window: it is exactly how `storeFixedRootModule` writes into stores and how the root is mutated post-bootstrap. The only rejection paths are a missing/foreign-bound token (`:783-789`) or an empty batch (`:241-242`) — never "registry is LOCKED". The correct diagram has the same self-loop on LOCKED as on UNLOCKED: `LOCKED --> LOCKED : mutateUnlocked(token, batch) — atomic window, prior LOCKED state restored`. (The `research/diagrams.md` D2 catalog itself is accurate — it describes snapshot/restore at `:793,:808-830,:864` and never claims rejection — so only the mermaid edge in the shipped page is wrong.)

### ERROR 2 (minor, blocking-adjacent) — idempotent-transition LogStatus

`docs/core/universal-registry.md:112`:

> Transitions are idempotent: `requestLock()` on a LOCKED registry and `requestUnlock()` on an UNLOCKED one succeed with `WARNING`.

`applyLockTransition` (`registry/RegistryModule.java:750-758`) computes `LogStatus transitionStatus = this.ROOT ? LogStatus.WARNING : LogStatus.INFO;` and the same-state short-circuit returns that status. So the idempotent no-op succeeds with **WARNING only on the root registry; INFO on every non-root store** (which is most of them). Fix: "succeed with `WARNING` on the root registry / `INFO` otherwise" or similar.

### Anchors verified correct (non-exhaustive)

- `CoreStarterModule.java:95-96` (bootstrap create+processing), `:160`, `:275` (both `completeBootstrap()` exits) — exact.
- `RegistryBootstrapModule.java:38` (class), `:42` (`ROOT_REGISTRY_ID = "core-root"`), `:113` (`completeBootstrap`, requestLock-before-phase-flip at ~`:121-125`), `:144` (`issueRootUnlockToken`), `:167` (`registerModuleRegistryStores`), `:70` (keyed-only `storeFixedRootModule` for `REGISTRY_MANAGER_KEY`) — all exact.
- `RegistryModule.java:72` (ctor delegates `UNLOCKED`), `:84` (null→UNLOCKED), `:167-178` (root no-arg `requestUnlock` WARNING-rejected), `:191-204` (token overload), `:212` (`requestLock`), `:237` (`mutateUnlocked`), `:264-270` (`lockIfUnlocked`), `:954` (LOCKED-mutation guard), `:750-758` (transition status), `:792-864` (batch snapshot/restore) — all exact.
- `RegistryManagerModule.java:42` (`BOOTSTRAP_PHASE = IN_PROGRESS`), `:189-200` (one-shot COMPLETED flip, repeat WARNING), `:252` (`createWithRootRegistry`), `:262` (root self-registration inside factory), `:286-293`, `:325-330` — exact.
- `ModuleManager.java:94` (`getRegistryManager`), `:111-131` (`registerConsumerRegistryStore` no-op/idempotent semantics) — exact.
- Store ids/owners: `ModuleManagerModule.java:47,49,80`; `BuilderRegistry.java:27,34,45`; `ModuleFactoryRegistry.java:27,34`; `TerminalModule.java:32,63` + call sites `:137,162,187`; `SecretManagerModule.java:28,32,36,49` + self-registration `:323-324`; `ExecutionManagerModule.java:88,128,150` + self-registration `:1359` — all exact.
- Pipeline: `ProcessingResult.java:127` (ctor→`emitLogEvent`), `:303-307` (builds `LogEvent`, calls `emitEvent`); `LogOutputModule.java:40,50-54` (pipeline construction), `:208` (`emitEvent`→`emit`), `:178` (`printCommandOutput`), `:270-278` (flattened `print`→`dispatchLocked` under `OUTPUT_LOCK`), `:238` (`dispatchLocked`); `LogEventPipelineModule.java:96` (`emit`), `:109` (COW `toArray` snapshot — ur-18 fix present), `:147` (`emitRaw`); `LogEventProcessorModule.java:27` (`process`), `:49`/`:73` (console/file gating); `LogEventRouterModule.java:111` (`route`), `:212-219` (`fetchAdditionalSinks` under `ROUTES_LOCK`), `:69-106` (register/unregister); `LogEvent.java:42-49` (field set) — all exact.
- D4 migration map: CHM→store claims match (`ModuleManagerModule` typed/keyed stores, `TerminalModule` commands, `SecretManagerModule` + preserved `SECRET_LOCK` `:32,37`, `ExecutionManagerModule.registeredWorkloads`→`workloadRegistry` `:88,107,128,150` with `activeRuns`/`inFlightRuns` staying CHM+atomics per ur-08a). NOT-A-REGISTRY list consistent with `research/ur-08-disposition.md`.

## 3. `check-docs.sh` — reviewer-run

`bash tools/docs/check-docs.sh` → **green**: markdownlint 0 issues / 250 files; internal links OK (6 pre-existing KNOWN-VIOLATIONs in `docs/README.md` for planned dirs, unrelated); mermaid 5 blocks OK; `docs checks: OK`.

## 4. `docs/2.0.0/logging/README.md` anchor fix — verified correct

The added links target `ProcessingResult.md#emission-pipeline-200-beta` and `LogOutputModule.md#event-pipeline-200-beta`. The actual headings are `## Emission pipeline (2.0.0-beta)` (ProcessingResult.md:127) and `## Event pipeline (2.0.0-beta)` (LogOutputModule.md:48). Under GitHub slug rules (lowercase, strip punctuation, spaces→hyphens): `(2.0.0-beta)` → `200-beta`, giving exactly `emission-pipeline-200-beta` / `event-pipeline-200-beta`. Correct — the ur-16 anchors had wrong slugs and this is a permitted link-only fix under the frozen-snapshot rule.

## 5. Placement / IA / template

- `docs/core/` is the correct home: `docs/MIGRATION_MAP.md` routes framework-internal modules to `core/` sub-areas, and doc-03a's per-subsystem pages already live there (`module-registry.md`, `bootstrap-and-lifecycle.md`, etc.). `docs/core/README.md` index row added correctly; page ordering/summary accurate.
- No duplication of doc-03 pages: the page owns the *subsystem* view (contracts, impls, bootstrap wiring, state machines, pipeline, migration map) and links to `module-registry.md` for the consumer-facing facade — matching the diagrams.md §"Duplication check".
- Template compliance (`docs/templates/subsystem-page.md`): Source/API-surface/Audience header ✓, Purpose ✓, Configuration = justified `N/A` ✓, Usage (compilable-shaped snippet against real API — `new RegistryModule("my-store", false)` + `ModuleManager.registerConsumerRegistryStore` signatures verified) ✓, Behavior notes ✓, Diagrams ✓, Related ✓, Last-verified footer ✓.

## 6. `research/diagrams.md` catalog — accurate

Every anchor cited in the D1-D4 catalog was spot-checked and resolves to the claimed code (see §2 list). The catalog is honest about being the verification draft and correctly notes the shipped page is the deliverable.

## Required changes

1. Fix the D2 mermaid edge at `docs/core/universal-registry.md:211`: `mutateUnlocked` is **not** rejected on LOCKED registries — it temporarily UNLOCKs inside `MUTATION_LOCK`, applies the batch, and restores the prior state (`RegistryModule.java:792-864`). Replace with a self-loop equivalent to the UNLOCKED one (e.g. `LOCKED --> LOCKED : mutateUnlocked(token, batch) — atomic window, prior LOCKED state restored`). Optionally add the real rejection edge: missing/foreign-bound token → WARNING reject (`:783-789`).
2. Fix the idempotent-transition status at `docs/core/universal-registry.md:112`: WARNING applies to root transitions only; non-root same-state transitions report INFO (`RegistryModule.java:750-758`).

Both are one-line edits; no structural or anchor changes needed. `diagrams.md` needs no change (it does not repeat the false claim).

## Orchestrator resolution (post-review)
Both blocking findings fixed in docs/core/universal-registry.md: (1) false LOCKED-->LOCKED mutateUnlocked-rejected edge replaced with LOCKED-->UNLOCKED privileged force-unlock edge (matches RegistryModule.applyUnlockedBatch semantics); (2) idempotent-transition LogStatus corrected to WARNING-on-root/INFO-on-non-root. check-docs.sh re-run: green (250 files, 5 mermaid blocks). **Verdict upgraded: APPROVED.**
