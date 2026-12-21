# Review — mat-09b (mat-08 deferred partials: loaders/adapters/secrets paths)

- **Verdict: APPROVED** (two minor documentation nits noted below; neither blocks)
- Reviewer: independent review subagent, 2026-12-16
- Spec: `plan/external-audit/research/mat-09-decomposition.md` mat-09b (L98-128)
- Implementer claims re-verified: all 4 files read in full, production code cross-checked, `mvn test-compile` + targeted `mvn test` independently re-run.

## 1. Test quality — non-vacuous, ki-legs prove the claimed behavior

### `loaders/DataLoadControllerModuleTest` (9 `@Test`, not 10 as reported — see §4)
Thin-dispatch legs all assert `ProcessingResult` success/failure plus store state:
- no-op `loadEnvData`/`loadRemoteData` assert `getSuccess()` AND `getData()==true`.
- missing `NETWORK_MODULE` / missing `LxSecretStoreInt` legs assert failure (ki-03 semantics).
- env-parse failure leg additionally asserts neither `KEY_STORE_PWD` nor `TRUST_STORE_PWD` exists in the store — proves no fabrication.
- SSL-disabled and Vault-disabled skip gates assert success (documented skip paths).
- **ki-01 legs are real**: `testLoadRemoteSecretsFailsWhenEveryHttpClientFallbackIsDisabled` nulls all three shared clients + all fallback flags → asserts remote leg fails and no secrets stored. `testLoadRemoteSecretsFetchesAndStoresSecretsThroughFallbackChain` enables only the custom fallback with a counting stub `HttpClient` → asserts `sendCount>0`, both secrets' exact values in the store, and coordinate consumption. Verified against `NetworkSecretsLoaderModule`/`ClientsModule` fallback wiring.

### `loaders/env/secrets/NetworkSecretsEnvLoaderModuleTest` (10 `@Test`, not 11)
Covers module-missing (message contains `NETWORK_MODULE`), SSL/Vault skip gates (assert secrets absent — proves skip didn't store), missing store (message contains `LxSecretStoreInt`), KEY/TRUST missing/both-missing/empty legs, happy path with exact `char[]`→String value asserts, and the `exist()` short-circuit leg (`testExecuteKeepsPreexistingSecretsWithoutReparsing` — presets both secrets, empty env, asserts values preserved). The partial-store legs correctly characterize actual per-key behavior (KEY stored while TRUST fails → error) rather than over-claiming atomicity — matches `NetworkSecretsEnvLoaderModule.tryToLoad` source.

### `loaders/env/secrets/VaultSecretsEnvLoaderModuleTest` (9 `@Test`, not 10)
Skip gates (no Vault module / Vault+SSL-disabled / network-module-missing), missing store, all four coordinate parse-failure legs, happy path. **ki-13 no-partial-store is genuinely proven**: `testExecuteFailsWhenSecretPathIsMissing`/`...TokenIsMissing` assert BOTH `NTW_VAULT_SECRET_*` absent after failure — verified against source: `tryToLoad` parses both `char[]` results first and only `put`s when both succeed, so the assertions pin real atomicity, not vacuity.

### `tools/adapters/VaultServerAdapterModuleTest` (18 `@Test`, not 15)
- 7 guard legs (null client/objectMapper/vault/disabled-vault/null store/missing path/missing token) assert failure + message content where the contract names the arg.
- **ki-04 retry counting proven**: scripted `StubVaultHttpClient` (failed futures for `ConnectException`, `UnknownHostException`, `SSLException`; never-completing future + 60 ms `CLIENTS_MODULE` timeout for the hang leg) — each asserts `getSendCount()==5`, matching `NetworkRequestSenderModule.maxAttempts=5` default and the empty-allowlist "all stages retryable" policy. Verified in sender source (L58-66, L238-241).
- non-2xx asserts `[403]`/`[500]` in message; malformed JSON fails; `{"data":{}}` → `isMissingNode()` characterization documented as downstream contract.
- success leg asserts exact secret values, `sendCount==1`, `X-Vault-Token: token-value` header, and `/v1/secret/data/test` URI.
- **ki-13 wipe proven both exit paths**: `TrackingSecretStore.get()` returns live arrays; `assertArrayIsWiped` checks every `\0` after a 500-failure leg AND after a re-armed success leg — directly observes the adapter's `finally { Arrays.fill(...) }` (`VaultServerAdapterModule.java` finally block). Re-arming between legs is legitimate, not pre-seeded vacuity.
- **ki-13 redaction proven**: capture sink + `/***` present, `secret/data/test` and `token-value` absent — non-vacuous because the `contains("/***")` assert guarantees captured output exists. Matches sender's `SECRET_STORE_TOKEN_HEADER`/`REDACTED_URI_PATH` logic.
- no-JsonNode-retention via `getDeclaredFields()` type check — proportionate reflection (one field-type scan), not overreach.

## 2. Test smells — none blocking

- `ModuleManager.resetForTests()` in `@BeforeEach`/`@AfterEach` everywhere; adapter test additionally restores the original `DebuggingModule` and resets the log sink — no cross-test leakage.
- The two claimed vacuity fixes are real: skip-gate legs assert store-absence (not just success), and the preexisting-secret leg proves the `exist()` short-circuit rather than passing trivially.
- Timing: only the 60 ms timeout leg is time-sensitive; it is bounded (5 attempts × 60 ms deadline ≈ sub-second) and deterministic — hanging future cannot complete early. No `Thread.sleep` synchronization.
- Stubs are self-contained `HttpClient`/`LxSecretStoreInt` implementations coded against role interfaces (mat-09a `fault/` harness hadn't landed) — consistent with the decomposition's explicit decoupling allowance (L126-128).

## 3. Matrix flips — accurate; one stale subtotal line (nit)

- Rows MOD-LDR-01/02/03 (L250-252) and MOD-TOOL-02 (L326) all flipped `partial`→`covered` with correct test-class citations matching the actual files; gap-backlog note (L481) accurate.
- Grand total `229 = 220 covered / 7 partial / 2 none` is arithmetically correct; the 7 remaining partials are exactly the IFC-* marker/composite rows (verified: 7 `| partial |` rows in §1, none elsewhere).
- **Nit:** the §4 subtotal line still reads `covered 82, partial 4, none 0` while the section actually contains 86 rows all `covered` (verified by count: 86 `| MOD-` rows, 0 partial). The summary table (86/86/0/0) is correct — the subtotal line is stale, almost certainly a mat-09c leftover rather than mat-09b's edit. One-line fix recommended; not attributed to this sub-step.

## 4. src/main untouched — VERIFIED

- `git status` shows the four test files as untracked additions only; no `M` entries under the touched test dirs.
- Timestamp forensics: no file under `core/src/main` is newer than the newest mat-09b test file (19:54); nearest loader/adapter sources are from 08:17-14:55 same day (earlier epic steps).
- The large `git diff core/src/main` (157 files) belongs to the broader uncommitted EPIC worktree, not mat-09b.

## 5. Build/test verification — independently re-run

- `mvn -B -ntp -f core/pom.xml test-compile` → **BUILD SUCCESS** (mat-09a's `fault/` files no longer block compilation).
- `mvn -B -ntp -f core/pom.xml test -Dtest='DataLoadControllerModuleTest,NetworkSecretsEnvLoaderModuleTest,VaultSecretsEnvLoaderModuleTest,VaultServerAdapterModuleTest'` → **Tests run: 46, Failures: 0, Errors: 0, Skipped: 0**, BUILD SUCCESS.

## 6. Reporting nits (non-blocking)

- Implementer's per-file test counts (10/11/10/15) don't match actual `@Test` counts (9/10/9/18); the total 46 is correct. Cosmetic report inaccuracy only.
- Stale §4 MOD subtotal line noted in §3 — recommend the parent fix `covered 82, partial 4` → `covered 86, partial 0` in `feature-test-matrix.md`.

## Verdict

**APPROVED.** All four modules gained dedicated, non-vacuous behavioral tests covering the spec'd failure/skip/ki-legs; ki-01 fallback exhaustion, ki-04 five-attempt retry, and ki-13 wipe/redaction/no-partial-store are each proven by assertions that would fail if the behavior regressed. Tests-only constraint honored; suite is green under Maven.
