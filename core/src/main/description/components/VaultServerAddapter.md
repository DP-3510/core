# VaultServerAddapter

`core.tools.adapters.VaultServerAddapter` — HTTP client for HashiCorp Vault KV v2.

`fetchSecrets(HttpClient, SecretManager, pathKey, tokenKey)` builds the
`<VAULT_ADDR>/v1/<path>` request with the `X-Vault-Token` header, sends it through the provided
client (custom mTLS first, trust-everything as fallback) and returns the `/data/data` node of
the response as a `ProcessingResult<JsonNode>`.

Used by `NetworkSecretsLoader` when `VAULT_USE=true`.
