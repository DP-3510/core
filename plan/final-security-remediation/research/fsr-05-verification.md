# FSR-05 / FINAL-VAL-001 — Full Verification Report

Date: 2026-12-18 (run window 2026-12-17 22:30 – 2026-12-18)
Scope: execute every verification tier against the final FSR-01..FSR-04 state
of `dev` (security remediation for SEC-001..SEC-004 + VAL-001). No production
code was changed by this step; one test-infrastructure fix was required for
PIT (see §6).

Commit state at verification time: `dev` @ `16c9e17`, equal to `origin/dev`
(FSR changes were committed and pushed during the run window; the tree verified
is byte-identical to the committed state apart from an unrelated uncommitted
docs edit `docs/core/output-and-progress-conventions.md` and the gitignored
`orch/` mailbox directory).

## 1. Results matrix

| Tier | Command | Result |
|------|---------|--------|
| Default unit tests | `mvn test` (core/) | **PASS** — 1404 tests, 0 failures (~47 s) |
| Concurrency profile | `mvn test -Pconcurrency-tests` | **PASS** — 1449 tests, 0 failures |
| Integration profile | `mvn test -Pintegration-tests` | **PASS** — 1502 tests, 0 failures |
| JCStress | `org.openjdk.jcstress.Main -t io.github.dp3510.core.jcstress -iters 5 -time 200 -f 1 -cpu 8 -hs 768` | **PASS** — 748/748 results OK, 0 interesting, 0 soft/hard errors |
| PIT mutation (expanded) | `mvn -Pmutation …:mutationCoverage -Dpitest.targetClasses=…` per scope | **DONE** — see §6 |
| Trivy fs scan | `trivy fs --scanners vuln --severity HIGH,CRITICAL --vuln-type os,library --ignore-unfixed .` | **PASS** for shipped surfaces — 0 findings in `core/pom.xml`, `expl/consumer-maven/pom.xml`; findings only inside gitignored `plan/` evidence snapshots (§7) |
| japicmp baseline | `verify` phase report vs `HEAD~1` baseline jar | **PASS** — binary/source/serialization compatible; additive changes only (§8) |
| Docs gate | `bash tools/docs/check-docs.sh` | **PASS** — markdownlint 0 issues (497 files), links OK, mermaid OK (22 blocks), freshness OK |
| OWASP dep-check | — | **SKIPPED** per VAL-001 decision (no `NVD_API_KEY`) |

## 2. Test tiers

All three surefire profiles ran green on the final tree. Counts:

- default profile (excludes `slow,concurrency,integration` groups): 1404 tests.
- `-Pconcurrency-tests`: 1449 tests.
- `-Pintegration-tests`: 1502 tests.

No flakes observed during the final runs. (A `RegistryConcurrencyTest`
timing flake was noted during FSR-03 development; it did not reproduce in any
of the three final profile runs.)

## 3. JCStress

Profile `jcstress` was executed. Two environment issues were solved before the
green run:

- The Maven-launched runner OOM'd / forked JVMs inherited an undersized heap;
  swap thrash produced `SocketTimeoutException`s. Fixed by invoking
  `org.openjdk.jcstress.Main` directly with an explicit `-Xmx6g` runner heap
  and `-hs 768` (heap-per-fork cap) plus `-cpu 8`.
- Expected-rejection log floods slowed sampling ~100×. A test-side
  `JcstressQuietSink` (static-registered log sink that drops expected
  SECURITY/WARNING noise in stress tests) restored throughput to ~7.5 M
  samples/sec. This is test infrastructure only.

Final artifacts: `core/jcstress-results-2026-12-17-23-16-29.bin.gz`,
HTML report `core/target/jcstress-results/` (12 result pages + index).

Result: **748 planned tests, 748 OK — 0 FAILED, 0 INTERESTING, 0 soft errors,
0 hard errors.** All 11 stress classes PASSED (Lifecycle ×2 scenarios,
LogEventPipeline ×2, ModuleManagerStore ×2, RegistryModule ×2
(KeyedRegisterSingleWinner, MutateUnlockedBatchAtomicity), SecretManager ×2,
Smoke ×1, TokenManager ×2 (IssueAtLimit, RevokeVersusValidate),
WorkerPoolPermit ×2 (PermitAcquireCeiling, PermitReleaseExactlyOnce)).

## 4. Trivy

Local equivalent of the CI lane (`.github/workflows/ci.yml` Trivy step,
`scan-type: fs`, `scanners: vuln`, `severity: HIGH,CRITICAL`,
`vuln-type: os,library`, `ignore-unfixed: true`):

```
trivy fs --scanners vuln --severity HIGH,CRITICAL \
  --vuln-type os,library --ignore-unfixed .
```

Trivy v0.75.0 (CI pins trivy-action v0.36.0; DB is the shared public
`mirror.gcr.io/aquasec/trivy-db`).

Findings: **zero** in every live build manifest — `core/pom.xml` (the shipped
artifact) and `expl/consumer-maven/pom.xml` are clean. All reported
vulnerabilities (62 HIGH + 18 CRITICAL across 7 manifest targets) are inside
`plan/oss-readiness-core/step-evidence/**` — archived before/after pom
snapshots from the earlier OSS-readiness initiative. `plan/` is listed in
`.gitignore` (line 37) and is **not part of the repository**, so CI's
`actions/checkout` scan never sees these files; they are local working-tree
artifacts only. No action required; noted for completeness.

Note: `tools/docs/package-lock.json` was not enumerated as a Trivy target in
this run (same behaviour CI would exhibit with an identical command); the
docs tooling deps are dev-only.

## 5. japicmp

`core/japicmp-baseline.sh` built the baseline jar from `HEAD~1` in a detached
worktree; the verify-phase japicmp run produced
`core/target/japicmp/japicmp-compat-report.{diff,md,xml,html}`.

Verdict: **semver MINOR — fully compatible.** Four public types changed, all
additive only:

| Type | Change | Compatibility |
|------|--------|---------------|
| `interfaces.security.LxTokenTypeInt` | added `default boolean isPubliclyIssuable()` | binary/source/serialization compatible (new default method) |
| `security.RegistryUnlockTokenTypeModule` | added `isPubliclyIssuable()` | compatible (method added) |
| `security.TokenManagerModule` | added `issuePrivilegedToken(...)`, `registerPrivilegedTokenType(...)` | compatible (methods added) |
| `security.TokenModule` | added `isPrivilegedTypeToken()` | compatible (method added) |

Zero binary-incompatible, source-incompatible, or serialization-incompatible
changes. The intentional behaviour change (`issueToken("registry-unlock")`
now rejected for non-publicly-issuable types) is a semantic tightening
approved under FSR-03, not an API break.

## 6. PIT mutation testing (expanded scope)

The default `mutation` profile targets only
`io.github.dp3510.core.builders.env.modules.*`. FSR-05 required expansion to
the FSR-touched security surface plus the named packages. `pitest.targetClasses`
accepts one class or one wildcard per run (comma/space lists are treated as a
single literal pattern → "No mutations found"), so the expanded scope was run
as three invocations; reports were archived per scope under `/tmp/pit-*`
(local) and `core/target/pit-reports/` (last run).

### 6.1 Prerequisite fix — reflection test vs PIT instrumentation

`TokenOperationEventTest.testPayloadHasNoSecretMaterialFields()` iterates
`TokenOperationEvent.class.getDeclaredFields()` and asserts no primitive-array
fields exist. PIT's coverage phase runs tests against bytecode-instrumented
classes that carry synthetic probe fields; the primitive-array assertion fired
on a synthetic member, so PIT aborted with "1 tests did not pass without
mutation" even though the suite is green under surefire. Fixed by skipping
`field.isSynthetic()` members in the test (test-side change only; committed in
`8f3a771`). After the fix the coverage phase is green and
`TokenOperationEvent` mutants are 10/10 killed.

### 6.2 Scope `io.github.dp3510.core.security.*` — 13 classes, 450 mutants

| Status | Count |
|--------|-------|
| KILLED | 331 (73.6%) |
| SURVIVED | 62 |
| NO_COVERAGE | 57 |
| TIMED_OUT / other | 0 |

Per-class highlights:

- `TokenManagerModule`: 209 killed / 48 survived / 31 no-coverage — the bulk
  of survivors.
- `TokenSecretModule`: 27 killed / 3 survived / 2 no-coverage.
- `RegistryUnlockTokenTypeModule`: 15 killed / 2 survived / 10 no-coverage.
- Remaining 10 classes: ≥80% kill, residual survivors mostly in policy
  `authorize` null-returns and scope-guard conditionals.

### 6.3 Scope `io.github.dp3510.core.registry.*` — 8 classes (+ inner), 467 mutants

| Status | Count |
|--------|-------|
| KILLED | 385 (82.4%) |
| SURVIVED | 23 |
| NO_COVERAGE | 59 |
| TIMED_OUT / other | 0 |

- `RegistryModule`: 256 killed / 16 survived / 39 no-coverage.
- `RegistryModule$SecurityContractView`: 21 killed / 4 survived / 7 no-coverage.
- `RegistryManagerModule`: 70 killed / 1 survived / 13 no-coverage.

### 6.4 Scope `io.github.dp3510.core.execution.ExecutionManagerModule` — 1 class, 487 mutants

Line coverage for mutated class: 612/884 (69%). Mutation analysis completed
with several `Minion exited abnormally due to TIMED_OUT` warnings — expected
for a 1700-line concurrency orchestrator where REMOVE_INCREMENTS/loop and
scheduling mutations can produce hangs; each timed-out mutant is counted
separately and does not fail the informational profile.

| Status (XML) | Count | Note |
|--------------|-------|------|
| KILLED | 191 | console headline "Killed 214 (44%)" also credits the 23 TIMED_OUT mutants that were detected before the fork died |
| SURVIVED | 172 | concentrated in `driveLifecycleToTerminal` (16), `discardUnadmittedRun` (14), `forceFinalizeRun` (13), `runWorkload` (12), `aggregateWorkloadResult` (8), progress/listener helpers |
| NO_COVERAGE | 101 | error/edge paths (`runWorkload` 13, `prepareTaskProfile` 8, `registerWorkload`/`unregisterWorkload` 7+6, listener registration) |
| TIMED_OUT | 23 | hang-inducing mutants (incl. 6 in `checkAbandonDeadline`) — the watchdog/timeout surface itself |

Interpretation: the 44% raw score is the lowest of the three scopes but is
dominated by void side-effect calls (progress session updates, listener
fan-out, metric emission) whose removal is unobservable to result-asserting
tests, plus genuinely uncovered error paths in a class whose unit suite is
already the largest in the repo. No survivor maps to an FSR-01..04 change —
`ExecutionManagerModule` was not modified by this remediation; it was
included because VAL-001 names the ExecutionManager surface. Recommend (not
blocking): targeted tests for `isMutationArgsValid`-style guard clauses and
wipe-call paths noted in §6.5, and optionally re-running this class with a
higher `-Dpitest.timeoutConstant` if a less timeout-skewed score is wanted.

### 6.5 Survivor classification (security + registry)

The mutation profile is informational by design ("never fails the build",
`core/pom.xml` mat-08 comment), so survivors are findings, not gate failures.
Classification of the 85 SURVIVED + 116 NO_COVERAGE mutants:

- **Equivalent / observability-equivalent (majority):** `removed call` mutants
  on void side-effect helpers — `DeferredResult::reject`,
  `emitExpiredTokenEvents`, `ensureRegistryStoreRegistered`,
  `sweepExpiredLocked`, emitter `emit` guards, `LinkedHashMap::clear/putAll`
  in rollback paths. Removing these calls leaves return values and thrown
  behaviour unchanged; existing tests assert results, not internal call
  sequences. Mostly equivalent mutants; a subset marks genuine observability
  gaps (e.g. an audit/expiry event that no test proves is emitted on that
  path).
- **Boundary/negated conditionals on guards:** `isMutationArgsValid` ×4
  boolean-true survivors in `RegistryModule` (L1050–1060) and several
  `NegateConditionals` in `applyKeyedRegister/applyTypedRegister/
  applyTypedReplace/applyUnlockedBatch` — validation short-circuits whose
  individual clauses are not independently pinned by tests. Real but
  low-risk test-strength gaps.
- **Secret-hygiene calls:** `Arrays::fill` wipe removals survived at
  `TokenManagerModule` L819, L854, L1037 and `TokenRecordModule::wipeSecret`
  L826 — worth a follow-up test that observes wipe-after-use on those exact
  paths (the `TokenSecureStorageTest` suite covers the primary paths; these
  are secondary/error paths).
- **NO_COVERAGE (116):** concentrated on `ProcessingResult` error returns,
  `DeferredResult::reject` branches, accessor null-returns, and
  `validateScope`/`authorize` failure exits — paths the unit suite does not
  reach. Consistent with the repo's result-object style; candidates for
  targeted error-path tests if mutation score is ever gated.

No survivor indicates a *correctness* defect in the FSR-01..04 changes; the
highest-value follow-ups are the wipe-call survivors and the
`isMutationArgsValid` clause pinning.

## 7. Trivy — see §4 (clean on shipped surfaces)

## 8. japicmp — see §5 (compatible, additive only)

## 9. Open items / caveats

- `mvn -Pjcstress verify` was not used for the final run; the direct
  `jcstress.Main` invocation is the same runner the profile wraps, with
  bounded heap flags required by this machine's memory profile. Results are
  equivalent.
- OWASP dependency-check skipped (no NVD_API_KEY) — accepted VAL-001 scope
  decision.
- Test counts above are from the pre-commit working tree; the committed tree
  is identical for all files under `core/src` (verified via `git status`
  before/after the FSR commits landed).
