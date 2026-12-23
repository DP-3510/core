# Secret lifecycle and JVM erasure limits

**Source:** `io.github.dp3510.core.secrets`, `io.github.dp3510.core.security`, `io.github.dp3510.core.loaders.{env,remote}.secrets`, `io.github.dp3510.core.tools.adapters`, `io.github.dp3510.core.tools.security`, `io.github.dp3510.core.interfaces.{environment,security}`, `io.github.dp3510.core.terminal.tools`, `io.github.dp3510.core.builders.clients`
**API surface:** `LxSecretStoreInt` (`interfaces/environment`), `LxSecretHandleInt` (`interfaces/security`), `LxTokenSecretInt` (`interfaces/security`), `LxEnvironmentInt.getSecretCharArray`/`readSecretCharArray`/`parseCharArray` (`interfaces/environment`), `LxRemoteSecretsEntriesInt`/`RemoteSecretEntry` (`interfaces/environment`, secret-zero s1), `LxSecretInputInt` (`interfaces/terminal`)
**Audience:** consumers, operators, contributors

File references below are relative to `core/src/main/java/io/github/dp3510/core/`.

## Purpose

This is the central statement of how core handles secret material across its
lifetime — where secrets live, which representations are wipeable, which are
JVM-inherent residuals, and what each area guarantees. It consolidates the
previously scattered erasure notes (originally `TokenSecretModule`'s local
comment, the `SslSetterModule`/`VaultServerAdapterModule` inline residuals,
and the `operations/known-issues.md` "Secret material in immutable strings"
section) into one per-area contract. Lifecycle-hardening c-07 closed the
remaining loader/handle gaps; the secret-zero initiative then minimized the
remaining `String` residuals — s1 (Vault fetch `byte[]` body + streaming
`char[]` parse + entries contract), s2 (masked lane ungated for piped/non-TTY
input), s4 (env snapshot exclusion + live `char[]` probe), s3 (late-flag
`char[]` routing) and s5 (Tomcat `KeyStore` hand-off, no `Ssl` bean) — with
c-05 (terminal secret lane) and c-06 (log redaction pipeline)
cross-referenced throughout.

**The one-paragraph summary:** secrets are stored and passed as `char[]`
behind defensive-copy discipline; every `char[]` intermediate core controls
is wiped after its last legitimate use; immutable `String` escapes that the
JVM, third-party APIs, or the OS force are documented residuals, never
hidden — and the log pipeline's `SecretScrubber` is defense-in-depth on top,
not the primary mechanism.

## The `char[]` discipline

`char[]` is the only wipeable secret representation on the JVM (`String` is
immutable; `byte[]` is used only where a transport demands it and is wiped
the same way). Core's rules, applied uniformly:

1. **Store once, copy out.** `SecretManagerModule` (the seeded
   `LxSecretStoreInt`) stores a defensive copy on `put`, returns defensive
   copies on `get`, and serializes every fetch-or-mutate sequence on
   `SECRET_LOCK` so a stored array is never zeroed while a copy is being
   made. Replaced/removed arrays are wiped in place; `stop()` (teardown)
   wipes every stored array and every entry point then fails closed.
2. **Wipe after last legitimate use.** Every `char[]` intermediate — env
   loader parse results (c-07), Vault request buffers, HTTP-client builder
   passwords, terminal input buffers, token material — is zeroed with
   `Arrays.fill` in `finally` or an equivalent destroy path on EVERY exit,
   including error and partial-failure paths.
3. **No propagation through diagnostics.** Secret values never appear in
   `ProcessingResult` messages/data, exceptions, metrics, audit payloads, or
   `toString()`. Where an API forces `String` (below), throwable paths are
   designed so exception messages cannot carry the value into logs
   (`VaultServerAdapterModule.buildVaultRequest` emits a static message
   only).
4. **Handles for boundary crossings.** `LxSecretHandleInt` /
   `SecretHandleModule` (`tools/security`) is the dedicated container for
   secret material that must be held across a scope longer than one
   callback: defensive copy in, `copyTo` out (caller owns and wipes the
   target), idempotent `destroy()`. `LxSecretStoreInt.openHandle(key)` is
   the default producer; `use`/`useAndClear` keep their `char[]`-callback
   contract unchanged.

## Per-area guarantees

| Area | Representation | Wipe guarantee | JVM-inherent residual |
|------|----------------|----------------|------------------------|
| Env loading (`NetworkSecretsEnvLoaderModule`, `VaultSecretsEnvLoaderModule`) | `readSecretCharArray` → `char[]` → `put` (defensive copy stored); c-07 wipes every intermediate in `finally` on all paths | Full — verified by zero-array tests | Declared secret env keys are excluded from the `EnvironmentModule.system()` snapshot entirely (secret-zero s4) and read live through `SecretEnvProbe` as `char[]`; the JVM's own `ProcessEnvironment` `String` copies remain (process lifetime, JVM-owned) |
| Secret store (`SecretManagerModule`) | `char[]` in the `core-secret-registry` store | Full — defensive copies, zero-on-replace/remove/clear/stop under `SECRET_LOCK` | Live stored array reachable only via the credential-gated `getRegistryStore()` escape — the owner credential is package-private, so exposure is confined to the `secrets` package; foreign packages get `SECURITY` denials |
| Vault fetch (`VaultServerAdapterModule`, `NetworkSecretsLoaderModule`) | Coordinates cross the boundary as `LxSecretHandleInt` (c-07); response body is `byte[]` (`BodyHandlers.ofByteArray()`); secret values are streaming-parsed by `VaultSecretEntriesParser` directly into caller-owned `char[]` entries (`LxRemoteSecretsEntriesInt`/`RemoteSecretEntry`, secret-zero s1) | Full for every `char[]`/`byte[]`/handle/entry — `finally` wipes buffers, bodies and entries on all paths | `HttpRequest` URI + `X-Vault-Token` header are immutable `String`s held only inside the request object until GC (built at the last moment, never stored); the legacy `LxRemoteSecretsSourceInt.fetchSecrets → JsonNode` contract still materializes `String`-valued trees for EXTERNAL callers only — core's internal path never builds one |
| Terminal input (c-05 secret lane, secret-zero s2/s3) | `char[]` via `LxSecretInputInt.readSecret` → UTF-8 `byte[]` queue → `writeSecret` consume-and-destroy; the masked lane engages on a console AND on piped/non-TTY input alike (the default `SecretInputModule` lane-readiness supplier answers `true` unconditionally — s2); a pending flag is also pushed onto the editor's volatile snapshot each await cycle and the loop re-checks it live after the line read (s3) | Full for every buffer the lane controls (input buffer, queued `byte[]`s, committed secret line via `decodeSecretLineChars`, `clear()`/`close()` sweeps) | Two residuals remain: (a) a secret flag rising WHILE a line is being edited — the editor's snapshot is only refreshed per await cycle and its `read()` parks inside `readNewLine` for the whole edit, so the commit takes the normal `String` branch (`BUFFER.toString()` + concat) and the typed chars were echoed live; the loop's live check still delivers the committed bytes through the `char[]` lane, but the transient `String`s and on-screen echo already happened; (b) a flag rising between that live check and `processTerminalInput`'s interactive-guard `isSecretInputExpected()` — the `toCharArray()` fallback, a true micro-window |
| Token management (`TokenSecretModule`/`TokenManagerModule`) | `char[]` only — `SecureRandom` char-alphabet generation, constant-time compare, two-copy model (record + handle) | Full — copies wiped in `finally`, `clear()` wipes under the secret's own monitor, revoked/expired records wipe | Same JVM class as everywhere: GC-retained `String` intermediates cannot be defeated; no `String` is ever deliberately created for the secret |
| Network/SSL (`CustomHttpClientBuilder`, `SslSetterModule`) | `char[]` from the store into `KeyStore.load`/`KeyManagerFactory.init`; the embedded Tomcat consumes a core-built `SSLContext` via a connector customizer + `CoreTlsSSLImplementation` (secret-zero s5) — no Spring `Ssl` bean, so no password `String`s reach Tomcat | Full — `finally` wipes both password arrays on all paths | `KeyStore.load`/`SSLContext`/Tomcat/JVM TLS internals may retain their own copies — third-party/JVM floor outside core's control |

## String residuals — JVM-inherent, cannot be wiped

These are accepted and documented, not bugs. `char[]` discipline minimizes
the wipeable surface; it cannot defeat what the platform forces:

- **`System.getenv` / env snapshot.** Environment values arrive as `String`
  from the JVM. Since secret-zero s4, `EnvironmentModule.system()` excludes
  the declared secret keys (`tools.SecretEnvKeys` —
  `VAULT_MODULE_SECRET_PATH`, `VAULT_MODULE_SECRET_TOKEN`,
  `NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`) from its
  snapshot entirely, so core retains NO second `String` copy of them; secret
  consumers read them live through `LxEnvironmentInt.readSecretCharArray`,
  which `EnvironmentModule` resolves via `tools.SecretEnvProbe` — a one-shot
  `/proc/self/environ` byte-parse (wiped in `finally`) that produces `char[]`
  with no `String` for the value, falling back to `System.getenv` only when
  `/proc` is unreadable. The remaining residuals are the JVM floor itself
  (`ProcessEnvironment` holds `String` copies for the process lifetime —
  unfixable) and runtime overrides of declared keys via `with`/`withAll`,
  which are `String`-typed by contract and take precedence over the probe.
- **HTTP transport.** `java.net.http.HttpRequest` URI/header builders are
  `String`-only APIs (OkHttp `Headers` are `String`-typed too — no byte[]
  header path exists in either). `VaultServerAdapterModule.buildVaultRequest`
  creates the two `String` copies at the last possible moment, nulls the
  references immediately after use, emits only a static message on failure
  (exception messages can embed the URI/token verbatim), and the built
  request is consumed immediately by `trySend` — never stored. The residual
  is the immutable `HttpRequest`'s URI + `X-Vault-Token` header `String`s
  until GC.
- **JSON.** The core Vault path no longer builds a `JsonNode` tree:
  `VaultSecretEntriesParser` stream-parses the `byte[]` body and copies
  secret values out of the parser's text buffer directly into `char[]`
  (bounded by 128 entries / 4096 chars per value, wiped on overflow). The
  legacy `LxRemoteSecretsSourceInt.fetchSecrets → JsonNode` contract remains
  for BC — its `String`-valued tree is a contract-forced residual for
  EXTERNAL callers only; core's internal path never invokes it.
- **TLS/keystore internals.** `KeyStore.load`, `SSLContext`, the Tomcat
  connector and `CoreTlsSSLImplementation` are third-party/JVM internals;
  password material exists as `char[]` up to those boundaries (the Spring
  `Ssl` bean `String` setters are no longer used — secret-zero s5) and any
  copies the JDK/TLS stack makes internally are outside core's control.
- **Late-flag residuals (secret-zero s3).** The pending-secret flag is
  published onto the line editor's volatile snapshot once per await cycle
  (`processPendingSecretInput` →
  `TerminalInputStreamModule.setSecretInputExpectedSnapshot`), and the
  command loop re-checks `isSecretInputExpected()` LIVE after the line
  read (`TerminalModule` secret-answer branch →
  `decodeSecretLineChars` → `writeSecretCommandInput` `char[]` lane). Two
  residuals remain by construction:
  - **Mid-edit flag rise (whole parked edit, not a nanosecond race).**
    While a line is being edited the editor's `read()` parks inside
    `readNewLine` and NO further snapshot publishes happen — the flag
    poll (`awaitTerminalInput`, 50 ms cadence) runs only while awaiting
    input readiness, not during the edit. A flag rising mid-edit commits
    through the editor's normal branch: `BUFFER.toString()` and string
    concatenation materialize transient `String`s, and the typed
    characters were echoed live on screen (mask glyphs never engaged).
    Delivery is still secret-safe — the loop's live check routes the
    committed bytes through `decodeSecretLineChars` into the
    consume-and-destroy `char[]` lane and session capture keeps only the
    `<secret>` marker — but the transient `String`s and the visible echo
    already happened. Documented, not eliminated.
  - **Guard micro-window.** A flag rising AFTER the loop's live
    secret-answer check but BEFORE `processTerminalInput`'s interactive
    guard leaves the line committed as a normal `String`; the guard's
    `logicalLine.toCharArray()` fallback still routes it into the same
    consume-and-destroy lane. Nanosecond-scale race window — documented,
    not eliminated.
- **JVM copies.** The JVM may copy `char[]`→`byte[]` internally
  (`StringUTF16`, NIO, reflection, heap dumps). Erasure is **best-effort,
  not guaranteed** — this is the canonical statement of that limit,
  originally local to `TokenSecretModule`.

## Redaction is defense-in-depth

The c-06 pipeline (`SecretRedactionInterceptor` as the built-in first
`LogEvent` stage, plus the flattened `print()` scrub) heuristically removes
credential-bearing fragments before console/file/route sinks. It is a
safety net for producer mistakes — the primary mechanism remains the
`char[]` discipline above plus the rule that secret values never enter
messages, exceptions, diagnostics, history, or audit payloads. Residuals:
the opaque `LogEvent.data` payload is producer responsibility, and
`printCommandOutput`/`Output.print*` stay byte-faithful by contract
(masking at source instead).

## Related

- [secrets-management.md](secrets-management.md) — store contract,
  bootstrap load order, Vault fetch, trust boundaries
- [module-security.md](module-security.md) — token `char[]` model, c-05
  secret input lane, c-06 redaction pipeline, `getRegistryStore` escapes
- [SecretManagerModule.md](SecretManagerModule.md),
  [VaultServerAdapterModule.md](VaultServerAdapterModule.md)
- [operations/known-issues.md](../operations/known-issues.md) — "Secret
  material in immutable strings" residual list

---

**Last verified:** 2.0.0 — 2026-12-23
