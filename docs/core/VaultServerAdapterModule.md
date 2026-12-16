# VaultServerAdapterModule

`io.github.dp3510.core.tools.adapters.VaultServerAdapterModule` — HTTP client adapter for HashiCorp Vault
KV v2. The legacy misspelled `VaultServerAddapter` alias was removed in `2.0.0`; use
`VaultServerAdapterModule` (see [migration](../guides/migration.md)).

`fetchSecrets(client, secretManager, pathKey, tokenKey)` builds the `<VAULT_ADDR>/v1/<path>` request
with the `X-Vault-Token` header, sends it through the provided client, and returns the `/data/data`
node of the response as a `ProcessingResult<JsonNode>`.

`NetworkSecretsLoaderModule` tries the built HTTP clients in the fixed order custom → default →
trust-every-one, gated per client by the `*_HTTP_CLIENT_FALLBACK_ENABLED` flags on `ClientsModule`
(custom and default default to `true`; trust-every-one defaults to `false` — opt-in). The
trust-all client is therefore **not** an implicit fallback: it is tried only when it was built
(`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`) **and**
`TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true`. A successful fetch through it still emits a
`SECURITY` log. See
[reference/configuration/variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](../reference/configuration/variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md)
and [operations/known-issues.md](../operations/known-issues.md#trust-all-vault-fallback-is-dangerous).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
