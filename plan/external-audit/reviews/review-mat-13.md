# Review — mat-13 (JCStress concurrency stress tests)

**Verdict: APPROVED**

Context: the implementing agent crashed after the JCStress run finished but before writing its report/STATUS evidence. This review was reconstructed independently by the reviewer against the on-disk artifacts (pom, test sources, `core/target/jcstress-results/`, git state). No commits made.

## What was verified

### pom wiring (`core/pom.xml`, uncommitted diff)
- `jcstress-core` `0.16` test-scoped dependency added under `dependencies` (version property `jcstress.version`, params `jcstress.iters=5`, `jcstress.time=200`, `jcstress.forks=1`, all `-D`-overridable).
- Opt-in `jcstress` profile (`<id>jcstress</id>`): `exec-maven-plugin:3.8.0` `exec` goal bound to `verify` phase, runs `java -cp <test-classpath> org.openjdk.jcstress.Main -t io.github.dp3510.core.jcstress -r target/jcstress-results -iters/-time/-f` from the property values. Profile is inactive by default → default `mvn clean verify` is byte-identical (verified: `mvn test` below ran with no jcstress execution).
- No surefire exclusion needed: the 8 jcstress classes contain zero JUnit `@Test`/JUnit imports — they are pure `@JCStressTest` classes driven only by the JCStress runner. Surefire cannot pick them up; default suite count stayed 1202.
- Choice documented in-pom: `jcstress-result-gen` is not on Maven Central, so results are the runner's HTML + result blob under `target/jcstress-results/` (target/ already gitignored).

### Test inventory (8 files, all under `core/src/test/java/io/github/dp3510/core/jcstress/`)
SmokeTest (1 test), RegistryModuleStressTest (2 tests: KeyedRegisterSingleWinner, MutateUnlockedBatchAtomicity), LogEventPipelineStressTest (1), WorkerPoolPermitStressTest (2 tests: PermitAcquireCeiling, PermitReleaseExactlyOnce), SecretManagerStressTest (1), LifecycleStressTest (1), ModuleManagerStoreStressTest (1) + helper `JcstressQuietSink` (implements `LxLogSinkInt`, silences expected-rejection log spam inside stress forks). Matches the claimed 9-test surface.

### Genuine concurrency structure (spot-checked SmokeTest, WorkerPoolPermitStressTest, plus grep sweep of all files)
Real JCStress structure throughout: `@JCStressTest` + `@State` + `@Actor` methods + `@Arbiter` result packing + `@Outcome` verdict mappings with `ACCEPTABLE`/`ACCEPTABLE_INTERESTING` expectations. Actors race real production surfaces (worker-pool permit Semaphore/CAS gate, registry keyed register + mutateUnlocked lock transitions, module keyed store, secret get-vs-remove, log emit-vs-mutation, lifecycle transitions) — not trivial counter tests. WorkerPoolPermitStressTest even documents a characterized non-race finding (JCStress CPU pinning makes `Runtime.availableProcessors()` resolve ceiling=1 vs 2; tests assert against `getPoolCeiling()` — the resolved contract — deliberately). LifecycleStressTest models multi-outcome legal transition combinations. This is real stress coverage, not scaffolding.

### Results verification (`core/target/jcstress-results/`)
Parsed `index.html` directly: **Overall pass rate 9/9, 100%** — every row PASSED with 106–107 iterations observed. Per-test HTMLs: 68 `>OK<` status cells in each of the 9 test HTMLs; **zero `INTERESTING`/`FAILED` cells anywhere** (grep-verified across all files, including the 2.1 GB KeyedRegisterSingleWinner report). All outcomes Acceptable → **no races found** (spec: find, don't fix — nothing to fix).
Run params: `-iters 5 -time 200 -f 1` (the documented defaults); results timestamped 2026-12-16 ~22:13; two runner result blobs at `core/jcstress-results-2026-12-16-22-{14-46,22-56}.bin.gz` corroborate the run(s).

### Production-code isolation (spec: report races, do NOT fix)
`git status`/`git diff`: zero `jcstress` references under `core/src/main/`; all src/main modifications on the tree belong to sibling steps (UR wave, log-core-status, ki wave). mat-13 touched only `core/pom.xml`, the new test package, and (reviewer-added) `.gitignore`. No production behavior changed.

### Build verification (reviewer-run, this session)
- `mvn -B -ntp -f core/pom.xml test-compile` → BUILD SUCCESS (quiet, exit 0).
- `mvn -B -ntp -f core/pom.xml test` → BUILD SUCCESS, **Tests run: 1202, Failures: 0, Errors: 0, Skipped: 0** (43.7 s) — default profile, jcstress classes correctly inert.

### .gitignore handling
`core/jcstress-results-*.bin.gz` run artifacts at the module root were untracked and NOT covered by existing ignores (`**/target/` covers `target/jcstress-results/`; `*.env`/etc. don't match). Reviewer added `jcstress-results-*.bin.gz` to `.gitignore` (line ~40, with comment). Verified via `git check-ignore`: both the bin.gz blobs and `core/target/jcstress-results/index.html` now resolve to ignore rules. The two existing bin.gz files remain on disk as untracked-but-ignored run artifacts.

## Issues / notes
- One per-test HTML (`RegistryModuleStressTest.KeyedRegisterSingleWinner.html`) is **2.1 GB** on disk — JCStress writes every observed state sample. It's under `target/` so harmless to git, but worth knowing before anyone copies `target/` around. Not a blocker.
- ACCEPTABLE_INTERESTING mappings exist as designed escape hatches; none fired.
- `plan/` is gitignored, so this review + STATUS updates live only locally (standard for this initiative).
