# Review: sec-mgr-1 — eliminate foreign `LxRegistryInt` SPI under `REGISTRIES_LOCK` (round 2)

- **Step:** sec-mgr-1 (AUD-SEC-003 residual)
- **Stage:** implementation re-review, round 2
- **Date:** 2026-12-18
- **Reviewer:** independent reviewer agent (did not write the code)
- **Verdict:** **APPROVED**

## Scope of this round

Round 1 (`review-sec-mgr-1.md`) returned CHANGES_REQUESTED with one blocking
finding: `unregisterRegistry` dispatched on `registry instanceof RegistryModule`,
so a `RegistryModule` SUBCLASS with overridden `isRoot()`/`lockIfUnlocked()`
(foreign code) was routed into `applyUnregisterRegistryModule` and its SPI ran
inside `REGISTRIES_LOCK`. The r2 fix claims exact-type dispatch
(`registry.getClass() == RegistryModule.class`), zero `extends RegistryModule`
in production, an audited `ROOT_REGISTRY` cache, and two new subclass tests.

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` (uncommitted on `dev`)
- Full post-change read of `RegistryManagerModule.java` (677 lines)
- New/changed test file `core/src/test/java/io/github/dp3510/core/registry/RegistryManagerForeignSpiTest.java` (658 lines, 10 tests)
- Independent greps: `extends RegistryModule` repo-wide; `new RegistryModule(` anonymous subclasses; all `REGISTRIES_LOCK`/`isRoot()`/`getLockState()`/`getRegistryId()`/`lockIfUnlocked` occurrences
- `RegistryModule.java` declarations (`:80` non-final class; `:149-155`, `:431` non-final SPI methods)
- Prior verdict `plan/audit-remediation-c/reviews/review-sec-mgr-1.md`

## Verification of the r1 finding fix

**Finding 1 — RESOLVED.** `RegistryManagerModule.java:139` now dispatches on
`registry.getClass() == RegistryModule.class`. Exact-type guarantees no
overridden SPI: `applyUnregisterRegistryModule` (:449-474) calls
`registry.isRoot()` (:463) and `registry.lockIfUnlocked()` (:464) under
`REGISTRIES_LOCK`, but both resolve to the base implementation because
`getClass() == RegistryModule.class` excludes every subclass and anonymous
class. Every other handle — foreign `LxRegistryInt` implementations AND
`RegistryModule` subclasses — takes the two-phase path: first hold captures
the handle only (:133-145), foreign SPI (`isRoot()` :157, `getLockState()`
:160) runs between the holds with no monitor held, and
`applyUnregisterRegistryForeign` (:482-518) performs map bookkeeping plus an
identity re-verification (`current != registry` → WARNING reject :496-499)
inside the second hold. No foreign SPI remains under `REGISTRIES_LOCK` on any
dispatch path.

**Independent `extends RegistryModule` grep (reviewer-run):** the only match
repo-wide is the test helper `BlockingRegistryModuleSubclass`
(`RegistryManagerForeignSpiTest.java:608`). Zero production subclasses. Three
anonymous `RegistryModule` subclasses exist in tests
(`ModuleManagerRuntimeTest.java:229`, `RegistryBootstrapModuleTest.java:354`,
`RegistryBootstrapProtectionModeTest.java:156`); verified none is ever passed
to `unregisterRegistry` — the throwing-store case fails at `registerRegistry`
(asserted `assertNull`), and the bootstrap cases only override `requestLock()`,
which the manager never invokes. Even if they were unregistered they would
take the correct foreign path.

**ROOT_REGISTRY cache audit (reviewer-verified):** `ROOT_REGISTRY`/
`ROOT_REGISTRY_ID` (:52-53) are written only in `applyRegisterRegistry`
(:434-437, inside the register hold) and cleared only in `clearRegisteredRoot`
(:523-530) called from both unregister paths (:471, :515). `REGISTRIES` is a
private `LinkedHashMap` with no other mutators, so no stale-cache path exists.
`getRootRegistry()` (:229-242) returns the cached reference under the lock —
no foreign call. `ROOT_REGISTRY_ID` mirrors the map key, so
`clearRegisteredRoot`'s `registryId.equals(...)` needs no `getRegistryId()`
call. Cache lifecycle is sound.

**Comment accuracy:** the rewritten header (:22-35) now correctly states the
exact-type rule and the two-path contract; the inline comments at :122-130,
:148-156, :442-448, :476-481 accurately describe dispatch, the sampled-SPI
window, and the identity re-check.

## Test quality

The two new tests are non-vacuous:

- `testRegistryModuleSubclassBlockingIsRootDoesNotParkManagerOperations`
  (:235-266): a `BlockingRegistryModuleSubclass` whose overridden `isRoot()`
  parks on a latch is registered, then unregistered on a worker thread. The
  test asserts the block is *entered* (:249) and that
  `getRegistryIds()`/`getRegistry()`/`registerRegistry()`/`completeBootstrap()`
  all complete while the override is parked (:251-254). Under the old
  `instanceof` dispatch the override would run inside `REGISTRIES_LOCK` and
  every one of those manager calls would deadlock — the test genuinely
  discriminates the fix.
- `testRegistryModuleSubclassRootUnregisterUsesTwoPhaseGate` (:269-284):
  exercises the foreign-path root gate end-to-end for a subclass (root flag
  cached at register, `getRootRegistry()` returns it, post-COMPLETED
  unregister succeeds via the sampled `getLockState()` = UNLOCKED, cache
  cleared).

## Commands run by reviewer (this round)

- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryManagerForeignSpiTest,RegistryManagerModuleTest,RegistryModuleTest,RegistryReadAuthorizationTest' -DfailIfNoTests=false` → **BUILD SUCCESS, Tests run: 38, Failures: 0, Errors: 0**
- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryConcurrencyTest,RegistryManagerForeignSpiTest,RegistryManagerModuleTest' -Dtest.excluded.groups='' -DfailIfNoTests=false` → **BUILD SUCCESS, Tests run: 27, Failures: 0, Errors: 0** (includes all `RegistryConcurrencyTest` concurrency-tagged tests, excluded by default pom config)
- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest,ModuleManagerRuntimeTest' -DfailIfNoTests=false` → **BUILD SUCCESS, Tests run: 16, Failures: 0, Errors: 0** (covers the anonymous-subclass registration paths through the new `ROOT_REGISTRY` cache)

**Reviewer-run total: 81 tests, 0 failures.**

## New-issue sweep (r2 delta)

- Two-phase unregister races: concurrent unregister of the same foreign id →
  loser gets `ERROR "unknown"` at the second hold (same observable contract as
  the old single-hold path). Unregister+register swap → new WARNING
  `"changed while its unregistration was evaluated"` (:497) — strictly safer,
  already noted as r1 observation O-2.
- Foreign root unregistered via the two-phase path is removed while left
  UNLOCKED (no `lockIfUnlocked` consume) — a deliberate consequence of
  non-atomic foreign semantics, documented at :501-506; foreign registries'
  own lock transitions never synchronized on `REGISTRIES_LOCK` anyway.
  Non-blocking.
- `registerRegistry` now samples `isRoot()` once pre-lock (:97) and reuses it
  for the gate, the cache write, and the event detail — consistent because
  the root flag is contractually stable (`LxRegistryInt`); the assumption is
  now load-bearing and is documented in the field comment (:45-51). A
  misbehaving foreign registry whose `isRoot()` mutates post-registration
  could desynchronize the cache — same exposure the old `findRootRegistry()`
  scan had per-call; acceptable residual, worth an `LxRegistryInt` javadoc
  note (carried over from r1 residual risks).
- BC: no public signature changes — only private methods/fields touched;
  `applyUnregisterRegistry` renamed to `applyUnregisterRegistryModule`
  (private). japicmp-safe.
- Style: parameter-per-line, no lambdas/streams/`var`, `DeferredResult`
  discipline preserved (all `ProcessingResult` construction still post-lock),
  section comments intact.

## Non-blocking observations

- **N-1.** Subclassed `RegistryModule` roots unregistered post-COMPLETED keep
  UNLOCKED state after removal (foreign path cannot atomically consume the
  unlock). Only reachable via subclass/foreign handles; documented residual.
- **N-2.** `isRoot()` stability remains a contractual assumption now backing
  both the register gate and the `ROOT_REGISTRY` cache; suggest a one-line
  note in `LxRegistryInt` documentation at docs-sync time.
- **N-3.** Carried from r1 O-1: the blocking-SPI tests would hang rather than
  fail cleanly on the pre-fix code (no `@Timeout`); they do discriminate the
  fix, so cosmetic only.

## Conclusion

The r1 blocking finding is fully resolved by exact-type dispatch; the claimed
fixes are verified independently (grep, full-file lock audit, cache lifecycle
trace). All reviewer-run tests green (81 tests, 0 failures). **APPROVED.** No
further review pass required for this step.
