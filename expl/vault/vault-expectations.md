# Vault expectations for core network secrets

Core can load network keystore and truststore passwords from HashiCorp Vault KV v2. Vault is
optional and is used only when `VAULT_MODULE_USE=true`; when SSL is enabled and Vault is disabled, core
uses the environment network-secret loader instead. Remote network-secret loading is skipped when
`NETWORK_MODULE_SSL_ENABLED=false`, so the meaningful remote-loading combination is `NETWORK_MODULE_SSL_ENABLED=true` with
`VAULT_MODULE_USE=true`.

All values in the examples under `expl/` are placeholders, reserved example names, or safe documented
defaults. Real Vault tokens, keystore passwords, truststore passwords, private keys, operator hosts,
and operator-local paths must never be committed to this repository.

## Address and authentication expectations

- `VAULT_MODULE_PROTOCOL` supports `http` and `https`; `https` is the default and should be used for real
  Vault deployments.
- `VAULT_MODULE_PORT` defaults to `8200` and must be a valid TCP port.
- `VAULT_MODULE_HOST` has no independent enabled-mode default: when `VAULT_MODULE_USE=true`, an explicit non-empty
  host is required.
- `VaultServerAdapterModule` constructs the request as
  `<VAULT_MODULE_PROTOCOL>://<VAULT_MODULE_HOST>:<VAULT_MODULE_PORT>/v1/<VAULT_MODULE_SECRET_PATH>`.
- For Vault KV v2, the secret path must already contain the KV-v2 API `data` segment. The example
  path is `secret/data/example-application/network`.
- `VAULT_MODULE_SECRET_TOKEN` is sent in the `X-Vault-Token` request header.

## Expected KV-v2 response shape

The adapter reads the JSON pointer `/data/data` exactly. That node must contain non-empty string
values for both network secrets:

- `KEY_STORE_PWD`
- `TRUST_STORE_PWD`

See [network-secret.example.json](network-secret.example.json) for the exact placeholder response
shape. That file models the Vault response core reads; it is not itself a `vault kv put` write
payload. A missing `/data/data` node, a missing key, an empty value, a non-200 Vault response, or a
request failure makes remote network-secret loading fail; core does not invent fallback passwords.

## HTTP-client selection order

`NetworkSecretsLoaderModule` tries the available secure clients before any insecure fallback, in this
order:

1. the built custom TLS HTTP client, when present (one-way TLS or mTLS depending on `NETWORK_MODULE_MTLS_ENABLED`
   and the available certificate material);
2. the built default secure JDK HTTP client, when present;
3. the trust-all HTTP client only when it was explicitly built.

This ordering is over built clients only. In a Vault-backed bootstrap, the custom client is absent
from the first Vault fetch unless sufficient store secrets were already available before bootstrap;
after remote secrets are loaded, core performs the final configured-client build.

The trust-all fallback is insecure and opt-in only. Setting `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`
makes that client available as the final fallback for controlled development cases such as an
untrusted test certificate. It trusts any certificate and disables hostname verification. A
`SECURITY` log is emitted when Vault secrets are fetched through that fallback. Prefer adding the
Vault server CA or certificate chain to the truststore; do not use the trust-all fallback in
production.

## Secret lifecycle expectations

After a successful response, core stores the fetched `KEY_STORE_PWD` and `TRUST_STORE_PWD` values in
`SecretManager` for SSL and HTTP-client use. It then removes `NTW_VAULT_SECRET_PATH` and
`NTW_VAULT_SECRET_TOKEN` from `SecretManager`. This removal happens only after successful network
secret loading; failed loading leaves the failure visible through `ProcessingResult` and does not
provide usable keystore passwords.

## Copyable example

Use [../environment/vault-mtls.env.example](../environment/vault-mtls.env.example) as the environment
starting point. Replace its reserved example host, certificate-path placeholders, alias, Vault path,
and `REPLACE_ME` token only in an operator-created private copy.

## Related documentation

- [Vault use](../../docs/reference/configuration/variables/vault/VAULT_MODULE_USE.md)
- [Vault protocol](../../docs/reference/configuration/variables/vault/VAULT_MODULE_PROTOCOL.md)
- [Vault host](../../docs/reference/configuration/variables/vault/VAULT_MODULE_HOST.md)
- [Vault port](../../docs/reference/configuration/variables/vault/VAULT_MODULE_PORT.md)
- [Vault secret path](../../docs/reference/configuration/variables/secrets/VAULT_MODULE_SECRET_PATH.md)
- [Vault secret token](../../docs/reference/configuration/variables/secrets/VAULT_MODULE_SECRET_TOKEN.md)
- [VaultServerAdapter](../../docs/core/VaultServerAdapterModule.md)
- [HTTP clients](../../docs/core/network/HttpClients.md)
- [Keystore password contract](../../docs/reference/configuration/variables/secrets/NETWORK_MODULE_KEY_STORE_PWD.md)
- [Truststore password contract](../../docs/reference/configuration/variables/secrets/NETWORK_MODULE_TRUST_STORE_PWD.md)
