# Review — RGP-4a (round 1)

- Step: RGP-4a — Root mutation bypass closure (batch-window gate)
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent subagent (not the implementer)

## Verdict: APPROVED

## Evidence inspected

Diffs read in full:

- `git diff core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` — the only production file touched by this step.
- `git diff core/src/test/java/io/github/dp3510/core/registry/RegistryModuleTest.java` and `.../RegistryProtectionTest.java` — test updates.
- `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java:185-294` — inspected the two failing tests to confirm the claimed out-of-domain fallout.

Plan references: `plan/core-2-0-stage-1/sections/03-root-protection-core-output.md` §2 D3 item 1, §6 step RGP-4a (lines 349-361), §7 test expectations.

Commands run by this reviewer (all from repo root):

- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryProtectionTest,RegistryModuleTest,RegistryOperationEventTest'` → **BUILD SUCCESS**, Tests run: 31, Failures: 0, Errors: 0 (RegistryOperationEventTest 10/10, RegistryModuleTest 11/11, RegistryProtectionTest 10/10). Matches implementer claim exactly.
- `mvn -B -ntp -f core/pom.xml -DskipTests compile` → **BUILD SUCCESS** ("Nothing to compile - all classes are up to date" — incremental, no `clean` used).
- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryBootstrapModuleTest' -Dtest.excluded.groups='slow,concurrency'` → Tests run: 12, **Failures: 2** — `testBootstrapWindowAllowsRegistrationsAndPostBootstrapGatesActivate:195` and `testBootstrapCompletionLocksRootRegistry:288`, both `expected: <true> but was: <false>` on direct `rootRegistry.register(...)` calls against an UNLOCKED root. Confirms the implementer's claimed out-of-domain fallout is real and is exactly the intended semantic change (these tests rely on UNLOCKED-persistence; routed to RGP-3). The class is `@Tag("integration")` and excluded by the default `test.excluded.groups`, so it does not affect the step's verification gate.

## Acceptance criteria check (vs §6 RGP-4a)

- **Guard before LOCK_STATE check in all six bodies** — CONFIRMED. `git diff` shows the identical `if (this.ROOT && !this.IN_PRIVILEGED_BATCH) { result.reject(LogStatus.WARNING, ...); return; }` block inserted as the first statement in `applyTypedRegister` (~:974), `applyTypedReplace` (~:1021), `applyTypedRemove` (~:1062), `applyKeyedRegister` (~:1114), `applyKeyedReplace` (~:1159), `applyKeyedRemove` (~:1197) — each immediately before the `LOCK_STATE == LOCKED` check. `grep` confirms exactly six `rejects direct entry mutation` sites and six `private void apply*` entry bodies; no seventh mutation body exists. `applyMutation` (:887) is only the op dispatcher reached inside the privileged window.
- **Flag set after token validation, cleared on ALL exits** — CONFIRMED. In `applyUnlockedBatch` (:788-866): root token validation `isUnlockTokenApplicable` runs at :793-801 and both rejection paths `return` before the flag is ever set. `IN_PRIVILEGED_BATCH = true` at :816 (after snapshots, inside the same `MUTATION_LOCK` hold), wrapped by `try`/`catch (Throwable)`/`finally { IN_PRIVILEGED_BATCH = false; }` at :863-865 — the `finally` covers success, op-rejection early `return` at :843, rollback path, `Error` rethrow at :859, and exception reject at :861. No exit path can leave the flag set.
- **Non-root unaffected** — CONFIRMED. Guard is `this.ROOT && !this.IN_PRIVILEGED_BATCH`; non-root registries never enter the guard. The flag is also set/cleared for non-root batches but is never read for them — harmless.
- **No signature changes** — CONFIRMED. Diff adds one private field, one comment block, six guard blocks, one `finally`. `requestUnlock(RegistryUnlockToken)`/`mutateUnlocked(RegistryUnlockToken, batch)` signatures unchanged, as required (token-type migration is RGP-4b).
- **Concurrency safety** — VERIFIED independently: every public entry point and `mutateUnlocked` synchronize on `MUTATION_LOCK` (23 `synchronized (this.MUTATION_LOCK)` sites; `applyUnlockedBatch` invoked inside the lock at ~:257). `IN_PRIVILEGED_BATCH` is only read/written under that monitor, so a concurrent direct `register` during a batch blocks until the flag is cleared — the flag cannot authorize a foreign-thread mutation. The flag comment (:59) documents this.
- **Tests updated per plan** — CONFIRMED. `RegistryModuleTest.testKeyedEntryLifecycle` now drives root mutations through `mutateUnlocked(token, batch)`; `RegistryProtectionTest` adds `testUnlockedRootRejectsDirectEntryMutation` covering all six direct entry points (WARNING + "rejects direct entry mutation" message asserted, distinguishing the new gate from the LOCKED gate), batch success, failed-batch all-or-nothing + window-closed, and exception-exit flag clearing. The concurrency test comment was updated to reflect the new gate. Style of test changes matches file conventions.
- **Style conformance** — CONFIRMED. House pattern followed: WARNING `ProcessingResult` rejection via `result.reject`, English sentence with period, values in brackets, braces on multi-statement if (reject + return), comment section header extended, field under `// VARIABLES`. No Javadoc/Lombok/streams/lambdas introduced. `clearForTests` bypass remains — explicitly an accepted limitation per plan §2 D3 item 5.

## Findings

None blocking.

## Non-blocking observations

1. The guard rejection message does not name the required call with token argument detail, but it is precise enough ("root mutations require mutateUnlocked(token, batch)") and matches the plan's suggested wording.
2. `IN_PRIVILEGED_BATCH` is a plain `boolean` (not volatile) — correct, since all access is under `MUTATION_LOCK`; documented in the class comment.
3. Out-of-domain fallout verified real (see evidence): 2 integration-tagged `RegistryBootstrapModuleTest` failures relying on UNLOCKED-persistence — routed to RGP-3 per implementer note; not a defect of this step since the plan explicitly changes that semantic and RGP-3 owns bootstrap-window test migration.

## Another review pass required?

No — no changes requested.
