# Security Policy

## Supported versions

This repository is being prepared for its first stable public open-source release. Until that
release exists, security fixes are applied only to the current `main` branch, which is the active
development line. No older release line, snapshot, or pre-release commit is separately supported.

This policy does not imply that multiple release lines are supported before the first stable public
release. When a stable release exists, the maintainer must replace this section with an explicit
supported-version matrix.

## Reporting a vulnerability

Do not open a public issue, pull request, discussion, or release note for a suspected vulnerability.

The preferred reporting channel is GitHub private vulnerability reporting for `DP-3510/core`:

<https://github.com/DP-3510/core/security/advisories/new>

Owner enablement of GitHub private vulnerability reporting is a pre-public-release prerequisite for
this repository. Repository contents cannot prove whether that owner-controlled setting is enabled.
If the private reporting channel is not yet enabled, treat that as a release-blocking repository
setup gap and do not disclose the suspected vulnerability publicly.

This repository does not publish a public email address or alternate direct contact channel for
security reports. Do not rely on unverified or invented contact addresses.

Response scope means that maintainers assess the report, reproduce or otherwise validate the impact,
prepare and verify a fix when the report is valid, and coordinate disclosure. Reporters may be asked
for additional technical detail. This pre-release policy does not promise a fixed response or fix
timeline.

Include:

- affected core version, commit, or both;
- Java version and operating system/platform;
- reproduction steps or a minimal proof of concept;
- expected impact and attack scenario;
- whether secrets, credentials, TLS trust, Vault access, terminal input, file logging, or host-process
  behavior are affected;
- relevant configuration keys without their secret values.

Do not include real secrets, private keys, tokens, passwords, certificates, production data, or other
sensitive values in a report. If a secret was exposed during reproduction, say that it was exposed
without copying the secret value, rotate it where appropriate, and share only the minimum metadata
needed for remediation.

## Security notes for users

- `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true` creates a client that disables certificate validation
  and allows Vault secret loading to use it as a final fallback after secure clients fail. The
  build is refused unless the second explicit opt-in `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` is
  also set; both flags are required in every environment because core has no production indicator.
  It is intended only for controlled local development or tightly isolated networks and must not be
  used in production. Prefer adding a custom Vault CA/certificate to the truststore.
- Core loads secrets into memory as `char[]` values and removes temporary Vault coordinates after
  successful remote loading. Avoid passing secret-bearing objects to logging or output utilities.
- The interactive terminal can take ownership of process console streams. Enable it only in
  applications where that lifecycle is intended.
- File logging can write operational output to disk. Choose a log directory with correct permissions
  and avoid enabling output types that would expose sensitive application data in your deployment.
