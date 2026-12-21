# PLAN — audit-remediation-b

- slug: `audit-remediation-b`
- created: 2026-12-17
- STATUS: EXECUTING (user ordered autonomous execution 2026-12-17)

## Goal

Implement the second external audit fragment (Claude report 2026-12-17): BUG-001..004 + SEC-001..003, plus record architectural observations as deferred.

## User-mandated constraint

NO feature removal. Risky capabilities become CONFIGURATION: e.g. trust-all HTTP client stays but gets hardened gating; non-idempotent retry stays but requires explicit opt-in.

## Findings verified (orchestrator, 2026-12-17)

- BUG-001 CONFIRMED: `NetworkSecretsLoaderModule.putSecrets` ignores `secretManager.put` results (:129-130), unconditional success.
- BUG-002 CONFIRMED: `sendWithRetries` retries any method up to maxAttempts; no idempotency check.
- BUG-003 CONFIRMED: `LxSecretStoreInt` javadoc claims reference semantics; `SecretManagerModule` copies on put (:90) and get (:143).
- BUG-004 CONFIRMED: `new Thread(bodyReader)` per streaming response (:933).
- SEC-001 CONFIRMED: `TrustEveryOneHttpClientBuilder` trusts all certs; gated only by `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT`.
- SEC-002 CONFIRMED (partial): verbatim `getMessage()` echo at :524/:528; file already documents B-EXCEPTION-ECHO boundary — fix = sanitize (control chars, length cap, secret redaction) not removal.
- SEC-003 CONFIRMED: `new String(secretPath/secretToken)` at VaultServerAdapterModule:75,81.

## Steps

- F-01 BUG-001: check put results; delete Vault coords only after ALL puts succeed; rollback partial writes.
- F-02 BUG-002+BUG-004+SEC-002: NetworkRequestSenderModule — idempotent-method-aware retry + explicit opt-in for non-idempotent; bounded body-reader executor (configurable); exception-text sanitizer.
- F-03 SEC-001: production guard for trust-all client — second explicit opt-in flag / production detection; feature stays.
- F-04 SEC-003: minimize String-copy lifetime in VaultServerAdapterModule; never log them.
- F-05 BUG-003: javadoc alignment (orchestrator, trivial).

## Deferred (recorded, not implemented)

- Large-class refactors (ExecutionManagerModule 2240, RegistryModule 1346→shrinking, CycleControllerModule, PerfMetricsRegistryModule, ModuleManager static state) — separate initiatives.
- `SecretManagerModule` public store access — overlaps Stage-1 SEC work; revisit at gate.
- 21 tagged test classes excluded from default CI (`-Pall-tests` not in verify) + no JaCoCo threshold — CI-hardening follow-up.
- SEC-002 residual: arbitrary exception text can't be exhaustively scrubbed; sanitizer reduces, boundary doc stays.
