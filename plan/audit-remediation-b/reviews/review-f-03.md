# Review — F-03 (SEC-001): trust-all HTTP client production guard

- Step: F-03, stage implementation, review round 1, 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java`,
  `builders/env/modules/ClientsModuleBuilder.java`, `builders/clients/TrustEveryOneHttpClientBuilder.java`,
  tests `HttpClientBuildersTest` + `ModulesDefaultsTest`, and all touched `docs/` files.
- Full reads of `TrustEveryOneHttpClientBuilder.java`, `ModuleBuilderControllerModule.java`
  (`buildHttpClient`/`checkHttpClientBuildEnabled`/`tryToBuildHttpClient`, lines 479–574),
  `CoreStarterModule.java` lines 195–219.
- Grep: no production-environment indicator exists in `core/src/main/java`
  (no `isProduction`/`APP_ENV`/`NODE_ENV`/profile checks) — the "refuse in every env" claim is accurate.
- Grep: `getTrustEveryOneHttpClient()` is only populated via `placeHttpClient` from the
  builder path — no bypass around `TrustEveryOneHttpClientBuilder`.
- Independent test run (evidence produced by reviewer):
  `cd core && mvn -q -o test -Dtest='HttpClientBuildersTest,ModulesDefaultsTest,ModulesNegativePathsTest' -DfailIfNoTests=false`
  → `HttpClientBuildersTest` 8/8, `ModulesDefaultsTest` 16/16, `ModulesNegativePathsTest` 15/15 — all green
  (surefire-reports, 0 failures/errors). Log confirmed the `[SECURITY]` refusal message fires.

## Acceptance criteria check

- **Feature KEPT, never removed**: PASS. Client still builds when BOTH
  `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` AND `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true`;
  `testTrustEveryOneHttpClientUsesConfiguredTlsVersionAndDisablesHostnameVerification` proves the
  happy path end-to-end.
- **Double opt-in / refuses without both**: PASS. `TrustEveryOneHttpClientBuilder.build()` lines 33–35
  returns `ProcessingResult.error(LogStatus.SECURITY, ...)` when `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`
  is false, after the existing `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` gate. Default for both flags is `false`,
  so an unconfigured deployment is unaffected.
- **Refusal is SECURITY status**: PASS — `LogStatus.SECURITY`, message names both env vars and warns
  against production use.
- **Env parsing follows house pattern**: PASS — `environment.parseBoolean("TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE", false)`
  added in `ClientsModuleBuilder` alongside siblings, result included in the all-`getSuccess()` check and
  passed to the full constructor. `ModulesDefaultsTest.testClientsModuleParsesTrustEveryOneHttpClientOverride`
  covers parse=true.
- **Ctor delegation doesn't break call sites**: PASS. Old 19-arg ctor delegates with
  `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=false` (secure default); new 20-arg overload delegates to the
  23-arg full ctor. All 25 `new ClientsModule(` call sites (tests + builder) still compile — proven by
  the green targeted test run which exercises several of them.
- **Docs truthful**: PASS. New `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md` variable page added and indexed
  in both READMEs; `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md`, `docs/core/http-clients.md`,
  `docs/core/network/HttpClients.md`, `docs/2.0.0/components/HttpClients.md`,
  `docs/operations/known-issues.md`, `docs/reference/configuration/README.md` all consistently describe
  the double opt-in and the every-environment refusal.

## Findings

Blocking: none.

Non-blocking observations:

1. `ClientsModuleBuilder.java` and `ClientsModule.java` diffs interleave F-02 work
   (`HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`, `HTTP_BODY_READER_POOL_SIZE`,
   `DEFAULT_HTTP_BODY_READER_POOL_SIZE`) with F-03 changes. This is sibling-step work in shared files,
   not F-03 scope creep — flagged only so the orchestrator attributes the hunks correctly at commit time.
2. `CoreStarterModule` (line 208–215) treats a trust-every-one build failure as bootstrap-fatal.
   With `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` and the override missing, core startup now fails hard —
   this is the intended guard semantics (insecure config must not silently proceed), consistent with how
   any other configured-client build failure already behaved. Worth a line in release notes, not a code change.
3. `ClientsStatusCommand` does not display `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`; it also omits other
   flags (e.g. fallback flags), so this matches existing coverage — optional follow-up only.
4. `ClientsModule.java` still lacks a trailing newline (`\ No newline at end of file`) — pre-existing,
   not introduced by this step.

## Verification notes

- The known tree-wide `mvn compile` breakage (CORE-3 `emitManagementResult` in
  `RegistryBootstrapModule`, plus in-flight F-02 edits in `NetworkRequestSenderModule`) did not block
  this review: the targeted `mvn test` run compiled the needed classes and ran green on the first attempt;
  no retry was needed.

## Another review pass required?

No — unless the orchestrator requests changes for the non-blocking observations above.
