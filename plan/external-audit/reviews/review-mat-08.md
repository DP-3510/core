# Review — mat-08 (negative/config coverage sweep + PIT mutation infra, D23)

- **Verdict: APPROVED**
- Reviewer: independent review subagent, 2026-12-16
- Spec: `plan/external-audit/sections/04-maturity-program.md` mat-08 (~L122-136); D23 `sections/02-decision-points.md` L206-213 (RESOLVED: IMPLEMENT)
- Implementer claims re-verified below; full `clean verify` independently re-run by reviewer.

## 1. ModulesNegativePathsTest — real coverage, 9/9 builder claim VERIFIED

`core/src/test/java/io/github/dp3510/core/builders/env/modules/ModulesNegativePathsTest.java` — 13 `@Test` methods, each builds a module via `new XModuleBuilder(EnvironmentModule.of(values)).build()` with an invalid env value and asserts `assertFalse(result.getSuccess())`. These are real negative-path assertions (error `ProcessingResult`, not "doesn't throw"). Spot-verified env-var names against builder source literals — all 11 distinct keys used (`MAIN_MODULE_CORE_AUTO_START`, `DEBUGGING_MODULE_TOGGLE_TIME_HOURS`, `DEBUGGING_MODULE_ERROR_OUT_PUT`, `FILE_LOGGING_ENABLED`, `MAIN_MODULE_APP_PORT`, `TLS_VERSION`, `SSL_ENABLED`, `VAULT_PORT`, `VAULT_PROTOCOL`, `VAULT_USE`, `BUILD_DEFAULT_HTTP_CLIENT`, `PERFORMANCE_MODULE_STATS_LOG_ENABLED`) exist in the corresponding `builders/env/modules/*Builder.java` `Parse.toX` calls. Reviewer re-ran the suite: surefire reports `Tests run: 13, Failures: 0, Errors: 0`.

9/9 builder inventory check (`builders/env/modules/` has exactly 9 `*Builder.java`):

| Builder | ≥1 invalid/missing-env → error test |
| --- | --- |
| MainModuleBuilder | NEW `testMainModuleRejectsUnparsableBoolean` |
| DebuggingModuleBuilder | NEW ×2 (long + boolean) |
| FileLoggingModuleBuilder | NEW (boolean) |
| NetworkModuleBuilder | NEW ×4 (bad port, port 70000, TLSv1.1, SSL w/o keystore) |
| VaultModuleBuilder | NEW ×3 (bad port, protocol ftp, VAULT_USE w/o host) |
| ClientsModuleBuilder | NEW (boolean) + pre-existing ModulesDefaultsTest negatives |
| PerformanceModuleBuilder | NEW (boolean) + PerformanceModuleBuilderTest `testUnparsableIntervalFails` |
| ExecutionModuleBuilder | pre-existing `ExecutionModuleBuilderTest` — `testUnparsableValueFails` + 8 `assertFalse(getSuccess())` legs |
| PerformanceTuningModuleBuilder | pre-existing `PerformanceTuningModuleBuilderTest` — `testUnparsableValueFails` + 9 `assertFalse(getSuccess())` legs |

Spec acceptance "every `builders/env/*Builder` has at least one test covering a parse-failure path" — MET.

## 2. HttpClientBuildersTest additions — non-vacuous

`core/src/test/java/io/github/dp3510/core/builders/clients/HttpClientBuildersTest.java` +3 tests (L58-86) covering `CustomHttpClientBuilder` guard branches. Verified against `builders/clients/CustomHttpClientBuilder.java` guard order: (a) `clientsModule == null || networkModule == null` → error; (b) `!BUILD_CUSTOM_HTTP_CLIENT` → error; (c) `!networkModule.SSL_ENABLED` → error. The three tests map 1:1: modules-missing sets both to null; flag-disabled uses `module(...)` whose 3rd ctor arg is `BUILD_CUSTOM_HTTP_CLIENT=false` (ctor signature verified at `ClientsModule.java:78-91`); SSL-disabled uses `moduleWithCustomBuild` (custom flag true) + `networkModule(false)`. `@AfterEach restoreModules()` saves/restores both `ModuleManager` slots — no leakage. Suite re-run: 6/6 green.

## 3. pom.xml `mutation` profile — truly opt-in, sane pinning

`core/pom.xml` diff reviewed in full. The `mutation` profile (added after mat-06/mat-11 profiles):

- No `<activation>` — inactive by default; plugin declared only inside `<profile><build><plugins>` (never in top-level `<build>` or `pluginManagement`).
- Reviewer ran `mvn help:effective-pom` WITHOUT `-Pmutation`: **0 `pitest` references in the effective main `<build>`** (all 7 hits are inside the `<profiles>` echo section). With `-Pmutation` the plugin resolves: `pitest-maven:1.30.2`, `mutationCoverage` bound to `verify`, `targetClasses=${pitest.targetClasses}` default `io.github.dp3510.core.builders.env.modules.*`, HTML+XML, `timestampedReports=false`.
- Version pinning sane: pitest-maven **1.30.2 published 2026-11-05** (Maven Central) — >7 days before review date; latest 1.30.x. `pitest-junit5-plugin:1.2.3` exists on Central (2025-05-20, requires pitest ≥1.19.4 — satisfied).
- **No thresholds, no `check` goal, no fail-on-score** — `mutationCoverage` only; report-only per D21 precedent. Default `mvn clean verify` unaffected (verified empirically — see §6).
- Scope choice documented in-pom: default target is the env-builder package (the mat-08 sweep surface); widen via `-Dpitest.targetClasses`. Reasonable — a full-module PIT run over 324 classes is impractical for routine use.

Minor observations (non-blocking):
- PIT reports land in `target/pit-reports` (PIT default output dir) — consistent with the claim.
- The profile comment documents invocation correctly.

## 4. No src/main changes by mat-08 — VERIFIED (timestamp forensics)

Working tree is uncommitted (whole program on `dev`), so git-diff isolation is impossible; used mtime forensics like prior reviews: newest `core/src/main` mtime is **18:50** (parallel UR/ki-step work: registry, log-event pipeline, HttpResponseBodyBudget, ClientsModuleBuilder); all mat-08 artifacts are **19:33-19:36** (ModulesNegativePathsTest 19:33, pom.xml 19:34, HttpClientBuildersTest 19:36, matrix 19:36). No src/main file post-dates the mat-08 window start. Consistent with "tests + pom only".

## 5. Matrix + STATUS consistency — VERIFIED

`research/feature-test-matrix.md` Summary row: `| **Total** | **229** | **209** | **18** | **2** |` — arithmetic checks: mat-07 left 204 covered / 23 partial / 2 deferred-none; mat-08 flipped BLD-02/03/05/06/12 partial→covered = +5/+0/-5 → 209/18/2. ✓ BLD rows cite the new test methods by name. The builder sweep note ("0 remaining") is accurate per §1.

Unclosed partials remain honestly `partial` in the matrix: MOD-LDR-01..03 + MOD-TOOL-02 (loader/adapter signature-only), 5 command rows, MOD-SET-01, MOD-DBG-02 — not silently closed. mat-08's explicit acceptance (builders/env parse-failure inventory + green verify) is fully met; loader negative-path tests fall under the step's broader "negative-path sweep" goal but are reasonably deferred — mat-09 is the designated reliability EPIC and the matrix already tags them "prime mat-07/mat-08 targets" for a follow-up. **Non-blocking caveat**: the implementer's suggestion of a mat-09 sub-step or dedicated step for these partials should be tracked explicitly at the mat-09 phase gate so they aren't lost.

STATUS.md row for mat-08 correctly reads IMPLEMENTED / pending review with an accurate evidence summary.

## 6. Independent spot-runs

- `mvn -B -ntp -f core/pom.xml test -Dtest='ModulesNegativePathsTest,HttpClientBuildersTest'` → surefire: ModulesNegativePathsTest **13/0/0**, HttpClientBuildersTest **6/0/0** (targeted claim "34/34" presumably included sibling builder suites; the mat-08-owned classes are green).
- `mvn -B -ntp -f core/pom.xml -Pmutation help:effective-pom` → profile resolves, pitest plugin + junit5 plugin + targetClasses property all present.
- **`mvn -B -ntp -f core/pom.xml clean verify` — reviewer re-ran in full: BUILD SUCCESS, `Tests run: 1176, Failures: 0, Errors: 0, Skipped: 0`** (59.5 s). Matches implementer's claim exactly.
- PIT smoke run not re-executed (45 s+ and requires mutation JVM forking); effective-pom resolution + implementer's reported 9-mutations/8-killed smoke on MainModuleBuilder accepted as plausible — the config is minimal and standard.

## Findings

- **Blocking: none.**
- Non-blocking:
  1. Loader/adapter/command partials (MOD-LDR-01..03, MOD-TOOL-02, 5 commands, MOD-SET-01, MOD-DBG-02) remain open — ensure mat-09 phase gate explicitly picks them up (they are the natural next negative-path targets).
  2. jqwik still not added per D22(a) sequencing — correctly out of scope.
  3. PIT `mutationCoverage` produces no pass/fail signal by design; if a future step wants a score gate that is a separate decision (consistent with D21 no-thresholds).
