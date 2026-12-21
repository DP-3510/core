# EXE-18 review — execution stats/status commands

- Step: EXE-18 (stage: implementation, review round 1)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/ExecutionStatsCommand.java` (new, 320 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/ExecutionStatusCommand.java` (new, 233 lines)
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java:128-130` (`// execution` group in `setStatusCommands`)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/AllStatusCommand.java:23-24`
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java:45-46`
- `core/src/test/java/.../status/ExecutionStatsCommandTest.java` (3 tests), `ExecutionStatusCommandTest.java` (2 tests)
- `docs/2.0.0/conventions/command-naming.md` (NMT-01 registry — PROPOSED rows still PROPOSED, correctly untouched)
- `plan/execution-management/sections/05-execution-engine.md` EXE-18 block; `sections/14` NMT-02 spec; `STATUS.md` EXE-18/NMT-02 rows
- Supporting APIs: `ModuleManagerModule.getModule(Class)` (:180-197, pure `TYPED_MODULES` map lookup), `ModuleManager.getExecutionManager()/getExecutionMetrics()/getExecutionWorkerPool()` (:560-653, lazy constructors — correctly avoided), `ExecutionMetricsRegistryModule` (constants :60-64, `recordTaskCompletion` :287-300, `recordWorkloadCompletion` :336-341, `fetchAllMetricsSnapshots` :373, file-line dedup :519-547), `WorkloadStateSnapshot`, `ExecutionManagerModule` (:93 ctor, :113-115 diagnostic getters, :582 `fetchWorkloadStates`), `WorkerPoolInt`, `LxExecutionManagerInt.fetchWorkloadStates` (:57), `LifecycleControllerModule` nanoTime stamps (:57-59,142-145), `PerfStatsCommand.resolveMetricsRegistry` precedent.

## Verification produced by reviewer

- `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionStatsCommandTest,ExecutionStatusCommandTest'` → **5/5 green** (3+2).
- `mvn -B -ntp -f core/pom.xml clean verify` (in-repo, no /tmp isolation needed this time) → **BUILD SUCCESS, Tests run: 948, Failures: 0, Errors: 0, Skipped: 0** (~37s). Matches implementer's isolated claim and reproduces it in-place.
- `git status`/`git log`: HEAD `295d4cd`, no commits by this step; working tree contains the two new command classes + two test classes + edits to `CommandSetterModule`/`AllStatusCommand`/`HelpCommand`/`STATUS.md` only for this step's scope. `command-naming.md` remains PROPOSED (not flipped) — correct per NMT-02 spec (`sections/14` NMT-02 touches explicitly own the status-column flip; depends_on already lists EXE-18).

## Acceptance criteria check

1. **Names match NMT-01 verbatim** — `$ exe-stats` / `$ exe-status` match the PROPOSED registry rows exactly; class names `ExecutionStatsCommand`/`ExecutionStatusCommand` match the planned/TBD slots NMT-02 will fill. Registered via `placeCommand` in `setStatusCommands` under a new `// execution` group (:128-130). PASS.
2. **Strict output format** — `Output.printSection`/`printTable` only, `LinkedHashMap<String,Object>` row maps and `ArrayList` headers/rows, same shape as sibling status commands; no caption machinery. PASS.
3. **Empty state** — missing registry → `REGISTRY=MISSING` + `SERIES=NONE` section; missing manager → `MANAGER=MISSING` + `RUNS=UNAVAILABLE`; missing pool → `STATE=MISSING`; present-but-empty → `RUNS=NONE`/`TASKS`-less totals. All null-safe (`snapshot == null`, counter/timer map null guards, `ProcessingResult` null/success/data checks). PASS.
4. **`$ exe-stats` totals dedup** — independently compared against `ExecutionMetricsRegistryModule.buildMetricsFileLine` (:519-547): task counters (`tasks.*`) recorded on BOTH task scope (`runId/taskRunId`, contains `/`) and workload scope (:298-300); command sums task-side figures over `/`-containing scopes only — identical dedup rule. Workload counters exist only on workload scopes, so the else-branch sum is equivalent to the file line's all-scope sum. `items.processed`/`task.duration.nanos` correctly task-scope-only (workload scope would double count). PASS.
5. **Series cap** — `MAX_SCOPE_TABLE_ROWS = 25` with `...`/`+N more` truncation row (:245-257). PASS.
6. **`$ exe-status`** — `fetchWorkloadStates()` consumed via quiet `getModule(LxExecutionManagerInt.class)`; `Collections.sort` by runId via null-safe comparator; cap `MAX_RUN_TABLE_ROWS = 50` with same truncation row; columns RUN_ID/STATE/REASON/AGE_MS/STATE_AGE_MS/TERMINAL map correctly onto `WorkloadStateSnapshot` (state `.name()`, reason `-` when empty, ages from `System.nanoTime()`-based `createdAtNanos`/`stateChangedAtNanos` — verified nanoTime stamps in `LifecycleControllerModule`, `isTerminal()` = COMPLETED/STOPPED/FAILED). PASS.
7. **Quiet-path discipline** — grep confirms both commands call only `ModuleManager.getModule(Class)` (pure map lookup, ModuleManagerModule:180-197); zero calls to lazy `getExecutionManager()`/`getExecutionMetrics()`/`getExecutionWorkerPool()`. Registry resolution via `instanceof ExecutionMetricsRegistryModule` for module-class-public `fetchAllMetricsSnapshots()`/`isMetricsEnabled()`/`getMetricsLogIntervalMs()` — same precedent as `PerfStatsCommand.resolveMetricsRegistry`. Manager diagnostics via `instanceof ExecutionManagerModule` for `getRegisteredWorkloadCount`/`getActiveRunCount`/`isShutdownHookRegistered` (not on the `LxExecutionManagerInt` contract). PASS.
8. **AllStatusCommand + HelpCommand (R10)** — both `printStatsSection()`/`printStatusSection()` wired into `$ all-stats` (:23-24); two help rows added in the status group matching registry descriptions. PASS.
9. **Tests** — 5 real tests: registration via `new TerminalModule()` auto-placed commands, no-engine graceful render for both commands, populated registry path asserting totals + both scope rows, registration-only `ExecutionManagerModule(null×4)` asserting ACTIVE/REGISTERED_WORKLOADS/NONE. Module slots restored in `@AfterEach`. PASS.
10. **Style** — 4-space indent, `// java`/`// mvn`/`// own` import sections, UPPER_CASE member sections, `ProcessingResult` error logging in every catch, one-param-per-line signatures, no streams/lambdas/var, comments explain the dedup rule. PASS.

## Findings

Blocking: none.

Non-blocking observations:

1. `THROUGHPUT_ITEMS_PER_SECOND` in Totals uses `itemsProcessed / taskDurationNanos` while the registry file line uses all-scope `totalDurationNanos` — a different (arguably more correct for task throughput) denominator; cosmetic divergence, documented in code comment.
2. `ITEMS_PROCESSED` total counts task-scope items only; items recorded solely via `recordWorkloadCompletion` without any task completion would not appear — consistent with the stated dedup rule, edge case only.
3. `printTable` uses the default `redactSensitiveCells=true`; a consumer-chosen scope key/run id containing a sensitive-looking substring could be redacted — consistent with sibling commands, acceptable.
4. `buildManagerRows` else-branch (non-`ExecutionManagerModule` manager) calls `fetchWorkloadStates()` a second time for `ACTIVE_RUNS` — trivial duplicate fetch, quiet and cheap.
5. `command-naming.md` PROPOSED→ACTIVE flip and `exe-status` class-name fill remain for NMT-02 per its spec — verified the doc still shows PROPOSED/TBD, i.e., EXE-18 did not overstep.

## Re-review required?

No — approved as-is; non-blocking observations need no implementer action.
