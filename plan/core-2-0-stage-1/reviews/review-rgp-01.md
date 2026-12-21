# Review — RGP-1 (round 1)

- Step: RGP-1 — RootProtectionMode enum + RootProtectionModule config + env builder + builder-controller wiring
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent subagent (not the implementer)

## Verdict: APPROVED

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/interfaces/registry/RootProtectionMode.java` (new, 29 lines)
- `core/src/main/java/io/github/dp3510/core/modules/RootProtectionModule.java` (new, 37 lines)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/RootProtectionModuleBuilder.java` (new, 95 lines)
- `core/src/test/java/io/github/dp3510/core/builders/env/modules/RootProtectionModuleBuilderTest.java` (new, 112 lines, 9 tests)
- `git diff` of `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` — adds `ROOT_PROTECTION_MODULE_KEY = "root-protection-module"`, appends it to `BASIC_MODULE_KEYS`, and adds the `ModuleBuildEntry` in `createModuleBuildEntries`. Imports are covered by existing wildcards (`builders.env.modules.*`, `modules.*`).

Convention references compared against:

- `builders/env/modules/FileLoggingModuleBuilder.java` and `ExecutionModuleBuilder.java` — `tryToBuild()`/`build()`/`validateInputArgs` shape, `ProcessingResult<T>` returns, `parseString`/`parseInt` env parsing, `EnvironmentModule.of(Map)` test seam, `valueOf(trim().toUpperCase(Locale.ROOT))` enum resolution — all match.
- `modules/ExecutionModule.java`, `modules/FileLoggingModule.java`, `modules/DebuggingModule.java` — `public final` UPPER_SNAKE fields, no-arg `ARE_SET=false` + full-ctor `ARE_SET=true`, non-final class matching FileLogging/Debugging precedent — all match.
- `interfaces/registry/RegistryBootstrapPhase.java` — Javadoc-on-enum precedent exists in this package, so the Javadoc on `RootProtectionMode` is consistent with local convention.
- `test/.../ExecutionModuleBuilderTest.java` — test file header/style matches (no import comment sections in existing builder tests either).

Plan conformance vs `sections/03-root-protection-core-output.md` §6 Step RGP-1 + §2 D1:

- Enum has exactly `STRICT_PROTECTION` / `DYNAMIC_ACCESS` in `interfaces/registry/` — matches D1.
- `RootProtectionModule implements LxConfigurableInt`, defaults `"STRICT_PROTECTION"` and `8` — matches D1 table (incl. the flagged planner-assumption default of 8).
- Builder rejects unknown mode strings (`resolveProtectionMode` → null → `validateInputArgs` error) and `limit < 1` — matches D1.
- Key registered in `BASIC_MODULE_KEYS` + `createModuleBuildEntries` so it builds during `buildBasicModules` (`CoreStarterModule.java:106`) before both `completeBootstrap()` close sites — matches D1 ordering requirement.
- Touches stayed in domain: the only modified tracked file attributable to this step is `ModuleBuilderControllerModule.java`; all other dirty files in `git status` belong to sibling steps (CORE-1 logging files, RGP-4a `RegistryModule.java`, SEC-01/TOK-02 new files) — no scope creep detected in this step's diff.

Commands run by this reviewer (own evidence, not reused):

- `mvn -B -ntp -f core/pom.xml test -Dtest=RootProtectionModuleBuilderTest` → **BUILD SUCCESS**, `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`.
- `mvn -B -ntp -f core/pom.xml -DskipTests compile` → **BUILD SUCCESS** (incremental; main+test classes were fully compiled during the test run immediately prior — same reactor, no stale-class risk for this step's files).

Acceptance criteria: both satisfied.

## Findings

None blocking.

## Non-blocking observations

1. `RootProtectionModule` uses `public class` (not `final`) — consistent with `FileLoggingModule`/`DebuggingModule` precedent; `ExecutionModule` is `final`, so the codebase is mixed. No action needed.
2. `RootProtectionModule` lacks the `// SAFETY CEILINGS`-style UPPER-CASE field-group comments that `ExecutionModule` uses; fields do carry inline `//` comments. Cosmetic only.
3. `resolveProtectionMode` accepts trimmed, case-insensitive mode strings (e.g. `"dynamic_access"`) — same behavior as the `EXECUTION_MODULE_FAILURE_POLICY` precedent; plan only requires rejecting *unknown* modes, which it does.
4. `validateInputArgs` in the new builder has no try/catch wrapper — identical to `FileLoggingModuleBuilder.validateInputArgs`; consistent with the established builder pattern.
5. `RootProtectionMode` carries Javadoc although the global style rule discourages it — but `RegistryBootstrapPhase` in the same package already does, so this follows package-local convention.

## Other review passes required

No — step is approved as implemented. Downstream steps (RGP-2/3) consume `RootProtectionModule.ROOT_PROTECTION_MODE` as a String to be validated/converted to `RootProtectionMode`; worth keeping in mind at RGP-3 review that the stored value is guaranteed canonical (`STRICT_PROTECTION`/`DYNAMIC_ACCESS`) by the builder, and the no-arg defaults path (`ARE_SET=false`) also yields the canonical default.

Note: per orchestrator instruction, `STATUS.md` was NOT updated by this reviewer (orchestrator owns status transitions); verdict recorded here only.
