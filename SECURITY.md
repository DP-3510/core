# Security Policy

## Supported versions

Security fixes are applied to the latest release line. Until the first stable open-source release,
only the current `main` branch is supported.

## Reporting a vulnerability

Do not open a public issue for a vulnerability. Use GitHub private vulnerability reporting for this
repository when it is enabled, or contact the maintainers through the repository organization.

Include:

- affected version/commit
- reproduction steps
- impact and attack scenario
- whether secrets, credentials, TLS trust, or host-process behavior are affected

Do not include real secrets, private keys, tokens, certificates, or production data in a report.

## Security notes for users

- `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` creates a client that disables certificate validation
  and allows Vault secret loading to use it as a final fallback after secure clients fail. It is
  intended only for controlled local development or tightly isolated networks and must not be used
  in production. Prefer adding a custom Vault CA/certificate to the truststore.
- Core loads secrets into memory as `char[]` values and removes temporary Vault coordinates after
  successful remote loading. Avoid passing secret-bearing objects to logging or output utilities.
- The interactive terminal can take ownership of process console streams. Enable it only in
  applications where that lifecycle is intended.
