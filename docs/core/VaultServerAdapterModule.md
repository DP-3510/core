# VaultServerAdapterModule

`io.github.dp3510.core.tools.adapters.VaultServerAdapterModule` — HTTP client adapter for HashiCorp Vault
KV v2. The legacy misspelled `VaultServerAddapter` alias was removed in `2.0.0`; use
`VaultServerAdapterModule` (see [migration](../guides/migration.md)).

It implements BOTH remote-secrets contracts (secret-zero s1):

- `fetchSecretEntries(client, secretManager, pathKey, tokenKey)`
  (`LxRemoteSecretsEntriesInt`) — the contract core's loader uses. It sends
  `GET {VAULT_ADDR}/v1/{path}` with the `X-Vault-Token` header, reads the
  response body as `byte[]` (`HttpResponse.BodyHandlers.ofByteArray()`),
  and stream-parses the `/data/data` node through
  `tools.adapters.VaultSecretEntriesParser` — secret values are copied out
  of the parser's text buffer directly into caller-owned `char[]`
  `RemoteSecretEntry`s (bounded by 128 entries / 4096 chars per value,
  wiped on overflow; `null` data means the secrets node is absent). The
  `byte[]` body is wiped on every path after parsing, and the only `String`
  residuals are the request URI + token header inside the immutable
  `HttpRequest` until GC.
- `fetchSecrets(client, secretManager, pathKey, tokenKey)`
  (`LxRemoteSecretsSourceInt`) — the LEGACY contract, kept unchanged for
  backward compatibility. Its `JsonNode` return is `String`-valued by
  definition — the documented contract-forced residual for EXTERNAL
  callers only; core's internal path never invokes it.

Both contracts share the same validation preamble, the same
`LxSecretHandleInt` coordinate hand-off (opened via
`LxSecretStoreInt.openHandle`, `char[]` copies wiped in `finally`), and the
same client send through `NetworkRequestSenderModule`.

`NetworkSecretsLoaderModule` tries the built HTTP clients in the fixed order custom → default →
trust-every-one, gated per client by the `*_HTTP_CLIENT_FALLBACK_ENABLED` flags on `ClientsModule`
(custom and default default to `true`; trust-every-one defaults to `false` — opt-in). The
trust-all client is therefore **not** an implicit fallback: it is tried only when it was built
(`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`) **and**
`TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true`. A successful fetch through it still emits a
`SECURITY` log. See
[reference/configuration/variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](../reference/configuration/variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md)
and [operations/known-issues.md](../operations/known-issues.md#trust-all-vault-fallback-is-dangerous).

**Last verified:** 2.0.0 — 2026-12-23
