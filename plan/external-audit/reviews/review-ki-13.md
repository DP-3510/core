# Review — ki-13 (D13 secret-hygiene residual fixes)

**Verdict: APPROVED** (r1, source-level review of working tree)

## Verified
- `NetworkSecretsLoaderModule`: `dataNode` field deleted; Vault JSON flows method-locally (`execute` -> `fetchSecretResult` -> `putSecrets(JsonNode)`); adapter also field-free.
- `NetworkRequestSenderModule`: `SECRET_STORE_TOKEN_HEADER`/`REDACTED_URI_PATH` constants; `redactPath` via `headers().firstValue` (case-insensitive per HttpHeaders spec); single sanitized `target` variable feeds ALL log/progress sinks (progress session, retry warnings, failure/exception/body-read messages). Non-Vault requests keep full path.
- Edge cases verified: query strings dropped by sanitizeUri/scrubRawUri; empty path -> no spurious `/***`; trailing `/` over-redacts (safe); unparseable URI falls back safely.
- Tests non-vacuous: redaction-on asserts `target [http://127.0.0.1:8080/***]` + absence of `secret/data`/token; redaction-off guards regression; reflection test asserts no `JsonNode` field.
- Docs (`known-issues.md`, `SecretManagerModule.md`) match code.
- No missed leak sites (grep `dataNode`/`JsonNode`/`vault` clean).

## Non-blocking findings
1. LOW — `classifyFailure` embeds JDK exception message into failure text; JDK network exceptions don't carry request path, acceptable residual.
2. LOW — `scrubRawUri` redaction skipped for scheme-less URIs; near-dead path (request.uri() always re-parses).
3. INFO — `VaultServerAdapterModule` `String currentUri` still materializes path (unavoidable for HttpRequest; already disclosed in known-issues.md).
4. INFO — pre-existing lambda at NetworkRequestSenderModule:328 violates no-lambda rule; outside ki-13 diff.

Orchestrator note: reviewer is read-only and could not see gitignored `plan/`; reviewed against stated spec + locked decisions directly.
