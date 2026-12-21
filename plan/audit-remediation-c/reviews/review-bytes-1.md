# Review — bytes-1 (human-friendly byte-size env values)

- Step: bytes-1
- Stage: implementation review (round 1)
- Date: 2026-12-18
- Reviewer: independent subagent (did not write the code)

## Verdict: APPROVED

## Evidence inspected

- `git status` / `git diff` on branch `dev` — 16 modified files, no untracked
  production files; all changes confined to the claimed touch domain.
- `core/src/main/java/io/github/dp3510/core/tools/Parse.java` — new
  `toBytes(String, String)` and `toBytes(String, String, long)`.
- `core/src/main/java/io/github/dp3510/core/interfaces/environment/LxEnvironmentInt.java`
  — two new `parseBytes` overloads with Javadoc matching the file's existing
  per-method Javadoc style.
- `core/src/main/java/io/github/dp3510/core/tools/EnvironmentModule.java` —
  both overloads delegate to `Parse.toBytes`.
- `PerformanceTuningModuleBuilder.java` (3 vars) and
  `ClientsModuleBuilder.java` (2 vars) — `parseLong` → `parseBytes`.
- Tests: `ParseTest`, `EnvironmentModuleTest`,
  `PerformanceTuningModuleBuilderTest`, `ModulesDefaultsTest`,
  `CoreStarterBootstrapErrorTest` (`FaultingEnvironment` decorator gained both
  `parseBytes` overrides with the same fault-injection pattern).
- Docs: 5 variable pages under
  `docs/reference/configuration/variables/{perf-module,clients}/` — format
  description updated, "Used-by" corrected to `parseBytes()`, footers bumped
  to `2026-12-18`.
- Style rule `/home/main/.codex/skills/dp3510-java-style/SKILL.md`.

## Verification I produced myself

1. **Unit tests** (run by me):
   `mvn -B -ntp -f core/pom.xml test -Dtest='ParseTest,EnvironmentModuleTest,PerformanceTuningModuleBuilderTest,ModulesDefaultsTest,ModulesNegativePathsTest' -DfailIfNoTests=false`
   → ParseTest 13/13, EnvironmentModuleTest 12/12,
   PerformanceTuningModuleBuilderTest 15/15, ModulesDefaultsTest 21/21,
   ModulesNegativePathsTest 15/15 — all green.
   `CoreStarterBootstrapErrorTest` is `@Tag("integration")` and excluded by
   default (`test.excluded.groups=slow,concurrency,integration`, pom.xml:53);
   rerun with `-Dtest.excluded.groups=''` → 3/3 green.

2. **Docs gate** (run by me): `bash tools/docs/check-docs.sh` →
   `docs checks: OK` (markdownlint 0 issues, link check OK, mermaid OK,
   freshness OK).

3. **Edge-case probe** (compiled `/tmp/BytesProbe.java` against
   `core/target/classes`, calling `Parse.toBytes` directly):

   | Input | Result | Assessment |
   |---|---|---|
   | `1.5` (bare decimal) | ERR | correct — strict `Long.parseLong` for suffix-less values |
   | `10 MB` | OK=10000000 | correct — whitespace before suffix tolerated |
   | `+5MB` | OK=5000000 | BigDecimal accepts leading `+`; acceptable |
   | `-5MB`, `-5` | ERR | correct — negative rejected |
   | `0x10`, `1,000KB`, `1_000KB`, `1KB2`, `5.`, `1.2.3GB`, `MB`, `5MBx`, `10B`, `abc` | ERR | correct — all rejected |
   | `Infinity`, `NaN` | ERR (unsupported unit / invalid) | correct |
   | `1e30GB` | ERR "exceeds the maximum supported byte size" | correct — `longValueExact` overflow path |
   | `9223372036854775807` bare | OK max long | correct |
   | `9223372036854775808` bare | ERR | correct — strict parseLong overflow |
   | `5.KB` | OK=5000 | BigDecimal accepts `5.`; harmless |
   | `1e3KB`, `1e-3KB`, `.5GB` | OK (scientific/`.5` forms) | BigDecimal tolerance; undocumented but harmless |
   | `-0KB` | OK=0 | zero is non-negative; consistent |
   | ` 512 kb ` | OK=512000 | correct — trim + case-insensitive |
   | `  ` (blank) | ERR | correct |

   Decimal multipliers confirmed: KB=1000, MB=10^6, GB=10^9 (NOT 1024-based);
   HALF_UP rounding verified by existing tests (`0.0015KB`→2, `0.0000001KB`→0).

4. **Missed-variable sweep**: enumerated every `environment.parseLong/parseInt/
   parseBytes("...")` call in `core/src/main/java` — the only byte-denominated
   vars are the 5 migrated ones. Remaining `parseLong` vars are all durations
   (`*_MS`, timeouts, intervals) or counts (`POOL_SIZE`, `QUEUE_CAPACITY`,
   `MAX_CYCLES`) — correctly untouched. No non-builder env-parsing path uses
   byte-denominated variables (`System.getenv` is only wrapped by
   `EnvironmentModule`).

5. **Interface implementors**: `grep -r "implements LxEnvironmentInt"` → only
   `EnvironmentModule` (main) and the test `FaultingEnvironment` decorator —
   both updated. japicmp in `core/pom.xml` (lines ~296-330) is explicitly
   advisory-only (`breakBuildOn* = false`, "Advisory check (D17)"), matching
   the implementer's claim.

6. **Docs accuracy**: pages state "powers of 1000, case-insensitive, decimals
   allowed" — matches implementation exactly. `HTTP_RESPONSE_*` pages still
   say "rejects values <= 0" — verified still true via
   `validatePositiveLong` at `ClientsModuleBuilder.java:224,226`. Perf pages
   correctly note missing/empty falls back to default.

## Findings

None blocking.

## Non-blocking observations

1. `LxEnvironmentInt` gained two methods — binary-compatible but
   source-incompatible for any EXTERNAL implementors of the interface (none
   exist in-repo). japicmp is advisory-only and will record this; consistent
   with the plan's API-compatibility posture. Worth a release-note mention at
   publication time, not a step blocker.
2. `Parse.toBytes(varName, varValue, defaultValue)` uses `isEmpty()` rather
   than `isBlank()`, so a whitespace-only value errors instead of using the
   default — identical to the existing `toLong` default overload
   (`Parse.java:~267`); consistent, not a defect.
3. `BigDecimal` accepts scientific notation (`1e3KB`) and leading `+`/`5.`
   mantissas — undocumented tolerance, harmless, and arguably desirable for
   human-friendly input.

## Recommendation

Accept the step. No re-review required unless production code changes.
