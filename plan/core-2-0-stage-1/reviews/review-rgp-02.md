# Review — RGP-2 (round 1)

- Step: RGP-2 — Mode latch in RegistryManagerModule + issuance-permission query
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent subagent (not the implementer)

## Verdict: APPROVED

## Evidence inspected

Files read in full / diffed independently (`git diff HEAD` on `dev`):

- `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` — +95 lines: `volatile RootProtectionMode PROTECTION_MODE` field (`:36`), `selectProtectionMode` (`:217-241`), `getProtectionMode` (`:244-252`), `isRootTokenIssuancePermitted` (`:259-273`), lock-guarded `applySelectProtectionMode` (`:414-435`).
- `core/src/main/java/io/github/dp3510/core/interfaces/registry/LxRegistryManagerInt.java` — `getProtectionMode()` added at end of interface (`:113-120`), `RootProtectionMode` resolves same-package, no import needed.
- `core/src/main/java/io/github/dp3510/core/registry/RegistryOperationKind.java` — `PROTECTION_MODE_SELECTED` appended after `UNLOCK_TOKEN_ISSUED`.
- `core/src/test/java/io/github/dp3510/core/registry/RootProtectionModeLatchTest.java` (new, 124 lines, 7 tests) — read in full.
- `interfaces/registry/RegistryBootstrapPhase.java` — confirmed enum has exactly `IN_PROGRESS`/`COMPLETED`, so the COMPLETED-check is equivalent to the spec's IN_PROGRESS-only rule.
- `RegistryManagerModule.java` header comment + `DeferredResult`/`toOperationResult`/`rejectOperation`/`failOperation` helpers (`:450-560`) — confirmed the established post-lock emission pattern is reused unchanged.

Plan conformance vs `sections/03-root-protection-core-output.md` §2 D1/D2 + §6 Step RGP-2:

- `PROTECTION_MODE` is `volatile`, null until latched — matches D1.
- `selectProtectionMode` is impl-only (absent from `LxRegistryManagerInt`) — matches D1 trust model (same as `issueUnlockToken`).
- Latch rules verified in `applySelectProtectionMode`: COMPLETED → WARNING reject (covers "IN_PROGRESS-only" since the enum has two values); latched same-mode → INFO idempotent success; latched different-mode → WARNING reject; first selection stores mode — all four rules exactly as specified, including post-COMPLETED rejection of even same-mode/never-selected modes.
- No `ProcessingResult` constructed inside `REGISTRIES_LOCK`: the lock body only fills `DeferredResult`; `toOperationResult`/`rejectOperation`/`failOperation` run after release — T-0002 preserved.
- `isRootTokenIssuancePermitted()` matrix matches D2 exactly: `IN_PROGRESS → true` (covers pre-latch null mode); `COMPLETED && DYNAMIC_ACCESS → true`; `COMPLETED && STRICT/null → false`. Phase read under `REGISTRIES_LOCK`, mode read via volatile — correct happens-before.
- `getProtectionMode()` on the interface is a pure read contract; `@Override` present; sole implementer is `RegistryManagerModule` (grep-verified), so no other class breaks.
- Event kind `PROTECTION_MODE_SELECTED` emitted via existing `toOperationResult` path with `detail = mode.name()` — no secrets/payloads, one event per outcome.
- Touches stayed in domain: the step's diff is confined to the three declared files + the new test. Other dirty files in `git status` belong to sibling steps (RGP-1, RGP-4a, CORE-1, SEC/TOK) — no scope creep in this step.

Commands run by this reviewer (own evidence):

- `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryManagerModuleTest,RootProtectionModeLatchTest'` → **BUILD SUCCESS**, `Tests run: 14, Failures: 0, Errors: 0` (7 + 7 — matches implementer claim).
- `mvn -B -ntp -f core/pom.xml -DskipTests compile` → **BUILD SUCCESS**.

## Findings

None blocking.

## Non-blocking observations

1. `LxRegistryManagerInt.getProtectionMode()` Javadoc says the mode is `null` "while the bootstrap phase is IN_PROGRESS and no mode has been selected yet" — it is also `null` after COMPLETED if selection never happened (an edge reachable only if `completeBootstrap()` runs without the RGP-3 orchestration). Harmless imprecision; a future docs touch-up could clarify.
2. `applySelectProtectionMode` rejects on `BOOTSTRAP_PHASE == COMPLETED` rather than explicitly checking `== IN_PROGRESS`; equivalent today because the enum has only two values, but a future third phase would silently become selectable. Acceptable as-is.
3. The known out-of-scope `RegistryBootstrapModuleTest` failures (2 tests, sibling RGP-4a `IN_PRIVILEGED_BATCH` interaction) were not re-run here per the assignment note; they are routed to RGP-3 and do not affect this step's acceptance criteria (which name `RegistryManagerModuleTest` + the new latch test).

## Follow-up review

Not required — no changes requested.
