# Review — PERF-04a (round 1)

- Step: PERF-04a — MemoryManager capture layer (sections/08 §1.1–1.2, §1.7)
- Stage: implementation | Review round: 1 | Date: 2026-12-15
- Repo: /home/main/Projects/Repositories/own/sdks/core, branch `2.0.0-beta-01`, HEAD `295d4cd` (no commits by this step — all work is uncommitted working-tree state, consistent with the initiative-wide uncommitted diff)

## Verdict: APPROVED

All PERF-04a acceptance criteria are satisfied with independently reproduced evidence.

## Evidence inspected

Files read in full:
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryManagerModule.java` (350 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryCaptureModule.java` (222 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/ThreadAllocationProbeModule.java` (130 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryAllocationProbeInt.java`
- `core/src/main/java/io/github/dp3510/core/modules/perf/models/{MemorySample,BufferPoolSample,MemoryPoolSample}.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxMemoryManagementInt.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxStartableInt.java`, `LxStoppableInt.java`
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModule.java`
- `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` (`assemblePerfModuleWithResult`, lines ~120–160)
- `core/src/test/java/io/github/dp3510/core/modules/perf/MemoryManagerModuleTest.java` (384 lines, 8 tests)
- `core/src/test/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModuleTest.java` (335 lines)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` (`replaceModule`/`addModule`/`removeModule`/`storeModule`)
- Plan: `plan/execution-management/sections/08-memory-gc-adaptive.md` §1.1–1.2, §1.7, §5 PERF-04a block; `STATUS.md` PERF-04a row + implementer notes

Commands run by reviewer (own evidence):
- `mvn -B -ntp -f core/pom.xml test -Dtest='MemoryManagerModuleTest,PerfCoordinatorModuleTest'` → MemoryManagerModuleTest 8/8, PerfCoordinatorModuleTest 9/9 green (fresh surefire reports).
- `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 758, Failures: 0, Errors: 0, Skipped: 0** — reproduces the implementer's claimed count exactly (27.5s, no sibling turbulence this run).
- `git status`/`git log` — HEAD `295d4cd`, no step commits; all PERF-04a files are untracked/modified working-tree files within claimed scope.

## Acceptance-criteria verification

1. **Sampler produces heap/non-heap/direct/per-pool/allocation-rate each interval; BufferPoolMXBean absence tolerated (WARNING once).**
   - `MemoryCaptureModule.captureSample()` reads `MemoryMXBean` heap (used/committed/max + used%) and non-heap (used/committed), iterates `BufferPoolMXBean` list aggregating count/totalCapacity/memoryUsed into `directBuffer*` fields plus per-pool `BufferPoolSample` list, iterates `MemoryPoolMXBean` (null usage skipped) into `MemoryPoolSample` list, and computes allocation rate. Empty buffer-pool list → direct fields `-1` + `logBufferPoolAbsenceOnce()` WARNING. Verified in test `testCaptureProducesHeapNonHeapDirectPerPoolAndAllocationFields` and `testCaptureToleratesMissingBufferPoolMXBeans`.
   - `MemoryManagerModule` owns daemon `perf-memory-manager` single-thread `ScheduledExecutorService`, `scheduleAtFixedRate` initial-delay 0 at `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` (resolved ctor→ModuleManager→default 5000ms chain at `fetchSampleIntervalMs`), publishes volatile `LAST_SAMPLE` per tick; interval field exists in `PerformanceTuningModule` (default 5000).

2. **Allocation rate = ΔΣThreadAllocatedBytes/Δt; disabled gracefully when unsupported.**
   - `ThreadAllocationProbeModule` sums `getThreadAllocatedBytes` over `getAllThreadIds()` with per-id `IllegalArgumentException` skip (dying threads), `-1` when unsupported/disabled. `computeAllocationRateBytesPerSec` (package-private static, pure) returns bytes/sec or `-1` on missing previous side, non-positive Δt, or counter reset — exact math covered by `testAllocationRateMathIsExactAndGuardsInvalidDeltas`. Probe absence → `allocatedTotalBytes=-1`, rate `-1`, one WARNING (`testCaptureDisablesAllocationRateWhenProbeIsUnsupported`). Matches §1.2.

3. **DisableExplicitGC detected from `RuntimeMXBean.getInputArguments()`; non-flag mechanisms documented.**
   - `detectDisableExplicitGc` trims args, strips `-XX:` prefix, exact-matches `+DisableExplicitGC`; `-XX:-DisableExplicitGC` → false (re-enable semantics correct), null/empty → false. Detected once in ctor from injected args or `ManagementFactory.getRuntimeMXBean().getInputArguments()`; exposed via `isExplicitGcDisabled()` on both the module and `LxMemoryManagementInt` (PERF-05 consumption path). Agents/diagnostic mechanisms documented as limitation in class comment, interface comment, and §1.7. Covered by `testDisableExplicitGcDetectionFromRuntimeInputArguments` (flag matrix + ctor flag).

4. **`mvn -B -ntp -f core/pom.xml clean verify` green** — reproduced: 758 tests, BUILD SUCCESS.

Additional verified points:

- **PERF-03 dispatch requirement:** `MemoryManagerModule implements LxMemoryManagementInt, LxStartableInt, LxStoppableInt` with `start()`/`stop()` signatures matching the interfaces; coordinator `fetchEngine`/`isEngineEnabled` resolves memory always-on (`return true`) and dispatches via `instanceof LxStartableInt`/`LxStoppableInt` — satisfied.
- **MXBean testability seam:** `MemoryCaptureModule` takes all four MXBean sources + probe via ctor injection; `ThreadAllocationProbeModule` resolves `com.sun.management.ThreadMXBean` once via `instanceof` guard (non-HotSpot JVMs → null → `isSupported()=false` → `-1` reads). Sound design per the §1 open question.
- **`LxMemoryManagementInt` additions:** `fetchLatestSample()` is a quiet-path read — `errorWithoutOutput` until first sample, `successWithoutOutput` on hit (5s cadence would flood sinks otherwise); `isExplicitGcDisabled()` boolean. Policy methods (`fetchPressureState`, `beginScope`/`endScope`, `requestCleanup`, temp-resource ×4) are honest "not assembled yet (PERF-04b)" stubs — hot-path reads use `errorWithoutOutput`, operator-initiated calls use normal `error` logging. PERF-04b replaces them in place.
- **`ModuleBuilderControllerModule.assemblePerfModuleWithResult` upsert:** `upsertTypedModule(LxMemoryManagementInt.class, memoryManager)` = existModule→`replaceModule` else `addModule` — idempotent add-or-replace. Ordering verified safe: the new manager is registered *before* `existingPerfModule.stop()`, but the old coordinator's `STARTED_ENGINES` holds object references, so the old memory engine is still stopped correctly; the new coordinator then starts the new instance.
- **`PerfCoordinatorModuleTest` changes justified:** `storeModule` (overwrite) instead of `addModule` (putIfAbsent) is required because bootstrap tests leave a real `MemoryManagerModule` registered under `LxMemoryManagementInt` — `putIfAbsent` would silently keep the real engine and starve the fakes; `@BeforeEach`/`@AfterEach` backup/restore of all six typed slots + tuning module makes isolation correct. `testAccessorsReturnNullUntilEnginesAreRegistered` clears the four engine slots first. Fake engine implements the two new interface methods.
- **Deviation (documented, acceptable):** step outputs listed `MemorySample`/`MemoryPressureReading`; implementer folded the pressure reading into `MemorySample` (it carries all pressure-machine inputs) — no second model. Reasonable; flagged in implementer notes.
- **Style:** 4-space indent, section comments, ctor-injection with `new`, `ProcessingResult<T>` on all operational methods with try/catch, one-param-per-line signatures, one-liner getters with `this.`, anonymous `Runnable`/`ThreadFactory` (no lambdas), `-1` unavailable convention documented. Inner `catch (IllegalArgumentException e) {}` in the probe sum is silent but commented and justified (per-tick dying-thread skip would spam logs otherwise).

## Findings

No blocking findings.

Non-blocking observations:

1. `directBufferCount/TotalCapacity/Used` aggregate **all** `BufferPoolMXBean` pools (direct + mapped) while the field names say "direct". The per-pool `bufferPools` list preserves the breakdown, so consumers can disambiguate; PERF-04b/05 should prefer the per-pool list or rename semantics when consuming. Cosmetic naming looseness only.
2. `MemorySample` omits non-heap `max` — `MemoryUsage.getMax()` for non-heap is JVM-defined (`-1` on HotSpot), so nothing was lost; noted for completeness.
3. `ThreadAllocationProbeModule.isEnabled()` re-invokes `isSupported()` (an MXBean call) on every fetch; trivial overhead at 5s cadence.
4. `stop()` calls `shutdown()` without `awaitTermination`; the sampler is a daemon and `sampleTick` re-checks `ACTIVE`, so a late tick cannot publish after stop — acceptable.
5. `MemoryManagerModule.fetchSampleIntervalMs()` resolves the interval once at `start()` ("live" = at-start resolution via ctor→ModuleManager→default), not per tick. Plan does not require runtime retuning; fine.

## Another review pass required?

No — verdict APPROVED; no changes requested.
