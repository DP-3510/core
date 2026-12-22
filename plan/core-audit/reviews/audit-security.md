# audit-security.md — SECURITY lens report

**Scope verified:** secrets handling (SecretManagerModule, TokenSecretModule, TokenManagerModule, VaultServerAdapterModule, NetworkSecretsLoaderModule, env loaders, env-var commands), terminal parser/approval/masking, network sender, file logging paths, exception boundaries, ModuleManager/registry surfaces. Protocol invariants: `/home/main/.devin/rules/dp3510-dev-protocol.md` §3.

## Findings (severity-ranked)

### HIGH

**SEC-A1 — "invalid"-kind session capture persists raw typed lines, including any secret values on them.**
`core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java:798` and `:819` — `recordSessionInput(logicalLine, CAPTURE_KIND_INVALID)` writes the *unmasked* logical line to `terminal-session.log` whenever a line fails parsing or its first command doesn't resolve. The masked path (`chain.maskedLine()`) is only used for successfully resolved command lines (`:829`). Real exploit: user types `$ env-edit DB_PASSWORD s3cr3t` with a typo'd command name, an unknown flag, or before commands are registered → the line with the secret value lands verbatim in the session capture file. Violates §3 "secrets must never appear in logs". Fix: run invalid-line captures through `SecretScrubber.scrub()` at minimum.

**SEC-A2 — Continuation fragments are captured verbatim before masking is possible.**
`TerminalModule.java:754-760` — a `\`-continuation fragment is recorded raw as `CAPTURE_KIND_COMMAND` before the joined line is parsed/masked. A secret value split across (or simply placed inside) a continuation fragment is persisted unmasked. The code documents this as an "accepted edge (terminal-loop §1.4)" — it is still a §3 violation on disk.

### MEDIUM

**SEC-A3 — `command-answer` lines captured verbatim; interactive prompts collecting secrets can leak to session file.**
`TerminalModule.java:774-776` — while an interactive command holds the input slot, joined lines are captured raw as `CAPTURE_KIND_COMMAND_ANSWER`. History suppression only covers approval prompts (`TerminalApprovalControllerModule`), not interactive command answers. Impact depends on whether the interactive command's reads route through this seam (`EditEnvironmentVariableCommand` reads `ModuleManager.getScanner()` directly, which may bypass capture — verify per terminal mode), but the seam itself has no masking.

**SEC-A4 — Vault secret material materialized as non-wipeable Strings at multiple points.**
- `tools/adapters/VaultServerAdapterModule.java:85` — `HttpResponse.BodyHandlers.ofString()` holds the *entire* secrets payload as an immutable String until GC (documented at `:109-121` as API-forced).
- `VaultServerAdapterModule.java:134,138` — `new String(secretPath)` / `new String(secretToken)` for URI/header (documented, narrow scope).
- `loaders/remote/secrets/NetworkSecretsLoaderModule.java:109-139` — `requireText()`→`asString()`→`toCharArray()` creates String copies of `KEY_STORE_PWD`/`TRUST_STORE_PWD`; the `JsonNode` also retains them. Method-local (comment at `:94-95`), but Strings cannot be wiped — §3 "never String for secret material" is only partially achievable here; the extra String copies beyond what the HttpRequest API forces are not documented.

**SEC-A5 — Keystore passwords held as Strings for server lifetime in SslSetterModule.**
`setters/SslSetterModule.java:42,49` — `new String(keyStorePwd)` / `new String(trustStorePWD)` are handed to Spring `Ssl`, which retains them for the process lifetime; no wipe is possible and no comment acknowledges the residual exposure (unlike the careful documentation in VaultServerAdapterModule). Framework-forced, but should be documented and flagged.

**SEC-A6 — Vault secrets fetched over trust-everyone TLS when fallback enabled.**
`loaders/remote/secrets/NetworkSecretsLoaderModule.java:56-72` — the client fallback chain can end at `TRUST_EVERY_ONE_HTTP_CLIENT`, which bypasses chain AND hostname verification (`TrustEveryOneHttpClientImpl`, builder `:49-59`), carrying `X-Vault-Token` to a potential MitM. Mitigated by double env opt-in (`TrustEveryOneHttpClientBuilder.java:25-34`) and a SECURITY log on use (`:71-72`), but the token itself is exposed to interception when enabled.

### LOW

**SEC-B1 — Sensitive-name heuristics are the only redaction guard for env values.**
`tools/Output.java:497-542`, `EnvListCommand.java:75`, `EnvironmentInspectorTool.java:61`, `EditEnvironmentVariableCommand.java:95` — values of variables whose names lack a keyword (`password|pwd|token|secret|credential|privatekey|apikey|accesskey`) print verbatim. A secret stored under e.g. `DB_CONN` is exposed in `$ env`/`$ env-var`/`$ env-edit` output. Documented heuristic; inherent limitation.

**SEC-B2 — Answer masking only covers flag-prefixed values.**
`TerminalApprovalControllerModule.java:600-698` — `maskSensitiveValuesInAnswer` masks `--name value`/`--name=value` forms only; a bare sensitive value trailing a malformed `--change-args` answer is captured unmasked. Narrow edge.

**SEC-B3 — `maskSensitiveValuesInAnswer`/`resolveMaskedSegment` degrade to verbatim when docs can't be resolved.**
`TerminalApprovalControllerModule.java:605-606`, `TerminalCommandLineParserModule.java:705-706` — unresolvable command docs mean no spec knowledge → no masking. Consistent degradation, but combined with SEC-A1 the invalid/unknown paths are where secrets most need protection.

### INFO (verified non-findings / positives)

- `SecretManagerModule` (`secrets/SecretManagerModule.java`) — exemplary: copy-on-put, zero-on-replace/remove serialized on `SECRET_LOCK` (`:110-115,196-202`), `use`/`useAndClear` wipe copies in finally (`:279-284,327-331`), store policy-gated by private `STORE_CREDENTIAL` (`:42-71`); `getRegistryStore()` is mitigated by `OwnerCredentialSecurityPolicyModule`.
- `TokenSecretModule` — defensive copy in ctor, `useSecret` copies under monitor and zeroes in finally, `constantTimeEquals` is genuinely length-safe constant-time (`:167-192`), `clear()` wipe under same monitor (`:99-107`).
- `TokenManagerModule.java:847-905` — secret generation is char[]-only, transients wiped (`:870,905`), compensating cleanup wipes record secret (`:877,918`).
- `NetworkRequestSenderModule` — target sanitization strips userinfo/query and redacts Vault paths when `X-Vault-Token` present (`:81-82,1041-1119`); echoed exception messages and attached throwable chains are sanitized (control chars stripped, sensitive header values redacted, length-capped, mirrored chain — `:397-428,844-887,1126-1167`); non-idempotent retry gated to provably pre-send stages unless env opt-in (`:343-395`); no redirect handling → no cross-host header forwarding. SSRF: module sends whatever URI the caller builds — no egress policy; caller responsibility (INFO).
- `TrustEveryOneHttpClientBuilder.java:29-35` — double env opt-in refused by default; SECURITY-status messaging.
- Terminal parser masking — token-exact masking covers final arg map, overwritten duplicates, and `--change-args` tails (`TerminalCommandLineParserModule.java:697-847`); approval answers masked before capture (`TerminalApprovalControllerModule.java:377-378`).
- Exception boundary: every audited module wraps throws into `ProcessingResult`; `ExceptionDiagnostics.java:104` scrubs chain messages via `SecretScrubber` (heuristic — noted boundary).
- Command registration: `TerminalModule.placeCommand` is putIfAbsent with kebab-name validation (`:324-325`); registry-id collisions surface SECURITY (`ModuleManager.java:147-148`). No input-driven path registers commands or overwrites fixed modules — `addModule`/`replaceAdditionalModule` are code-level APIs only (in-process threat model).
- File logging paths: app/task slugs sanitized to `[a-z0-9._-]` — no traversal via `APP_NAME` or task slugs (`LogSessionDirectoryNaming.java:157-203`, `TaskLogSessionControllerModule.java:283,334`).

## Summary

| Severity | Count |
|---|---|
| CRITICAL | 0 |
| HIGH | 2 (SEC-A1, SEC-A2) |
| MEDIUM | 4 (SEC-A3..A6) |
| LOW | 3 (SEC-B1..B3) |
| INFO | verified-secure surfaces + notes |

**Top 5:**
1. **SEC-A1 (HIGH)** — raw invalid-line capture leaks secrets to `terminal-session.log` (`TerminalModule.java:798,819`).
2. **SEC-A2 (HIGH)** — raw continuation-fragment capture (`TerminalModule.java:754-760`).
3. **SEC-A3 (MEDIUM)** — verbatim `command-answer` capture for interactive commands (`TerminalModule.java:774-776`).
4. **SEC-A4 (MEDIUM)** — Vault secrets as unwipeable Strings (response body + `toCharArray` copies).
5. **SEC-A6 (MEDIUM)** — Vault token can transit trust-everyone TLS when fallback enabled.
