# Review: hard-D — Vault secret-wipe gap fix + exception-echo trust boundary

**Verdict: PASS** — the wipe fix is correct and pinned by a flipped assertion; the document-only resolution of B-EXCEPTION-ECHO is sound and honestly documented. Both claims verified against source and test runs.

## Scope reviewed

- `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapterModule.java` (fetchSecrets :55-106)
- `core/src/test/java/io/github/dp3510/core/tools/adapters/VaultServerAdapterErrorPathTest.java` (assertWiped :122-129, flipped pin :81)
- `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java` (TRUST BOUNDARY comment :48-57, classifyFailure contract comment :473-477 — hard-D edits are comments only)
- `docs/core/secrets-management.md` (:45-54 trust-boundary paragraph)
- `docs/operations/known-issues.md` (:118-122 verbatim-echo bullet)
- Cross-checked: `ProcessingResult.java` (:127-128, :243-267), `NetworkRequestFailureClassificationTest.java` (:165), `sanitizeUri`/`scrubRawUri` (:772-849).

Note: the worktree diff vs HEAD for `NetworkRequestSenderModule.java` also contains sibling-lane behavioral changes (`UnresolvedAddressException` → `DNS_RESOLVE` inference, `hasUnresolvedAddressCause`) that are NOT hard-D's — hard-D's own edits in that file are the two comment blocks only, as claimed.

## Claim 1 — B-VAULT-SECRET-WIPE-GAP FIXED: VERIFIED

`git diff HEAD` on `VaultServerAdapterModule.java` shows exactly the claimed change: previously both `secretManager.get()` calls ran before either local was assigned (`secretPathResult`/`secretTokenResult` fetched together, then both ternaries); now `secretPath = ...getData()` (:63) executes immediately after the first `get()` returns, and `secretToken = ...` (:66) after the second.

Checklist answers:

- **Both locals assigned immediately post-get?** Yes — :62-63 and :65-66 are sequential assign-right-after-get inside the try.
- **finally covers ALL paths incl. Error between gets?** Yes. `finally` (:101-106) runs on every exit — normal return, `catch (Exception)`, and any `Error`/`Throwable` escaping the Exception-only catch. If the second `get()` throws, `secretPath` is already non-null → `Arrays.fill(secretPath, '\0')` executes. If the first `get()` throws, both locals are null → null-guards skip. Correct.
- **New String retention of secret material?** None introduced. Pre-existing `new String(secretPath)` (:75) and `new String(secretToken)` (:81) create immutable Strings that survive the wipe — unchanged by this diff and already covered by the documented "Secret material in immutable strings" known issue (known-issues.md:124-129). `currentUri` likewise. No regression.
- **char[] hygiene preserved?** Yes — no `.toString()` on the arrays, no concatenation before wipe; the only copies are the two `new String(...)` conversions feeding the request, which is the documented residual.
- **Test pin:** `assertWiped` (:122-129) iterates the whole array asserting every char == `'\0'` — a real zeroed-chars proof, strictly stronger than the old `assertNotWiped` single-char pin. Same failure injection retained: `ErrorThrowingSecretStore.get` returns the tracked `pathChars` array on call 1 and throws `StackOverflowError("secret-store-error")` on call 2 (:156-166); the test asserts the Error escapes (:78-79), that the path was fetched first (:80), and that `pathChars` is fully wiped (:81). Because the store hands out the live array, the wipe is observable — the pin genuinely exercises the fixed path.

Minor coverage note (non-blocking): on the store-Error path only ONE secret exists (token get throws before returning), so "both secrets wiped" is not literally pinned anywhere — the transport-Error test (:89-104) fetches both secrets but asserts no wipe. The finally block covers both by inspection; a two-array wipe assertion on the transport-Error path would close the pin gap if desired.

## Claim 2 — B-EXCEPTION-ECHO document-only: VERIFIED, rationale endorsed

Sink-exposure claim confirmed in code:

- Per-attempt results ARE quiet: `classifyFailure` builds via `ProcessingResult.errorWithoutOutput` (:534-535, :488, :538); `outputSuppressed=true` returns before `emitLogEvent()` (ProcessingResult.java:127-128).
- `toFinalResult` (:624-640) promotes the last attempt via the EMITTING `ProcessingResult.error(...)` (:633/:635) → `emitLogEvent()` → console/file sinks. The consolidated message embeds `deepestCause.getMessage()`/`matched.getMessage()` verbatim (classifyFailure :523/:527).
- Only `[target]` is sanitized: `sanitizeUri` (:772-810) + `scrubRawUri` (:812-849), with the Vault path replaced by `/***` when the `X-Vault-Token` header is present (:319-321, :63-64).
- The verbatim echo is a pinned contract: `NetworkRequestFailureClassificationTest.java:165` asserts `"Remote cause [ConnectException: Connection refused]"`.

Judgment on document-only: **endorsed.** The rationale is sound — (a) scrubbing arbitrary exception `getMessage()` text cannot be exhaustive since any string can carry secret material; (b) the echo is deliberate, tested §1.3 contract; (c) core's own managed secrets do not enter these messages (the token travels as a header, never in the message; the path is redacted from the target). The residual exposure is third-party/peer-controlled exception text, which the new TRUST BOUNDARY comment (:48-57), the classifyFailure pointer (:473-477), secrets-management.md:45-54, and known-issues.md:118-122 all correctly describe as untrusted log content. One honest caveat: a JDK/third-party exception whose message embeds the raw request URI could theoretically carry the Vault path coordinate into logs — the docs' "untrusted log content" framing covers this, and no better fix exists short of breaking the pinned contract.

## Docs accuracy — PASS

- secrets-management.md:45-54 accurately states: verbatim deepest-cause echo, emission to console/file sinks, only-target sanitization with the `/***` marker, consumer/peer-controlled text, core's own secrets absent, untrusted-content treatment. Matches code exactly.
- known-issues.md:118-122 bullet is accurate and cross-links the trust-boundary paragraph.

## Verification runs (this review)

- `mvn -B -ntp -f core/pom.xml test -Dtest='*Vault*,*Network*,*Secret*'` → **BUILD SUCCESS, Tests run: 110, Failures: 0, Errors: 0** (matches implementer's claim; VaultServerAdapterErrorPathTest 3/3 incl. the new wipe assertion).
- `mvn -B -ntp -f core/pom.xml test` (full suite, single run, no retries needed) → **BUILD SUCCESS, Tests run: 1211, Failures: 0, Errors: 0, Skipped: 0** (~51 s). No sibling classloader noise, no perf flake this run.

## Findings summary

1. No blocking findings. Wipe fix verified correct on all throwable paths; test pin proves full-array zeroing on the Error path.
2. Non-blocking: no test pins BOTH secret arrays wiped on the transport-Error path (only the single fetched array on the store-Error path). Optional hardening.
3. Non-blocking: `NetworkRequestSenderModule.java` worktree diff includes sibling-lane DNS_RESOLVE changes unrelated to hard-D; hard-D's edits are comments only as claimed — reviewers merging lanes should not attribute the behavioral diff to hard-D.
