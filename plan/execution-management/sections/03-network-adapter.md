# Section 03 — Universal network adapter (dedicated dir + exception taxonomy + detailed errors)

Scope (confirmed reqs. 10, 11, 12): move `HttpRequestSender` out of `tools/other/`
into its OWN dedicated directory under `tools/`; catch ALL specific network
exception types (no blanket `catch (Exception)` for network failures); every
failure reported via `ProcessingResult` detailed enough to identify the exact
stage/cause. This module is part of the FIXED non-replaceable root (section 01
§1.4) — the universal egress every other module uses.

Current state (evidence):
- `tools/other/HttpRequestSender.java` — java.net.http `HttpClient` wrapper,
  retry loop (`maxAttempts`, `retryDelayMs`), `sendAsync().get(timeout)` +
  `cancel(true)`, daemon body-reader thread `http-body-reader-thread`.
- Sibling helpers in same dir: `BufferedHttpResponse.java`,
  `HttpResponseBodyReader.java`.
- Blanket catches at HttpRequestSender.java:157, 205, 249 (`catch (Exception e)`);
  specific catches exist for `TimeoutException` (:135), `ExecutionException` (:144),
  `InterruptedException` (:151, :179, :244).
- Only production consumer: `tools/adapters/VaultServerAdapter.java` (+ typo'd
  `VaultServerAddapter.java` — see OQ-N2). Tests: `tools/other/HttpRequestSenderTest.java`.

## 1. Design decisions (proposed)

### 1.1 Placement & naming

- New package `io.github.dp3510.core.tools.network` (directory
  `tools/network/`) — dedicated, not shared with `tools/other/`.
- Move all three classes: `HttpRequestSender`, `BufferedHttpResponse`,
  `HttpResponseBodyReader` → `tools/network/`.
- After module-orientation (FND steps), names become:
  - `NetworkRequestSenderModule implements LxNetworkClientInt` (role interface
    from FND-01; `LxNetworkClientInt` exposes `send(...)` returning
    `ProcessingResult<HttpResponse<String>>`-ish — exact signature fixed in
    NET-01 review against `VaultServerAdapter` usage).
  - `BufferedHttpResponse` → value type (OQ-1) or `BufferedHttpResponseModule`.
  - `HttpResponseBodyReader` → `HttpResponseBodyReaderModule` (it owns a thread —
    a module, not a value).
- `tools/other/` becomes EMPTY → directory removed (verify no other files land
  there during FND steps; if FND-09b leaves stragglers, they move to their proper
  package first — coordinate via depends_on).

### 1.2 Exception taxonomy — catch SPECIFIC types only

Replace every `catch (Exception e)` in the send/read/retry paths with explicit
catches. Taxonomy (java.net.http + JDK network stack):

| Stage | Exception types to catch |
|---|---|
| DNS resolution | `java.net.UnknownHostException` (wrapped in `IOException`/`CompletionException` — unwrap cause chain) |
| Connect | `java.net.ConnectException`, `java.net.NoRouteToHostException`, `java.net.PortUnreachableException` |
| Read/connect timeout | `java.net.http.HttpTimeoutException`, `java.net.SocketTimeoutException` |
| TLS/SSL | `javax.net.ssl.SSLException`, `SSLHandshakeException`, `SSLPeerUnverifiedException`, `SSLProtocolException`, `CertificateException` |
| Protocol/IO | `java.io.IOException` subtypes: `EOFException`, `ProtocolException`, `CharConversionException`, `SocketException` (`Connection reset`, `Broken pipe`), `ClosedChannelException` |
| Interruption | `InterruptedException` (restore interrupt flag, distinct result) |
| Async wrapper | `ExecutionException`/`CompletionException` → UNWRAP cause and re-dispatch to the taxonomy above (never report the wrapper as the cause) |
| Body read | same IO taxonomy + `IOException` from `BodyHandler` |
| Retry exhaustion | not an exception — terminal `ProcessingResult.error` after last attempt |
| Unexpected | `RuntimeException` subclasses NOT in taxonomy → single final `catch (RuntimeException e)` allowed ONLY as last resort, logged `LogStatus.EXCEPTION` with full chain — this is NOT a network catch, it's the style-mandated safety net. `Error` never caught. |

Rule: helper `private ProcessingResult<...> classifyFailure(String stage, Throwable t)`
walks the cause chain (`t` → `getCause()` loop, depth-capped ~8) matching the
taxonomy and returns a stage-tagged error; unmatched → EXCEPTION result. This keeps
one classification point (polymorphic: a `NetworkExceptionClassifier` module could
be extracted — propose as `NetworkExceptionClassifierModule` inside tools/network
if the classifier grows; YAGNI otherwise, decide in NET-01).

### 1.3 Detailed ProcessingResult errors

Every failure result message must identify: **stage**, **attempt N/maxAttempts**,
**remote target** (sanitized URI — strip userinfo/query secrets), **local vs
remote** cause, **exception class + message**, and whether retry will follow.
Format per DP-3510 (sentence, values in brackets, `LogStatus`):

```
ProcessingResult.error(LogStatus.ERROR,
  "HTTP request failed at stage [tls-handshake], attempt [2/5], target [https://vault.example:8200/v1/sys/health]. " +
  "Cause [SSLHandshakeException: PKIX path building failed]. Retry scheduled in [500] ms.")
```

Stage vocabulary (fixed enum `NetworkStage`? — propose `NetworkRequestStage` enum
in tools/network: `VALIDATION, DNS_RESOLVE, CONNECT, TLS_HANDSHAKE, REQUEST_WRITE,
RESPONSE_HEADERS, BODY_READ, TIMEOUT, INTERRUPTED, UNKNOWN`). Stage detection:
explicit stage variable set before each `sendAsync` phase is impossible with
java.net.http (no granular hooks) → stage inferred from exception type + timing
(timeout during connect window vs body window). Document inference limits in
docs; where ambiguous, report stage `[send]` with cause detail.

Success-with-retries and per-attempt failures use `errorWithoutOutput`/
`successWithoutOutput` variants inside the retry loop (bulk-loop convention,
research/configuration-system.md §4), emitting ONE consolidated final result —
progress-style per-attempt reporting goes to a progress bar (req. 13), not
MESSAGE spam.

### 1.4 Progress bars

Retry loop = observable action → wire `LxProgressControllerInt.startStepProgress`
("http-request-<host>", maxAttempts) when a progress controller is available;
per-attempt `advanceStep()`; final `complete/completeInterrupted/completeFailed`.
When no controller (headless), skip silently — progress is best-effort
(TerminalProgressController already returns error result when unavailable; do not
log that as failure).

### 1.5 ModuleManager / fixed-root registration

- `NetworkRequestSenderModule` is FIXED root: registered by `ModuleManagerModule`
  (FND-02b) under reserved key; `replaceModule`/`addAdditionalModule` on it rejected.
- Accessor: `ModuleManager.getNetworkClient()` returns `LxNetworkClientInt` (interface
  type, not concrete). Instance creation: default `new NetworkRequestSenderModule`
  wired with the trust-every-one/default `HttpClient` per existing
  `HttpClientModules` logic — exact wiring decided in NET-01 against
  `ModuleManager.buildDefaultHttpClient` etc.
- `VaultServerAdapter` switches to `LxNetworkClientInt` — its only production caller.

## 2. Steps

### Step NET-01 — Move to tools/network + role interface + Module rename
- id: NET-01
- stage: implementation
- title: Relocate sender trio to tools/network and orient as fixed-root module
- goal: `git mv tools/other tools/network` contents; rename
  `HttpRequestSender`→`NetworkRequestSenderModule`, add
  `LxNetworkClientInt` (or reuse FND-01 catalog name — confirm), register fixed
  root in ModuleManagerModule, repoint `VaultServerAdapter`(+`VaultServerAddapter`
  consolidation decision OQ-N2), move+rename test package.
- depends_on: [FND-01, FND-02b, FND-08b, FND-09a, FND-09b, REN-08]
  // needs role catalog, root registry, oriented loaders (FND-08b) and
  // oriented adapters + empty tools/other (FND-09b); REN-08 hard gate
- touches: [tools/other/** → tools/network/**, tools/adapters/VaultServer*.java,
  loaders/remote/secrets/NetworkSecretsLoaderModule (if it uses sender),
  core/core/ModuleManagerModule.java, interfaces/LxNetworkClientInt.java,
  mirroring tests]
- inputs: [this section §1, research/execution-lifecycle-current.md §5 (HttpRequestSender:118-234),
  research/configuration-system.md]
- outputs: [tools/network/{NetworkRequestSenderModule,BufferedHttpResponse,
  HttpResponseBodyReaderModule}.java, LxNetworkClientInt, fixed-root registration,
  updated callers+tests]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `find core/src -path "*tools/other*"` empty
  - `ModuleManager.getNetworkClient()` returns interface type; replaceModule on
    reserved key rejected (test)
- size: one package move + one module boundary

### Step NET-02 — Specific exception taxonomy + classifier
- id: NET-02
- stage: implementation
- title: Replace blanket catches with specific network exception handling
- goal: Implement §1.2 taxonomy; `ExecutionException`/`CompletionException`
  unwrapping; `InterruptedException` restores flag + distinct INTERRUPTED result;
  introduce `NetworkRequestStage` enum + stage inference; helper
  `classifyFailure(stage, throwable)`; remove ALL `catch (Exception e)` from
  network paths (keep only final `catch (RuntimeException)` safety net per style).
- depends_on: [NET-01]
- touches: [tools/network/**, interfaces/ (if classifier interface extracted),
  mirroring tests]
- inputs: [this section §1.2-1.3, HttpRequestSender.java:118-260 current catches]
- outputs: [classified failure results per stage]
- acceptance:
  - `grep -n "catch (Exception" tools/network/` empty (except documented
    RuntimeException safety net — grep shows only `catch (RuntimeException`)
  - unit tests: simulated UnknownHost/Connect/SSL/timeout/interrupt each produce
    distinct stage-tagged `ProcessingResult.error` (mock via injected HttpClient
    or subclass seam — follow existing HttpRequestSenderTest patterns)
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one concern (exception handling)

### Step NET-03 — Detailed error messages + retry/progress wiring
- id: NET-03
- stage: implementation
- title: Stage/attempt/target-rich ProcessingResult messages and progress bar
- goal: Implement §1.3 message format (stage, attempt N/max, sanitized target,
  cause chain, retry notice); `errorWithoutOutput` inside retry loop + single
  consolidated final result; step-progress session per request when controller
  available (§1.4); sanitized URI helper (strip userinfo/query). Documentation
  of the adapter is owned by DOC-07 (planner D) — this step produces code +
  test evidence only, no doc page (avoids triple-ownership with DOC-07/FND-10).
- depends_on: [NET-02]
- touches: [tools/network/**, mirroring tests]
- inputs: [this section §1.3-1.4, observability-progress.md §1 (progress API),
  configuration-system.md §4 (WithoutOutput variants)]
- outputs: [final error contract + progress wiring]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - tests assert message contains stage + attempt + target for each failure kind
  - implementation notes sufficient for DOC-07 to write the doc page (stage
    vocabulary list included in code comments/enum javadoc-free section)
- size: one concern (error contract + progress)

### Step NET-04 — Network adapter verification
- id: NET-04
- stage: tests
- title: Full verification + network failure matrix test pass
- goal: Run full build; execute/extend `NetworkRequestSenderModuleTest` covering
  the §1.2 matrix (DNS, connect, TLS, timeout, reset, interrupt, retry-exhaust);
  record evidence.
- depends_on: [NET-03]
- touches: [STATUS.md evidence log]
- inputs: [NET-01..03 outputs]
- outputs: [verification evidence]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - failure-matrix test list recorded in STATUS.md
- size: trivial

## 3. Sequencing vs sections 01/02

- NET-01 depends on FND-01 (interface catalog), FND-02b (fixed-root registry),
  FND-08b (loaders oriented — avoids editing `NetworkSecretsLoaderModule` twice),
  FND-09a+FND-09b (adapters oriented; FND-09b explicitly EXCLUDES the tools/other
  trio so the dir is empty/movable), all gated on REN-08 — NET is the LAST
  implementation block before FND-11 (expl migration, section 01).
  NET-03 produces no docs — DOC-07 (planner D) owns the network adapter doc page.
- No overlap with REN steps (different files except imports — REN completes first
  globally anyway).

## 4. Open questions

- OQ-N1: Exact `LxNetworkClientInt` signature — `send(String uri, HttpRequest)`
  passthrough vs higher-level `ProcessingResult<HttpResponse<String>> send(...)`.
  Decide in NET-01 review against VaultServerAdapter's actual calls.
- OQ-N2: `VaultServerAdapter` vs `VaultServerAddapter` duplicate (typo) —
  consolidate into one during NET-01 (recommended) or FND-09b; assign to NET-01
  since it is the only consumer.
- OQ-N3: Is `HttpResponseBodyReader`'s daemon thread lifecycle covered by
  LxStoppableInt? Propose yes — `stop()` joins with stall timeout (current
  :217-234 behavior preserved).
- OQ-N4: Should non-2xx HTTP statuses be errors or data? Current behavior TBD —
  preserve existing semantics unless research shows otherwise; flag in NET-01.
- OQ-N5: Proxy/env `HttpClient` customization — out of scope unless user adds it.
