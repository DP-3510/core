# Network / Secrets / Security audit verification — research

## 1. Mandate and scope

Verify external-audit claims J–N against `DP-3510/core` (branch main, ~2.0.0-beta):
- J (§6.1): unbounded HTTP response buffering in `HttpResponseBodyReaderModule` / sender.
- K (§6.2): retry mechanisms.
- L (§6.3): TLS configuration and trust boundaries.
- M (§7.1): `SecretManagerModule` concurrency on `char[]`.
- N (§7.2/7.3): info leakage via logging paths; trust boundaries.

## 2. Per-claim verdicts

### CLAIM J — unbounded response buffering: CONFIRMED DEFECT

`tools/network/HttpResponseBodyReaderModule.java:39-51` reads the response `InputStream`
into a `ByteArrayOutputStream` with **no maximum size**, then calls
`outputStream.toByteArray()` (line 50), which allocates a second full copy — peak
memory ≈ 2× body size per in-flight stream body. `readBytes` is `long` (line 15),
so no int overflow, but `ByteArrayOutputStream` itself throws `OutOfMemoryError`
beyond `Integer.MAX_VALUE - 8`.

- No `Content-Length` or byte cap check anywhere on the read path
  (`NetworkRequestSenderModule.tryToBufferStreamBody`, `NetworkRequestSenderModule.java:599-625`;
  `readStreamBody`, lines 627-675).
- A malicious or buggy peer can exhaust heap via a large or endless response.
  Chunked/unknown sizes are unbounded; compression is not applied by core but a
  consumer-provided decompressing stream inherits the same issue.
- Mitigation present (partial): a **stall** timeout exists —
  `readStreamBody` (`:643-659`) joins the daemon reader thread in `timeout`
  windows and aborts only if *zero* bytes arrived in a whole window
  (`"body-stall: no bytes received within [timeout] ms"`). There is **no total**
  time cap — a slow-drip peer delivering ≥1 byte per window can hold the
  caller thread and grow memory indefinitely.
- Daemon reader thread (`:637-640`); on stall the stream is closed and the
  thread interrupted (`:651-652`) — reasonable cleanup.
- Request sender side: requests are caller-built `HttpRequest`s; core does not
  buffer request bodies. `sendAsync` + `future.get(timeout)` (`:198-199`) bounds
  response-headers wait by `timeout`. So sender-side buffering is not a defect.
- Is buffering required? Only `InputStream` bodies are buffered
  (`tryToBufferStreamBody` returns early for non-stream bodies, `:611-612`); the
  wrap into `BufferedHttpResponse`+`ByteArrayInputStream` (`:618-620`) is needed
  because the underlying connection/stream would otherwise be unresumable across
  retries. Streaming (e.g., size-capped buffer or caller-managed stream) is
  feasible — buffering is a design choice, not a necessity.

### CLAIM K — retry mechanisms: mostly NOT A DEFECT, two POTENTIAL RISKs

Two retry systems exist:

1. `NetworkRequestSenderModule.sendWithRetries` (`NetworkRequestSenderModule.java:177-250`):
   - `maxAttempts` default 5 (`:48`), `retryDelayMs` default 0, clamped `>= 0` (`:80`);
     `maxAttempts <= 0` rejected (`:114-117`). **Bounded** — no retry storm within
     one call; however retry budget is per-call and multiplied across
     `NetworkSecretsLoaderModule.fetchSecrets` which tries up to 3 HTTP clients
     (`loaders/remote/secrets/NetworkSecretsLoaderModule.java:54-63`) → worst case
     3 × maxAttempts per load.
   - **No backoff and no jitter** — fixed `retryDelayMs`, `Thread.sleep` (`:423-424`).
     POTENTIAL RISK: synchronized callers hammer a struggling server.
   - Retries on *all* failure classes (`:217-238`) — connect, timeout, TLS
     handshake, body-stall. POTENTIAL RISK: retrying TLS/auth failures and
     non-idempotent requests; no status-code-aware or idempotency-aware
     filtering (only transport failures reach the loop, since a received
     response is returned; retry after a *partial* body read is safe because the
     body is discarded and the request resent).
   - Interruption handled correctly: interrupt flag restored (`:242`,
     `:428-431`); retry sleep aborts on interrupt (`:426-430`); per-attempt
     failures are quiet (`errorWithoutOutput`, `:301-310`) with one consolidated
     final result.
2. `ExecutionTaskProcessorAdapter` RETRY_ONCE policy
   (`execution/ExecutionTaskProcessorAdapter.java:99-116`): exactly one retry,
   `AtomicBoolean retried` CAS guard, 250 ms interruptible backoff in 50 ms
   slices (`:38-39`, `:180-202`), never retries cancelled tasks. Bounded —
   NOT A DEFECT. Enum doc confirms intent
   (`execution/models/ExecutionFailurePolicy.java:11-12`).

### CLAIM L — TLS: CONFIRMED DEFECT exists but is opt-in and flagged insecure

- `DefaultHttpClientBuilder.java:29-36`: JVM default truststore,
  `setEndpointIdentificationAlgorithm("HTTPS")` (hostname verification ON),
  protocol pinned to configurable `DEFAULT_HTTP_CLIENT_TLS_VERSION`. Standard
  validation retained. NOT A DEFECT.
- `CustomHttpClientBuilder.java:59-101`: custom truststore via
  `TrustManagerFactory` default algorithm (full chain/expiry validation
  retained), mTLS key managers when `mTLS_ENABLED`, endpoint identification
  `"HTTPS"` (`:93`), protocol pinned (`:92`). Keystore passwords cleared in
  `finally` (`:108-113`). NOT A DEFECT.
- `TrustEveryOneHttpClientBuilder.java:30-43`: trust-all `X509TrustManager`
  (empty `checkServerTrusted`), and **explicitly disables hostname verification**
  — `setEndpointIdentificationAlgorithm("")` at line 43. CONFIRMED DEFECT by
  design: an insecure client. Mitigations: opt-in via
  `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` (`:25`), build success is logged at
  `LogStatus.SECURITY` with an explicit "must never be used in production"
  warning (`:51`), docs repeat the warning (`docs/2.0.0/arguments/clients/
  TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md`).
- POTENTIAL RISK: `NetworkSecretsLoaderModule` falls back to the
  trust-everything client for *Vault secret fetches*
  (`NetworkSecretsLoaderModule.java:43-62`) — credentials and fetched secrets
  can transit an unauthenticated TLS channel if the secure clients fail; it
  does log a `SECURITY` message when this fallback is used (`:58-59`).
- No other hostname-verification or cipher-suite weakening found.

### CLAIM M — SecretManager concurrency: CONFIRMED DEFECT (races), plus gaps

`secrets/SecretManagerModule.java` over `ConcurrentHashMap<String, char[]>`:

1. **`put` does not clear the replaced array** (`:40`): `SECRETS.put` overwrites
   the previous `char[]` without zeroing it — the old secret remains live in
   heap and, worse, any prior `get()` copy stays valid while callers may assume
   rotation. CONFIRMED DEFECT.
2. **Clear-while-copy race**: `get` (`:76-80`), `use` (`:142-146`), and
   `useAndClear` (`:168-172`) fetch the stored array then `Arrays.copyOf` it.
   `remove`/`clear` (`:97-99`, `:122-126`) `Arrays.fill(secret, '\0')` the *same*
   array object — a concurrent remove can zero it mid-copy, yielding a
   **partially cleared secret** delivered to the consumer. CONFIRMED DEFECT
   (correctness race; `copyOf` is not synchronized with `fill`).
3. `use` (`:146-152`) clears its copy in `finally` — good; `useAndClear`
   (`:172-179`) clears both the removed stored array and the copy — good.
4. `get()` returns an uncleared copy whose lifecycle is the caller's problem —
   inherent to the API; callers reviewed do clear (see inventory).
5. String escapes defeating `char[]` hygiene — CONFIRMED at:
   - `setters/SslSetterModule.java:35,42` — `new String(keyStorePwd)` /
     `new String(trustStorePWD)` into Spring `Ssl` (immutable Strings retained
     by the server config; cannot be cleared).
   - `tools/adapters/VaultServerAdapterModule.java:72,78` —
     `new String(secretPath)` and `new String(secretToken)` for URI and
     `X-Vault-Token` header; these Strings (and the built `HttpRequest`) are
     never cleared.
   - `loaders/remote/secrets/NetworkSecretsLoaderModule.java:94-95` — Vault
     response held as Jackson `String`s (`requireText`, `:82-89`) before
     `toCharArray()`; original Strings remain until GC.
   - `tools/Parse.java:35-48` `toCharArray` — env var arrives as `String`
     anyway (`EnvironmentModule` stores `Map<String,String>`, `tools/
     EnvironmentModule.java:15`); char[] hygiene starts only after the String
     already exists. Fundamental limitation, documented as POTENTIAL RISK.

### CLAIM N — info leakage & trust boundaries: redaction largely consistent; POTENTIAL RISKs

Leakage controls found (NOT A DEFECT):
- `tools/Output.java:497-542` `isSensitiveName` heuristics
  (password/pwd/token/secret/credential/privatekey/apikey/accesskey; ignores
  names ending "count"); applied in section printing (`:183`, `:333-336`),
  map entries (`:417`), table cells (`:771`), `@Sensitive` fields (`:547`).
- `terminal/tools/EnvironmentInspectorTool.java:53-61` and
  `modules_secrets_management/EnvListCommand.java:57-75` redact sensitive env
  values; `EditEnvironmentVariableCommand.java:86` prints current value via
  `Output.format` which redacts (`Output.java:333-336`).
- `NetworkRequestSenderModule.sanitizeUri` (`:527-563`) strips userinfo,
  query, and fragment from all logged targets — tokens in query strings do not
  reach logs/progress names.
- `RemoveSecretsCommand` prints only key names, not values.

POTENTIAL RISKs:
- `VaultServerAdapterModule.java:71-72` embeds the **secret path** (stored in
  SecretManager as `NTW_VAULT_SECRET_PATH`) into the request URI **path**;
  `sanitizeUri` preserves the path, so the vault path appears in failure
  messages and progress session names (`:333`, `:447-449`). It is classified as
  a secret yet is logged on any failed request. POTENTIAL RISK (path metadata,
  not credential material).
- Exception messages from the JDK (`deepestCause.getMessage()` at
  `NetworkRequestSenderModule.java:303-310`) are echoed verbatim into logs — a
  JDK or consumer exception containing secrets would be propagated; Core does
  not inject secrets itself. POTENTIAL RISK.
- `isSensitiveName` is name-heuristic: an env var holding a token under a
  non-matching name is printed in full by `$ env-list`. POTENTIAL RISK
  (documented heuristic limitation).
- Trust boundaries: env vars are trusted wholesale (no validation beyond parse);
  Vault `JsonNode` responses are trusted as secret material
  (`NetworkSecretsLoaderModule.putSecrets` — unchecked size/content);
  consumer `SecretAction` callbacks run synchronously and a throwing action is
  caught (`SecretManagerModule.java:154`) — a hostile `SecretAction` cannot
  crash the manager but a blocking one holds the calling thread. No untrusted
  input was found that destabilizes Core beyond the buffering issue in Claim J.

## 3. Secret-handling inventory

| Location | Form | Cleared? |
|---|---|---|
| `SecretManagerModule` store | `char[]` internal copy (`:40`) | on `remove`/`clear`/`useAndClear` only; **not** on `put`-replace |
| `get()` return | `char[]` copy | caller's duty |
| `use`/`useAndClear` copies | `char[]` | yes, `finally` (`:151`, `:177-178`) |
| `CustomHttpClientBuilder` pwd vars | `char[]` | yes, `finally` (`:109-112`) |
| `VaultServerAdapterModule` path/token | `char[]` → `String` URI/header | arrays cleared (`:99-102`); Strings + HttpRequest **not** |
| `SslSetterModule` pwds | `char[]` → `String` | copy cleared by `use`; resulting Strings **not** |
| `NetworkSecretsLoaderModule` | Jackson `String` → `char[]` | Strings retained |
| `VaultSecretsEnvLoaderModule` / `Parse.toCharArray` | env `String` → `char[]` | source String retained in `EnvironmentModule` map |

## 4. Contradictions / open questions

- Audit flags J as "already identified" — confirmed real; only stall-timeout
  mitigation exists, not a size cap.
- Whether the trust-every-one Vault fallback (Claim L risk) is acceptable
  depends on deployment policy; core logs it at SECURITY level.
- `maxAttempts`/`retryDelayMs` are non-final instance fields with setters only
  via constructors — safe in practice.

## 5. Sources inspected

- `core/src/main/java/io/github/dp3510/core/tools/network/{NetworkRequestSenderModule,HttpResponseBodyReaderModule,BufferedHttpResponse,NetworkRequestStage}.java`
- `.../builders/clients/{DefaultHttpClientBuilder,CustomHttpClientBuilder,TrustEveryOneHttpClientBuilder}.java`
- `.../secrets/SecretManagerModule.java`, `.../setters/SslSetterModule.java`
- `.../tools/adapters/VaultServerAdapterModule.java`, `.../loaders/remote/secrets/NetworkSecretsLoaderModule.java`, `.../loaders/env/secrets/VaultSecretsEnvLoaderModule.java`
- `.../tools/{EnvironmentModule,Output,Parse}.java`
- `.../execution/{ExecutionTaskProcessorAdapter,models/ExecutionFailurePolicy}.java`
- `.../terminal/available_commands/modules_secrets_management/{EnvListCommand,EditEnvironmentVariableCommand,RemoveSecretsCommand}.java`, `.../terminal/tools/EnvironmentInspectorTool.java`, `.../modules/ClientsModule.java`
- `docs/2.0.0/network/{README,error-model}.md`, `docs/2.0.0/components/NetworkRequestSenderModule.md`
