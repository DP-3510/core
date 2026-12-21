# Review — RGP-3a (completeBootstrap mode resolution + latch)

- Step id: RGP-3a (first half of step RGP-3; `issueRootUnlockToken` retarget is RGP-3b, out of scope)
- Stage: implementation · Review round: r1 · Date: 2026-12-17
- Reviewer: independent subagent review
- Verdict: **APPROVED**

## Evidence inspected

- Plan: `plan/core-2-0-stage-1/sections/03-root-protection-core-output.md` §2 D1 (ordering spec lines 83–91), §6 step RGP-3 (lines 335–347).
- Diff: `git diff core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java` — imports (`RootProtectionMode`, `RootProtectionModule`), new ordering block inside `completeBootstrap()` (lines 137–146), new private `resolveProtectionMode()` (lines 195–212), comment block (lines 116–126). No other hunks; `issueRootUnlockToken()` (lines 169–183) byte-identical to HEAD — retarget correctly deferred to RGP-3b.
- `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` — `selectProtectionMode` impl-only (lines 224–242), `applySelectProtectionMode` latch rules (lines 414–436): COMPLETED → WARNING reject; same-mode → idempotent INFO; different-mode → WARNING reject; first selection latches under `REGISTRIES_LOCK` via DeferredResult (T-0002 preserved). `getProtectionMode()` on `LxRegistryManagerInt:120`; `selectProtectionMode` confirmed absent from the interface.
- `core/src/main/java/io/github/dp3510/core/modules/RootProtectionModule.java` — config fields/defaults per RGP-1.
- `ModuleManager.getModule(Class)` → `registry().getModule(type)` (ModuleManager.java:345) — typed fetch used by `resolveProtectionMode`.
- `CoreStarterModule.java:160,275` — both `completeBootstrap()` call sites funnel through the new ordering; call sites unchanged (no diff), consistent with the plan ("only if call-site comments/ordering need updates").
- New test `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapProtectionModeTest.java` (6 tests, `@Tag("integration")`).
- Migrated tests in `RegistryBootstrapModuleTest.java` — two hunks only (import + two test bodies); these are the RGP-4a-intended fallout owned by RGP-3a per `review-rgp-4a.md`/STATUS.md.
- Commands run by this reviewer:
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` → BUILD SUCCESS.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest,CoreStarterBootstrapErrorTest,CoreStarterSeededModulesTest,RootProtectionModeLatchTest' -Dtest.excluded.groups=` → **Tests run: 35, Failures: 0, Errors: 0** (RegistryBootstrapModuleTest 12, RegistryBootstrapProtectionModeTest 6, RootProtectionModeLatchTest 7, CoreStarterBootstrapErrorTest 3, CoreStarterSeededModulesTest 7). BUILD SUCCESS.

## Acceptance criteria check (plan §6 RGP-3, RGP-3a half)

- Mode resolved from `RootProtectionModule`, absent → `STRICT_PROTECTION` fail-safe: confirmed (`resolveProtectionMode` lines 199–200; test `testCompleteBootstrapLatchesStrictProtectionByDefault`).
- Unparseable stored value → ERROR, never silent: confirmed (`RootProtectionMode.valueOf` IllegalArgumentException → `ProcessingResult.error(ERROR)` lines 202–207; test `testCompleteBootstrapRejectsUnresolvableConfiguredMode` asserts ERROR + phase IN_PROGRESS + mode unlatched).
- Latch BEFORE `requestLock`/phase flip; LOCK-before-COMPLETED invariant preserved: confirmed — order at lines 140–152 is resolve → `selectProtectionMode` → `requestLock` → `registryManager.completeBootstrap()`; existing ur-04 coverage green (RegistryBootstrapModuleTest 12/12).
- Impl-only selection via cast, same trust model as `issueUnlockToken`: confirmed — `instanceof RegistryManagerModule` guard (line 137) then cast (line 144); method not on `LxRegistryManagerInt`.
- Failed bootstrap retryable: latch failure returns before any state change; lock failure leaves mode latched + phase IN_PROGRESS; same-mode reselect idempotent; post-COMPLETED reselect rejected — all proven by `testFailedBootstrapKeepsModeRetryableAndSecondCompletionDoesNotReselect`.
- Env path both directions: `ROOT_PROTECTION_MODE=DYNAMIC_ACCESS`/`STRICT_PROTECTION` via `CoreBootstrapModule.builder().property(...)` latch correctly (tests at lines 110–144) — confirms `ModuleBuilderControllerModule` wiring (key `root-protection-module`, entry line 339) feeds `ModuleManager.getModule`.
- `issueRootUnlockToken` untouched: confirmed by diff.
- Test migrations preserve intent: ur-03 test still asserts bootstrap-window root mutation succeeds — now via the only authorized path (`issueRootUnlockToken` + `mutateUnlocked(token, batch)`); ur-04 test still asserts unlock→mutate→re-lock, plus an `exists()` assertion. Intent preserved; comments correctly attribute the change to rgp-4a.

## Findings

None blocking.

## Non-blocking observations

1. `resolveProtectionMode` does not consult `ARE_SET`; a manually placed no-arg `RootProtectionModule` still resolves `STRICT_PROTECTION` (its own default), so behavior is correct regardless.
2. A `null` `ROOT_PROTECTION_MODE` would surface as EXCEPTION (NPE caught by outer catch) rather than the ERROR branch — still a hard failure, acceptable.
3. `CoreStarterModule` discards `completeBootstrap()` results at both call sites (pre-existing pattern). A mode-resolution failure would now leave phase IN_PROGRESS while bootstrap reports success — but this is reachable only via a manually placed invalid module (the env builder validates), and lock failure had the identical discard semantics before this step. No regression.
4. On double `completeBootstrap()`, the WARNING now originates from the mode-selection rejection ("already COMPLETED") rather than the phase flip's own WARNING — status contract (ur-03 double-completion → WARNING) preserved; message text changed. Covered by green tests.
5. STATUS.md was intentionally not updated by this reviewer per the orchestrator's explicit instruction ("Do NOT edit STATUS.md"); orchestrator should record the verdict.

## Follow-up

No further review pass required for RGP-3a. RGP-3b (issueRootUnlockToken retarget to Planner B issuance API) remains gated on the token contract (ASSUMPTION-B5).
