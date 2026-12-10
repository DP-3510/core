# VaultServerAdapter

`io.github.dp3510.core.tools.adapters.VaultServerAdapter` — HTTP client adapter for HashiCorp Vault
KV v2. This corrected spelling is preferred for new code; the legacy misspelled
`VaultServerAddapter` class remains available as a compatibility subclass.

`fetchSecrets(client, secretManager, pathKey, tokenKey)` builds the `<VAULT_ADDR>/v1/<path>` request
with the `X-Vault-Token` header, sends it through the provided client, and returns the `/data/data`
node of the response as a `ProcessingResult<JsonNode>`.

`NetworkSecretsLoader` tries any built custom HTTP client first, then the default secure HTTP client. When
`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`, the trust-all client is available as a final explicit
fallback for Vault servers using custom or otherwise untrusted certificates. A `SECURITY` log is
emitted when that insecure fallback is used.
