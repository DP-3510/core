# Review — F-01 (BUG-001) NetworkSecretsLoaderModule put-result checks + rollback

- Step: F-01 (audit-remediation-b, BUG-001)
- Stage: implementation review, round 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderModule.java` (only the `putSecrets` method changed; `execute()` untouched).
- `git diff` of `core/src/test/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderModuleTest.java` (3 new tests + `FailingPutSecretManager` decorator + secret-manager restore in `@AfterEach`).
- Full read of `NetworkSecretsLoaderModule.java` (200 lines) to verify `execute()` ordering: coords `NTW_VAULT_SECRET_PATH` / `NTW_VAULT_SECRET_TOKEN` are removed at lines 191-192, strictly after `putSecretsResult.getSuccess()` gate at lines 187-189.
- `LxSecretStoreInt` interface (`core/src/main/java/io/github/dp3510/core/interfaces/environment/LxSecretStoreInt.java`) — decorator implements all 8 members correctly.
- `ModuleManager.replaceModule(Class<T>, T)` exists (ModuleManager.java:368) and `getSecretManager()` resolves via `getModule(LxSecretStoreInt.class)` (line 442-444), so the test swap is effective.
- Commands run by reviewer (own evidence):
  - `cd core && mvn -q -DskipTests compile` → BUILD SUCCESS (exit 0).
  - `mvn test -Pintegration-tests -Dtest=NetworkSecretsLoaderModuleTest` → `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS.

## Findings

No blocking findings.

Verified against acceptance criteria ("check put results; delete Vault coords only after ALL puts succeed; rollback partial writes"):

1. Every `secretManager.put` result is now checked (`putKeyStoreResult`, `putTrustStoreResult`); any failure returns `ProcessingResult.error` and propagates through `execute()`'s existing `putSecretsResult` gate — no unconditional success remains.
2. Rollback only removes what was actually stored: `remove("KEY_STORE_PWD")` runs only inside the `!putTrustStoreResult.getSuccess()` branch, i.e. after the first put reported success. First-put failure returns before any remove — confirmed by `testFirstSecretPutFailureKeepsVaultCoordinates` asserting `removeCount == 0`.
3. Rollback failure is logged via its own `ProcessingResult.error` (discarded result is the repo's normal logging idiom) and does not mask the primary put failure — correct best-effort semantics.
4. Vault coordinate deletion ordering unchanged and now correct: `execute()` deletes coords only after `putSecrets` reports success (lines 187-192).
5. No new exception paths: `putSecrets` gained the standard try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, ...)` wrapper per style.
6. Style conforms: 4-space indent, one-param-per-line signatures, single-statement `if` without braces, UPPER_SNAKE keys, English messages ending with periods, section comments. `requireText` null-check still precedes all puts, so no partial state from missing keys.
7. Test coverage matches the claim: success→coords deleted; second-put failure→rollback+coords kept; first-put failure→error+no rollback+coords kept. `FailingPutSecretManager` delegates everything except `put` on the configured key and counts `remove` calls precisely.

## Non-blocking observations

- `putSecrets` rollback is hardcoded to the two-key sequence (KEY_STORE_PWD then TRUST_STORE_PWD). Acceptable for this module — the key set is fixed by the Vault contract — but if a third secret is ever added the rollback must be generalized.
- `requireText` calls `value.asString()` twice per key (null-check then return); pre-existing pattern, unchanged by this step.
- The rollback-error log message could arguably include the rollback failure detail, but `ProcessingResult.error` already logs the store's own failure; no action needed.

## Follow-up

No further review pass required for F-01. Step can be marked APPROVED in STATUS.md by the orchestrator.
