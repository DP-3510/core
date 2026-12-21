# Review — step E11 (round 1)

- Step: E11 — assertion-drift fixes in 4 test files (uncommitted) in `core-test-layer`
- Stage: EXECUTE / review
- Date: 2026-12-15
- Verdict: **APPROVED**

## Scope reviewed

Uncommitted diff in `/home/main/Projects/Repositories/own/sdks/core-test-layer`, limited to:

1. `core-test-layer/src/test/java/io/github/dp3510/core_test/ResponseHandlerTest.java:38` — expects `, response body [{"success":true}]` suffix.
2. `core-test-layer/src/test/java/io/github/dp3510/core_test/DocumentsRecoverTest.java:38-42` — expects 2 ids (`id-1`, `id-4`); bare array strings no longer count.
3. `core-test-layer/src/test/java/io/github/dp3510/core_test/AdditionlRequestsBuilderTest.java:33` — expects URL-encoded `endPoint=%2Fservices%2Ffetch-all`.
4. `core-test-layer/src/test/java/io/github/dp3510/core_test/OwnedEntitesRequestsBuilderTest.java:29,67` — backtick→apostrophe + trailing period in failure messages.

Other modified files in the working tree (`Command_SetterTest`, `InfrastructureConfigurationsTest`, `L1CommandSetterTest`) belong to the earlier approved step E7 and are out of this review's scope.

## Artifact under test confirmed

`core-test-layer/pom.xml` depends on `io.github.dp-3510:core` and `io.github.dp-3510:infra-plane-integration-sdk` `1.5.1-beta-01-SNAPSHOT`. All four classes under test live in **infra-plane-integration-sdk** (not core): `tools.response_handlers.ResponseHandler`, `tools.infra_plane.recovery.DocumentsRecover`, `tools.infra_plane.request_builders.{AdditionlRequestsBuilder,BaseRequestsBuilder,OwnedEntitesRequestsBuilder}`. Installed snapshot jar verified to match current sources (class strings contain `], response body [`, `URLEncoder`, and the new `doesn't have it.` messages).

## Evidence inspected

- `git diff` of the 4 files — matches the assignment exactly; no extra edits inside these files.
- Upstream sources read directly:
  - `ResponseHandler.java:46-52` — non-200 path returns `"Response status code from [" + uri + "] is [" + statusCode + "], response body [" + truncatedBody + "]."`. For the test's 500 + `{"success":true}` body the exact expected string is produced; `handle()` re-wraps via `ProcessingResult.error(LogStatus.ERROR, checkResponseStatusResult.getMessage())` (line 71) so `getMessage()` returns the same text. **Match.**
  - `DocumentsRecover.java:51-82` — `collectIds` only collects `_id` fields of **object** nodes; array elements that are bare strings are pushed but skipped (not object/array). For `{"first":{"_id":"id-1"},"list":["id-2","id-3"],"child":{"_id":"id-4"}}` result is exactly `{id-1, id-4}` (dedup via `ids.contains`). **Match.**
  - `BaseRequestsBuilder.java:41-45` — `encodeQueryParam` = `URLEncoder.encode(..., UTF_8)`; `AdditionlRequestsBuilder.java:41` appends `"?endPoint=" + encodeQueryParam(endPoint)`. `/services/fetch-all` → `%2Fservices%2Ffetch-all`; `URI.toString()` preserves percent-encoding. **Match.**
  - `OwnedEntitesRequestsBuilder.java:32,55,76,99` — messages are exactly `Can't fetch remote service config/report, cause this application doesn't have it.` Test fixtures (`newInfrastructureConfigurations(false,false)` / `(true,false)`) trigger the correct error branches. **Match.**
- Upstream change deliberateness (git history in infra-plane-integration-sdk):
  - Commit `3101274` "Hardened request building, client fallback and response handling." — diff shows the response-body suffix added to `ResponseHandler`, `encodeQueryParam`/`URLEncoder` introduced in the new `BaseRequestsBuilder`, and the backtick→apostrophe + trailing-period message rewrite in `OwnedEntitesRequestsBuilder`. Deliberate upstream hardening, not a regression being codified.
  - Commit `746867a` "Finished document id collection without recursion." — diff shows the old `collectIds` added **every value node inside arrays** as an id (`element.isValueNode() → ids.add`); the rewrite deliberately restricts id collection to object `_id` fields. The test's old expectation of 4 ids codified the unfinished `// TO FINISH` behavior; the new expectation of 2 is correct.
- Verification run (self-produced):
  `mvn -B -ntp -f core-test-layer/pom.xml test -Dtest='ResponseHandlerTest,DocumentsRecoverTest,AdditionlRequestsBuilderTest,OwnedEntitesRequestsBuilderTest'`
  → **BUILD SUCCESS, Tests run: 14, Failures: 0, Errors: 0, Skipped: 0** (surefire log shows the new messages emitted verbatim, e.g. `Response status code from [http://127.0.0.1:8443/infra-plane/test] is [500], response body [{"success":true}].`).

## Findings

None blocking. No non-blocking observations of substance; test comments added (`DocumentsRecoverTest.java:37`) accurately describe upstream semantics.

## Notes for orchestrator

- Full-suite terminal-hang failures (TerminalProcessingTest/CoreStarterTest/TerminalInputStreamTest) remain pending the separate core fix C10 — excluded from this verification as instructed; not a defect of this step.
- The other 3 modified test files in the working tree were already covered by approved step E7.
