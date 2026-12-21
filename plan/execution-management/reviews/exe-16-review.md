# EXE-16 review — ExecutionModuleBuilder

- Step: EXE-16 (`builders/env/modules/ExecutionModuleBuilder.java` env parsing + validation)
- Stage: implementation, review round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/builders/env/modules/ExecutionModuleBuilder.java` (new, untracked, 167 lines) — read in full.
- `core/src/test/java/io/github/dp3510/core/builders/env/modules/ExecutionModuleBuilderTest.java` (new, untracked, 169 lines, 12 `@Test`) — read in full.
- `core/src/main/java/io/github/dp3510/core/interfaces/LxBuildableInt.java` — contract is `ProcessingResult<T> build()`.
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/PerformanceModuleBuilder.java` — sibling precedent, structure compared line-by-line.
- `core/src/main/java/io/github/dp3510/core/modules/ExecutionModule.java` — full-ctor parameter order/types verified against builder call site.
- `core/src/main/java/io/github/dp3510/core/interfaces/LxEnvironmentInt.java` — `parseBoolean/parseInt/parseLong/parseString` overloads confirmed present.
- `core/src/main/java/io/github/dp3510/core/tools/EnvironmentModule.java` — `of(Map)` factory used by tests confirmed.
- Plan: `sections/06-execution-config-modules.md` §6.2/§6.3 (env table lines 60–73, bounds line 55, step block lines ~140–150), `STATUS.md` EXE-16 row + implementer notes, `reviews/exe-15-review.md` obs O-2 (builder parity requirement).
- `git status` / `git log`: no commits by this step; EXE-16 artifacts are the two untracked files above. Working tree carries large staged rename set + sibling untracked files (EXE-04/07/08/09/11/12, PERF-*) — disjoint from EXE-16 scope.
- Reviewer-run verification (own evidence): isolated copy `/tmp/exe16-review-verify` (tar of `core/` minus `target`, avoiding sibling `mvn clean` turbulence) → `mvn -B -ntp -f pom.xml clean verify` → **BUILD SUCCESS, Tests run: 725, Failures: 0, Errors: 0, Skipped: 0** (~26s), jar built, jacoco 215 classes. Surefire: `ExecutionModuleBuilderTest` **12/12 green**, `ExecutionModuleTest` 4/4 green.

## Findings

No blocking findings.

Verified point-by-point:

1. **All 12 vars, exact §6.3 names/defaults/types** — `tryToBuild()` (lines 93–106) parses all 12 `EXECUTION_MODULE_*` vars via `environment.parseBoolean/parseInt/parseLong/parseString` with defaults matching the §6.3 table verbatim: ENABLED=true, MAX_CONCURRENCY=`Runtime.getRuntime().availableProcessors()`, MAX_WORKLOADS=8, MAX_PARALLEL_TASKS_PER_WORKLOAD=4, MAX_CYCLES=-1L, QUEUE_CAPACITY=1024, SHUTDOWN_DRAIN_MS=5000L, FAILURE_POLICY=`FAIL_FAST.name()` via parseString, CANCELLATION_ENABLED=true, ACTIVITY_WATCH_INTERVAL_MS=250L, METRICS_ENABLED=true, METRICS_LOG_INTERVAL_MS=60000L. Types match table (int/long/bool/string→enum).
2. **Validation bounds = §6.3 exactly** — `validateInputArgs` (lines 28–75) enforces the 7 normative bounds: MAX_CONCURRENCY>=1, MAX_WORKLOADS>=1, QUEUE_CAPACITY>=1, SHUTDOWN_DRAIN_MS>=0, ACTIVITY_WATCH_INTERVAL_MS>=50, FAILURE_POLICY ordinal in `[0, ExecutionFailurePolicy.values().length)`, METRICS_LOG_INTERVAL_MS>=0. `MAX_PARALLEL_TASKS_PER_WORKLOAD` and `MAX_CYCLES` correctly have NO bound (MAX_CYCLES=-1 unlimited is a documented valid value).
3. **FAILURE_POLICY mapping** — `resolveFailurePolicyOrdinal` (lines 77–89): `parseString` result → `ExecutionFailurePolicy.valueOf(trim().toUpperCase(Locale.ROOT)).ordinal()`; null/unknown → -1 → fails the ordinal-range gate → `tryToBuild` returns null → `build()` error. Case-insensitive (test `retry_once` → RETRY_ONCE ordinal). Storage parity with EXE-15 POJO int-ordinal field confirmed; engine maps back via `values()[ordinal]`.
4. **EXE-15 obs O-2 parity satisfied** — builder MAX_CONCURRENCY default resolves `Runtime.getRuntime().availableProcessors()` identically to the POJO no-arg ctor (ExecutionModule.java:40); defaults-parity test asserts equality. FAILURE_POLICY default FAIL_FAST ordinal parity likewise asserted.
5. **`build()` vs `processing()` deviation — correct** — §6.3 text says `processing()` but predates the FND-09a `LxBuildableInt<T>` contract whose single method is `build()`; every sibling builder (`PerformanceModuleBuilder`, `PerformanceTuningModuleBuilder`, etc.) implements `build()`. Interface conformance verified.
6. **House builder pattern** — `private final LxEnvironmentInt environment`, dual ctors (no-arg → `ModuleManager.getEnvironment()`; arg null-coalesces), private `tryToBuild()`, single combined `getSuccess()` gate → null on any parse failure, `validateInputArgs` boolean + self-logging `ProcessingResult.error`, full-ctor call arg order matches `ExecutionModule` 12-arg ctor verbatim (8 ceilings then 4 toggles), `build()` try/catch → error/success `ProcessingResult`. Identical structure to `PerformanceModuleBuilder`.
7. **Style** — no Javadoc/Lombok/var/streams/lambdas/enhanced-for; `// java`/`// mvn`/`// own` import sections; UPPER_SNAKE local `EXECUTION_MODULE` mirrors sibling `PERFORMANCE_MODULE` convention; params one-per-line with `) {` own line; no-throw discipline (ProcessingResult only, EXCEPTION status on catch).
8. **Tests** — 12 tests cover: §6.3 defaults (all 12 fields + ARE_SET=true), all-12 explicit values, case-insensitive policy, each of the 7 bounds rejecting (0/0/0/-1/49/-1/unknown-policy), unparsable int → error, no-arg POJO sanity. Mirrors `PerformanceModuleBuilderTest` style exactly (imports, naming, `EnvironmentModule.of`).

## Non-blocking observations

- O-1: `build()` messages use the §6.3 literal lowercase form ("Failed to build the execution module.") while siblings use the UPPER_SNAKE module-name variant ("Failed to build the PERFORMANCE_MODULE module."). Implementer followed plan text verbatim; cosmetic only, consistent-with-plan — no change required.
- O-2: `resolveFailurePolicyOrdinal` swallows `IllegalArgumentException` silently (returns -1, later reported by the range gate with a clear message) — acceptable; the gate produces the operator-facing error.
- O-3: In-repo `mvn clean verify` remains unreliable while siblings are in flight (known EXE-09 `LifecycleControllerModuleTest` concurrency flake + sibling `clean` wiping `core/target`); isolated-copy verification is the established mitigation and was green here. A full-tree `clean verify` gate before Stage-3 close remains advisable (carried from exe-15-review).

## Re-review required?

No. Step is approved as implemented.
