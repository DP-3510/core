# DOC-07 review — Network adapter docs

- Step: DOC-07 (docs) — network/ adapter doc set per sections/16 §4.7
- Review round: 1 (crash-resumed step; audited both kept partial work and additions)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- Plan: `plan/execution-management/sections/16-docs.md` §4.7 + Step DOC-07; `STATUS.md` DOC-07 row + implementer notes.
- Artifacts: `docs/2.0.0/network/README.md`, `docs/2.0.0/network/error-model.md`, `docs/2.0.0/components/NetworkRequestSenderModule.md`, `docs/2.0.0/components/NetworkRequestStage.md`, index rows `docs/2.0.0/README.md` (~line 49) and `docs/2.0.0/components/README.md` (~lines 30–32).
- Source spot-checks (all verified directly, not reused):
  - `core/.../interfaces/LxNetworkClientInt.java` — exactly two `trySend` overloads `(request, bodyHandler)` and `(request, bodyHandler, timeout)`; docs match.
  - `core/.../tools/network/NetworkRequestStage.java` — 10 constants; `getTag()` = `name().toLowerCase().replace('_','-')`; doc tag table exact.
  - `NetworkRequestSenderModule.java`:
    - `inferStage` (357–384): InterruptedException→INTERRUPTED; TimeoutException/HttpTimeoutException/SocketTimeoutException→TIMEOUT; UnknownHostException→DNS_RESOLVE; SSLException/CertificateException→TLS_HANDSHAKE; Connect/NoRouteToHost/PortUnreachable→CONNECT; unmatched IOException→null (caller context). Doc taxonomy table matches row-for-row.
    - `describeCause` (339–347): `InterruptedException | TimeoutException` (j.u.c.) → "Local cause", else "Remote cause"; unmatched → "Unclassified cause" at EXCEPTION (301–304). Doc local/remote/unclassified claims correct.
    - `buildFailureMessage` (319–335): exact grammar `HTTP request failed at stage [<tag>], attempt [N/M], target [<t>]. <cause>. <retryNote>`; three retry notes verbatim. Doc grammar + examples match.
    - Depth cap `depth < 8` (276) — doc "depth-capped at 8" ✓.
    - Catches in `sendWithRetries` (217–247): TimeoutException, ExecutionException|CompletionException, InterruptedException, RuntimeException — no `catch (Exception)` anywhere in `tools/network` (grep-confirmed). Doc claim ✓.
    - `checkBeforeProcessing` (96–125): five variable validations + generic `"Cannot proceed because validations did not pass."` + CLIENTS_MODULE null message — doc §"Validation failures" verbatim-accurate.
    - Body-stall synthetic cause (653–657): `Local cause [body-stall: no bytes received within [<timeout>] ms; [<bytes>] bytes were received before the stall]` — doc example format exact.
    - Interrupt-during-sleep plain error (210/225/235) and exhaustion error (249) — doc quotes exact.
    - Progress: `startStepProgress("http-request-" + host, maxAttempts, ...)` (446–449); `finalizeRequestProgress` (476–508) complete/completeFailed/completeInterrupted with `[interrupted]`-tag fallback — doc table accurate.
    - `sanitizeUri`/`scrubRawUri` (527–596): userinfo/query/fragment stripped — doc claim ✓.
    - `tryToBufferStreamBody` (600–625): InputStream → replayable `ByteArrayInputStream` via `BufferedHttpResponse` — doc claim ✓.
    - Ctor defaults: `maxAttempts = 5` (48), `retryDelayMs` default 0, clamped `Math.max(0, …)` (80) — doc "default 5, delay default 0 ms" ✓.
  - `ModuleManager.java` 339–385: `getNetworkClient()` lazy-init, `getPreferredHttpClient()` order CUSTOM→DEFAULT→TRUST_EVERY_ONE, `setNetworkClient`/`initNetworkClient` via `storeFixedRootModule(LxNetworkClientInt.class, "network-request-sender", …)`; `ModuleManagerModule.java:88` `isFixedRootType` includes `LxNetworkClientInt.class` — fixed-root contract claims ✓.
  - `ClientsModuleBuilder.java:27,82`: `DEFAULT_REQUEST_TIMEOUT_MS = 30000`, env `HTTP_REQUESTS_TIME_OUT_MS` → `CLIENTS_MODULE` — doc "default 30000 ms" ✓.
  - `NetworkModuleBuilder.java:64–99`: `SSL_ENABLED`, `SSL_CONTEXT_NAME`, `TLS_VERSION`, `mTLS_ENABLED`, `KEY_STORE_*`, `TRUST_STORE_*` → `NETWORK_MODULE` — doc config table ✓. `arguments/network/` (9 pages) and `arguments/clients/HTTP_REQUESTS_TIME_OUT_MS.md` exist.
  - `ProcessingResult.java`: getters `getSuccess/getLogStatus/getMessage/getStackTrace/getData` exist; `error(logStatus,message,throwable)` stores `parseStackTrace(throwable)` (non-null stackTrace); `errorWithoutOutput` has no Throwable overload — "What the consumer receives" example accurate.
- Link check (scripted, all files in scope): every relative link in `network/*.md`, both component pages, `components/README.md`, root `README.md` resolves — 0 broken (network set: 9/9 link instances OK, incl. `../arguments/network/` dir link).
- Git: no commits made by this step; all DOC-07 artifacts are untracked/modified files inside the declared touch domain (`docs/2.0.0/network/**`, `components/**`, index READMEs, STATUS.md). Whole-tree `git status` reflects the entire uncommitted 2.0.0 initiative, not this step's scope.

## §4.7 / acceptance check

- Own dir location stated: `network/README.md:9` full source path + package in intro ✓.
- Sender contract: consumer `trySend` overloads + `LxNetworkClientInt` registry usage ✓.
- Typed exception taxonomy: error-model.md taxonomy table == actual caught/inferred types (verified above); explicitly documents "no typed exceptions — ProcessingResult is the payload" ✓.
- Failure stage identification + example error payload: "What the consumer receives" section gives a ProcessingResult field-level example matching real getters/semantics ✓.
- Acceptance "exception taxonomy in docs == exception types actually caught": PASS (table-by-table verified).
- Acceptance "example error payload matches ProcessingResult format": PASS.
- Plan NOTE (no duplication): network/ pages link to component pages and vice versa; component pages defer detail to network/ pages. Only the 10-row stage table appears in both `error-model.md` and `NetworkRequestStage.md` — see observation O3.

## Findings

### Blocking

None.

### Non-blocking observations

1. **O1 — `$ rebuild` command name.** `network/README.md:42` says "rebuilds via `$ rebuild`-style flows"; the actual command is `$ rb-tools` (`RebuildToolsCommand`, registered at `CommandSetterModule.java:137`). Cosmetic; suggest correcting in the DOC-08 sweep or a touch-up.
2. **O2 — RuntimeException safety-net paths undocumented.** `sendWithRetries:245–247`, `processing:167–169`, `tryToBufferStreamBody:622`, `readStreamBody:671` catch `RuntimeException` and emit non-grammar messages ("Unexpected runtime exception…", "Exception while buffering/reading…"); the send-window one returns immediately **without retry**. The taxonomy table's "Anything else" row and the "every classified failure retries" statement are technically consistent (these paths bypass `classifyFailure`), and `error-model.md` does acknowledge "unexpected RuntimeExceptions → EXCEPTION" under LogStatus — but a consumer parsing the `HTTP request failed at stage` grammar should be told these safety-net messages exist and don't retry. One clarifying sentence would close the gap; not acceptance-blocking.
3. **O3 — Stage table duplicated.** The 10-stage vocabulary table appears near-verbatim in `network/error-model.md:16–27` and `components/NetworkRequestStage.md:7–18`. Justifiable (enum reference vs consumer contract) and both cross-link; noted only because the plan asked to verify no duplication.
4. **O4 — Source path shorthand.** `error-model.md:8–9` cites `tools/network/NetworkRequestSenderModule.java` without the `core/src/main/java/io/github/dp3510/core/` prefix that `README.md:9` gives in full. Trivially resolvable via the stated package context.

## Verification evidence produced by this reviewer

- Direct source reads: `LxNetworkClientInt.java`, `NetworkRequestStage.java`, `NetworkRequestSenderModule.java` (lines 60–700), `ModuleManager.java` (339–385), `ModuleManagerModule.java` (grep), `ClientsModuleBuilder.java`/`NetworkModuleBuilder.java` (grep), `ProcessingResult.java` (92–215), `CommandSetterModule.java` (grep).
- Scripted relative-link resolution over 6 doc files: 0 broken targets.
- `git status`/`git branch` inspection: branch `2.0.0-beta-01`, no commits, scope confined to declared touches.

## Recommendation

Approve. No re-review required for O1–O4; they may be folded into DOC-08's sweep or left as-is.
