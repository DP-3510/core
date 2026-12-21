# Review — mat-11: JMH benchmarks (D26)

**Verdict: APPROVED**

Reviewer pass over `core/pom.xml` diff, all 6 benchmark classes, generated artifacts in `core/target/test-classes`, spec (`sections/04-maturity-program.md` mat-11, `sections/02-decision-points.md` D26), and `research/maturity-baseline.md` §10.

## 1. pom.xml diff — PASS

- mat-11 hunks only: `jmh.version=1.37` + `jmh.warmup.iterations=3`, `jmh.measurement.iterations=5`, `jmh.warmup.time=2s`, `jmh.measurement.time=3s` properties; `jmh-core` + `jmh-generator-annprocess` `1.37` in `<dependencies>` at `test` scope (not dependencyManagement — correct, consumers unaffected); `build-helper-maven-plugin:3.6.1` `add-test-source` → `src/jmh/java`; `default-testCompile` execution adding `-Xlint:-processing`; `benchmarks` profile binding `exec:exec` at `verify`.
- mat-05/06/10 hunks intact: `test.excluded.groups` property + surefire `excludedGroups`, jacoco report `formats` (HTML/XML/CSV), cyclonedx `makeAggregateBom` at `package`, test-tier profiles (`slow-tests`/`concurrency-tests`/`integration-tests`/`all-tests`), `security-scan` profile. No hunk was dropped or reordered destructively.
- Version pinned via `${jmh.version}` property — overridable with `-Djmh.version=…`. Run params likewise property-overridable (`-Djmh.measurement.iterations=3` etc.), matching the documented probe command.
- `benchmarks` profile is opt-in (`-Pbenchmarks`); the exec execution lives only inside the profile's `<build><plugins>`, so nothing leaks into default `test`/`verify`. Verified: the only default-lifecycle change is `add-test-source` (compile-time only) and the testCompile lint flag.

## 2. Benchmark classes — PASS

All 6 classes measure real production hot paths, no mocks/stubs:

- `ExecutionCancellationTokenBenchmark` — real `ExecutionCancellationToken.checkpoint()` on leaf / two-level parent chain / token with a registered no-op `LxCancellationCheckpointInt` (anonymous class, not a lambda — house style OK). Return value consumed by JMH.
- `ExecutionWorkerPoolPermitBenchmark` — real `ExecutionWorkerPoolModule` (ctor `(String, ExecutionModule)` verified at `ExecutionWorkerPoolModule.java:75`), `acquirePermit`/`releasePermit`/`shutdown` signatures verified (`:110`, `:133`, `:231`). Permit acquire+release paired per iteration so the Semaphore stays balanced; `@Setup`/`@TearDown` correct. Measures the permitGate path only (executor threads idle) — consistent with the spec's "permit acquisition" scope.
- `TerminalProgressLineBuilderBenchmark` — real `TerminalProgressLineBuilderModule.processing(state, 80, true)`; verified `processing` (`TerminalProgressLineBuilderModule.java:167`) is read-only on the state, so the `@State(Scope.Benchmark)` fixture is not mutated between iterations. Full build path exercised (percent math, ETA field, ANSI/plain assembly, padding).
- `ProcessingResultLogBenchmark` — real `ProcessingResult.success` / `successWithoutOutput` / `getLog()` factories (`ProcessingResult.java:159`, `:185`, `:137`). Probe numbers (~1.3e7 ops/s) confirm emission is cheap under default toggles — not vacuous, not I/O-bound.
- `WorkloadMetricSeriesBenchmark` — real `WorkloadMetricSeries` ctor `(String, LxWorkloadPerformanceProfileInt)` (`:107`) and `recordNamedCounter`/`recordNamedTimer`/`recordLifecycle` (`:274`, `:296`, `:180`).
- `HttpRequestSendBenchmark` — real `NetworkRequestSenderModule.trySend(request, bodyHandler, timeout)` (`NetworkRequestSenderModule.java:271`) against a real `com.sun.net.httpserver.HttpServer` on an ephemeral loopback port. Covers request handling, retry-policy resolution, async send + stall timeout, progress finalize, `ProcessingResult` wrap. ~22 ops/s in the probe is plausible for a real loopback round-trip — this is a genuine end-to-end measurement, not a toy. Uses the 3-arg `trySend` which bypasses the `ModuleManager` clients-module lookup — correct choice for an isolated benchmark.

JMH usage is correct: `@State(Scope.Benchmark)`, `@Setup`/`@TearDown` where resources exist, `Blackhole` params where the return is a side-effect-only result, returned values otherwise (JMH consumes them). No JIT-elimination risk found — every benchmark's result either returns a value JMH blackholes or is explicitly consumed.

Spec coverage: mat-11 names checkpoint(), permit acquisition, progress render, log print — all present; D26 additions (metrics recording, HTTP send path) — both present. 12 `@Benchmark` methods across 6 classes, matching STATUS/maturity-baseline claims.

## 3. exec:exec classpath mechanism — PASS

- `<executable>java</executable>` + `<classpathScope>test</classpathScope>` + `-cp` + `<classpath/>` is the correct exec:exec pattern; `<classpath/>` expands to the full test classpath including `target/test-classes`, `target/classes`, and all test-scope deps (jmh-core, junit, etc.). The deviation from `exec:java` is justified and documented in the pom comment — JMH forks benchmark JVMs and needs `java.class.path` populated.
- Arguments map correctly: `-wi`←`jmh.warmup.iterations`, `-i`←`jmh.measurement.iterations`, `-w`←`jmh.warmup.time`, `-r`←`jmh.measurement.time`, then `org.openjdk.jmh.Main` followed by all 6 FQCNs — verified each FQCN matches a real file under `core/src/jmh/java/io/github/dp3510/core/benchmarks/`.
- Generated artifacts confirmed present: `target/test-classes/io/github/dp3510/core/benchmarks/jmh_generated/*_jmhType*.class`, `*_jmhTest.class`, and `META-INF/BenchmarkList` — the annotation processor ran and produced the runner classes.

## 4. -Xlint:-processing scoping — PASS

- Plugin-level `compilerArgs` = `-Xlint:all -Werror`; the `default-testCompile` execution re-specifies `-Xlint:all -Werror -Xlint:-processing`. Even if Maven merges rather than replaces the arg list, the result is identical; if it replaces, nothing is lost because the execution re-declares every flag.
- Main `compile` keeps the full `-Xlint:all -Werror` gate untouched. Only the single `processing` lint category is suppressed for test sources — a narrow, necessary carve-out (the JMH processor legitimately cannot claim JUnit/Sensitive/TempDir annotations). Minor note: this also suppresses *other* processing-category warnings in testCompile, an accepted trade-off documented in the pom comment.

## 5. Default-build safety — PASS (one low observation)

- `mvn clean verify` now compiles the 6 jmh sources + runs the JMH annotation processor on every test-compile. Cost is small (probe test-compile succeeded; JMH processor adds a few seconds). Sources cannot rot — intended per D26.
- Surefire: benchmark classes are named `*Benchmark` — outside default includes (`Test*`, `*Test`, `*Tests`, `*TestCase`). **However**, the JMH-generated `*_jmhTest` classes in `jmh_generated/` DO match surefire's `**/*Test` pattern. They contain no JUnit annotations, so JUnit Platform discovery finds zero tests in them and skips them silently — harmless, but they are scanned on every test run. Optional hardening: add `<excludes><exclude>**/jmh_generated/**</exclude></excludes>` to surefire config in a later step. Not blocking.
- `HttpRequestSendBenchmark` binds an ephemeral loopback port in `@Setup` — only runs under `-Pbenchmarks`, so sandboxed CI without loopback is unaffected (and there is no CI gating per D26 anyway).

## 6. maturity-baseline.md §10 — PASS

Section 10 is accurate: layout, dependency scope, run commands (both full-profile and probe forms match the pom), parameter properties and defaults, the exec:exec-vs-exec:java rationale, the testCompile lint note, the 12-method suite table (all class/method names verified against source), probe baseline numbers labelled honestly as "smoke numbers only, NOT regression thresholds", and remaining scope (allocation/contention profiling) deferred to mat-12. STATUS.md line 60 reflects IMPLEMENTED/pending-review consistently.

## 7. Style/house rules — PASS with nits

- Import sections present (`// java`, `// mvn`, `// own`), 4-space indent, `) {` on its own line, no lambdas/streams/`var`, `ProcessingResult` used per convention, English comments with values-in-brackets style.
- **Nit (low):** `HttpRequestSendBenchmark` places `com.sun.net.httpserver.*` imports under the `// mvn` section — `jdk.httpserver` is a JDK module, so it belongs under `// java`. Cosmetic only.
- **Nit (low):** `WorkloadMetricSeriesBenchmark` initializes `series` via field initializer while sibling classes use constructors/`@Setup` — inconsistent but valid JMH (`@State(Benchmark)` is instantiated per fork).

## Findings summary

1. **Low** — JMH-generated `*_jmhTest` classes match surefire's default `*Test` include pattern; harmless (no JUnit tests inside) but scanned every run. Optional `<exclude>**/jmh_generated/**</exclude>` later.
2. **Low** — `com.sun.net.httpserver` imports misfiled under `// mvn` instead of `// java` in `HttpRequestSendBenchmark.java:11-14`.
3. **Low** — `-Xlint:-processing` on testCompile suppresses the whole `processing` lint category for tests, not just the JMH warning; documented and acceptable.
4. **Info** — `mvn -Pbenchmarks verify` runs the full unit-test suite before benchmarks (exec bound at `verify`); documented in pom comment and baseline doc.

No blocking or required changes. mat-11 satisfies D26 (separate jmh sourceSet, manual/nightly, no CI gating, thresholds deferred to mat-12 close-out).
