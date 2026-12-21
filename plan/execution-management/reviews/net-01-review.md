# NET-01 review — tools/other→tools/network move + module + fixed root

- Step: NET-01 (implementation, section 03-network-adapter)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` on branch `2.0.0-beta-01` (HEAD `295d4cd`, no commits; all changes staged/working-tree per wave convention).
- Pairwise diffs vs HEAD for all three moved files:
  - `tools/other/BufferedHttpResponse.java` → `tools/network/BufferedHttpResponse.java`: ONLY the package line changed (value type, name kept — correct per §1.1).
  - `tools/other/HttpResponseBodyReader.java` → `tools/network/HttpResponseBodyReaderModule.java`: package + class/ctor rename only; `implements Runnable` kept; `run()`/`close()`/stall-join semantics byte-identical; LxStoppableInt deferred per OQ-N3.
  - `tools/other/HttpRequestSender.java` → `tools/network/NetworkRequestSenderModule.java`: package + class/ctor renames, `implements LxNetworkClientInt`, `@Override` on both `trySend` overloads, REN-repoint `ClientsConfigurations`→`ClientsModule`, `checkBeforeProcessing` gained `HttpClient client` param, send path uses `effectiveClient`, `HttpResponseBodyReader`→`HttpResponseBodyReaderModule`, plus the new no-arg ctor + `resolveClient()`. All other bodies byte-identical — no exception-taxonomy/message changes (correctly deferred to NET-02/03).
- `interfaces/LxNetworkClientInt.java`: `trySend(HttpRequest, BodyHandler<T>)` and `trySend(HttpRequest, BodyHandler<T>, long)` → `ProcessingResult<HttpResponse<T>>` — matches the pre-existing sender methods verbatim (OQ-N1 resolved correctly).
- `core/core/ModuleManagerModule.java`: `NETWORK_REQUEST_SENDER_KEY = "network-request-sender"` in `FIXED_ROOT_KEYS`; `isFixedRootType` now covers `ModuleManagerModule.class || TerminalModule.class || LxNetworkClientInt.class` → typed replace/remove/storeModule on the interface rejected.
- `core/core/ModuleManager.java` (~lines 288–337): `getNetworkClient()` (lazy init via `initNetworkClient()`), `getPreferredHttpClient()` (CUSTOM→DEFAULT→TRUST_EVERY_ONE, same priority as `NetworkSecretsLoaderModule.fetchSecrets`), `setNetworkClient(LxNetworkClientInt)` (typed+keyed `storeFixedRootModule`, null clears), `initNetworkClient()` (DCL under `ModuleManager.class`, registers `new NetworkRequestSenderModule()` no-arg under `LxNetworkClientInt.class` + `network-request-sender`).
- `core/core/CoreStarterModule.java:175`: single `ModuleManager.initNetworkClient()` after `buildHttpClientsWithResult` success — minimal, justified.
- `tools/adapters/VaultServerAdapterModule.java:74`: `LxNetworkClientInt requestsSender = new NetworkRequestSenderModule(client)` — per-call instance bound to the passed client; `NetworkSecretsLoaderModule` (lines 23–55) still iterates the 3-client array and calls `fetchSecrets` per client, so the Vault fallback is preserved. Non-2xx check (`statusCode() != 200` → SECURITY error) unchanged (OQ-N4 preserved).
- `tools/network/NetworkRequestSenderModuleTest.java`: 6 tests — 4 legacy-behavior repoints + 2 new fixed-root tests asserting typed/keyed identity (`assertSame` across `getNetworkClient`/`getModule(LxNetworkClientInt.class)`/`getAdditionalModules("network-request-sender")`) and rejection of keyed+typed add/replace/remove.
- Reviewer-run `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 604, Failures: 0, Errors: 0, Skipped: 0** (~22s), jar built.
- Own greps: `HttpRequestSender` / `HttpResponseBodyReader` (non-Module) / `tools.other` / `tools/other` over `core/src` → 0 hits; `find core/src -path "*tools/other*"` → empty; no `*HttpRequestSender*` test file remains.

## Acceptance criteria check

- `mvn clean verify` green — ✅ independently reproduced (604/604).
- `find core/src -path "*tools/other*"` empty — ✅.
- `ModuleManager.getNetworkClient()` returns `LxNetworkClientInt`; replace/remove on reserved key+type rejected with tests — ✅ (both keyed and typed paths tested).

## Findings

None blocking.

## Non-blocking observations

1. `ModuleManager.java` edited although step `touches` named only `ModuleManagerModule.java` — justified: acceptance requires `getNetworkClient()`/`setNetworkClient()`/`initNetworkClient()`/`getPreferredHttpClient()` on the facade; implementer flagged it. `CoreStarterModule` += one `initNetworkClient()` line is the minimal bootstrap wiring.
2. Docs still reference `io.github.dp3510.core.tools.other.HttpRequestSender` (`docs/2.0.0/components/HttpRequestSender.md`, `components/README.md`) — DOC/FND-10 scope, already flagged by implementer.
3. `catch (Exception e)` remains in `NetworkRequestSenderModule`/`HttpResponseBodyReaderModule` — explicitly NET-02 scope (grep target is NET-02's acceptance); no scope creep.
4. Cosmetic: `// Getters`/`// Setters` section comments in the new `ModuleManager` block are indented 8 spaces vs the file's 4-space convention — trivial, fix opportunistically later.
5. `resolveClient()` catches `Exception` and returns null → surfaces as existing "client is null" validation error; acceptable interim behavior.
6. `setNetworkClient(null)` clears both typed and keyed entries via `storeFixedRootModule` — consistent with documented null-clears contract.

## Re-review required?

No. Step may proceed to NET-02.
