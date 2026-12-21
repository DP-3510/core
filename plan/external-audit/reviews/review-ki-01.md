# Review — ki-01 (Per-client HTTP fallback booleans, D12)

- step: ki-01 | stage: implementation | round: 1 | date: 2026-12-16
- verdict: **APPROVED**
- note: fresh review after prior reviewer died; spec verified against the UPDATED mid-flight policy (TRUST_EVERY_ONE default FALSE / secure opt-in).

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java` (full file)
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/ClientsModuleBuilder.java` (full file)
- `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderModule.java` (full file)
- `core/src/test/java/io/github/dp3510/core/builders/env/modules/ModulesDefaultsTest.java`
- `core/src/test/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderModuleTest.java`
- `docs/2.0.0/arguments/clients/{CUSTOM,DEFAULT,TRUST_EVERY_ONE}_HTTP_CLIENT_FALLBACK_ENABLED.md`
- `docs/2.0.0/arguments/README.md` rows 314–316; `CHANGELOG.md` lines 118–125
- `ModuleManager.getClientsModule/setClientsModule` confirmed (ModuleManager.java:175,218)
- Cross-checked all `new ClientsModule(...)` call sites in tests (NetworkRequestSenderModuleTest:123,146,169; NetworkRequestFailureClassificationTest:517; NetworkSecretsLoaderModuleTest:174,204,228)

## Acceptance criteria verification

(a) Secure-default flip — FULLY APPLIED:
- Builder `parseBoolean(...)` defaults: custom `true` (:123), default `true` (:132), trust-every-one `false` (:141).
- 10-arg ctor delegates `true, true, false` (:100–102); 11-arg ctor same (:137–139); no-arg ctor sets `true, true, false` (:46,:51,:56).
- Loader null/non-`ARE_SET` path: local defaults `true,true,false` applied when `clientsModule == null || !ARE_SET` (:30–40).
- Order preserved custom → default → trust (:46–62); SECURITY log kept on trust-every-one success (:73–74).

(b) `isClientQueued` dedup fix — CORRECT: scans the whole queued prefix by identity (:83–94), covering the edge case pairwise `!=` checks missed. Flags gate by chain entry name, dedup by instance — correct semantics.

(c) Source compat — PRESERVED: all pre-existing ctor signatures intact (10-arg :70, 11-arg :106); new 14-arg (:143) and 19-arg (:191, includes in-flight ki-04 retry params — sibling scope) added additively.

(d) Tests — PROVE the required behavior:
- `testDisabledTrustEveryOneFallbackIsSkipped` (would-succeed client never reaches Vault → clean failure)
- `testAllFallbacksDisabledFailsCleanly` (clientCount==0 → "no HTTP client is available" → clean error)
- `testUnconfiguredClientsModuleExcludesTrustEveryOneFallback` (ARE_SET flipped to false via reflection; asserts custom+default sendCount>0, trust sendCount==0)
- `testDisabledCustomFallbackIsSkipped` + `testTrustEveryOneClientIsUsedAsExplicitFallback` cover the remaining directions
- Builder tests assert all three defaults incl. `assertFalse(...TRUST_EVERY_ONE...)` (:125–127) and explicit parse (:136–149)

(e) Docs — CORRECT: trust-all page states `false` "secure default — opt-in" (:22), explains the unconfigured-module secure-defaults path; custom/default pages state `true`; README rows match; CHANGELOG `### Changed` entry (:118–125) explicitly notes the behavior change.

(f) Test execution — reviewer had no exec; orchestrator re-ran focused tests (see STATUS evidence).

## Blocking findings

None.

## Non-blocking observations

1. STATUS.md ki-01 note stale wording ("default true") — corrected by orchestrator on STATUS touch.
2. `fetchSecrets` lacks its own try/catch (enclosing `execute()` catches) — pre-existing shape, not introduced by this step.
3. `CountingHttpClient`/`FailingHttpClient` stubs duplicated test scaffolding — acceptable.

## Re-review required?

No. Orchestrator re-ran `mvn -B -ntp -f core/pom.xml test -Dtest='ModulesDefaultsTest,HttpClientBuildersTest,NetworkSecretsLoaderModuleTest,NetworkRequestSenderModuleTest,ClientsStatusCommandTest'` as final evidence.
