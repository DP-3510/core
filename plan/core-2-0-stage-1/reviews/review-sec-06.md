# Verification — SEC-06 (test-suite migration sweep + full verification)

- Step: SEC-06 (tests stage, spec sections/02-security-token-infra.md §3 ~lines 406-419)
- Agent: e1a5a0f7 (verification-only; no source edits)
- Date: 2026-12-17
- Verdict: **VERIFIED**

## 1. Grep sweep — clean

`grep -rn "RegistryUnlockToken\|issueUnlockToken" src/main src/test` → 11 matches, **all** `RegistryUnlockTokenTypeModule` (mandated new class) or its `TYPE_ID` usage. Zero legacy references:

- `security/RegistryUnlockTokenTypeModule.java:38,47` — class + ctor
- `core/RegistryBootstrapModule.java:21,370,372,395` — import, `requireTokenType(TYPE_ID)`, `registerTokenType`, `issueToken(TYPE_ID, ROOT_UNLOCK_TOKEN_OWNER, scope)`
- `registry/RegistryManagerModule.java:282` — comment reference
- `registry/RegistryTokenAuthorizationTest.java:18,50,57,71,73,80,88,91` — new-module usages

## 2. `mvn -B -ntp clean verify` — GREEN

**Tests run: 1364, Failures: 0, Errors: 0, Skipped: 0** — BUILD SUCCESS (~1 min). Includes jacoco, jar, cyclonedx BOM, japicmp baseline compare vs `HEAD~1`.

## 3. `mvn -B -ntp test -Pconcurrency-tests` — GREEN

**Tests run: 1406, Failures: 0, Errors: 0, Skipped: 0** — BUILD SUCCESS. Full concurrency profile.

## 4. Sanity subsets

- Default profile `-Dtest='RegistryProtectionTest,RegistryConcurrencyTest,RegistryOperationEventTest,RegistryBootstrapModuleTest,RegistryTokenAuthorizationTest'` → 26 tests green, but tag-excluded classes silently skipped (expected: `test.excluded.groups=slow,concurrency,integration` at pom.xml:53).
- Profile-corrected `-Pconcurrency-tests` rerun → **33 tests, 0 failures** incl. `RegistryConcurrencyTest` 7/7.
- `-Pintegration-tests -Dtest='RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest,RootProtectionModeLatchTest'` → **28 tests, 0 failures** (RootProtectionModeLatchTest 7, RegistryBootstrapModuleTest 15, RegistryBootstrapProtectionModeTest 6).

## Issues

None blocking. Note: literal spec sanity command silently skips tag-excluded classes under default profile — profile-corrected runs above provide complete coverage.

## Evidence logs

`/tmp/sec06-conc.log`, `/tmp/sec06-sanity1.log`, `/tmp/sec06-sanity1b.log`, `/tmp/sec06-sanity2.log` (ephemeral).
