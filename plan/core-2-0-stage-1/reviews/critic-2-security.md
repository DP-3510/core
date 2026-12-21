# Critique — PLAN CRITIC 2 (security lens)

- Verdict: **GAPS-FOUND** — no code rework needed for stage 1; gaps are documentation-honesty items assigned to DOC-01, plus recorded-deferred architectural decisions.

## (a) Threat-model coverage — coherent and verified in code

- LxModuleSecInt view pattern: checkPermission single pre-execution gate; functional ops never consult policy; UNPROTECTED unreachable on registry-backed objects. Sound.
- LxTokenInt/TokenManagerModule: full pipeline under TOKEN_LOCK — record → lazy expiry (state flip + wipeSecret in same hold) → record-scope permits → type authorizeUse → constant-time char[] compare via useSecret confined copy → single-use consume-as-REVOKE. Denials cheapest-to-dearest. Sound.
- RootRegistrySecurityPolicyModule: fail-closed verified — token→full validateToken (exactly one audit outcome); null→LOCK only; non-token→SECURITY denial. Wired into sole production root via createWithRootRegistry. Sound.
- char[] secrets: TokenSecretModule airtight (SecureRandom generate, constantTimeEquals, useSecret zeroed finally, failed-issuance compensation wipes). Audit events carry ids/kinds only, dataOutput=false, category CORE.
- Revocation/expiry/concurrency: all linearize under TOKEN_LOCK; TOKEN_LOCK→MUTATION_LOCK never inverts; validation-before-MUTATION_LOCK adjudicated legal authorized-before-revocation.

## (b) Documented limitations — two doc gaps

Recorded honestly in plan/reviews: impl-cast trust boundary, open-policy direct construction, JVM String/heap-dump/reflection residuals, test escapes, tombstones, D-SEC-6 deferral.

- **GAP-1 (assigned DOC-01):** STRICT issuance gate is facade-only — `isRootTokenIssuancePermitted()` consulted only in `RegistryBootstrapModule.issueRootUnlockToken`; public `LxTokenManagerInt.issueToken`/`registerTokenType` can mint core-root {UNLOCK,WRITE} credentials in-process (registry-unlock type's validateScope is target-agnostic; any user type with permissive authorizeUse works too). module-security.md documents impl-cast boundary but does NOT explicitly state the public non-impl-cast issueToken bypass; known-issues.md root-protection row names only getRegistryStore/clearForTests escapes. Required: explicit limitation sentence in both files.
- **GAP-2 (assigned DOC-01):** LxTokenManagerInt seeded as regular REPLACEABLE module; policies resolve ModuleManager.getTokenManager() lazily per decision — consumer replaceModule(LxTokenManagerInt.class, permissiveImpl) swaps the root authorization oracle (fail-open). module-security.md:42 documents replaceability as feature without security consequence. Required: explicit note + carry Q-2 "consider fixed-root" to stage-2 intake.

## (c) Dropped audit requirements — none

All deferrals logged. registerPrivilegedRevoker impl-only dead-but-correct surface consistent with plan. SEC-07 double-gate observation mirrors ur-05 exposure — acceptable.

## Minor observations (non-blocking)

- OpenSecurityPolicyModule permits PROTECT/UNPROTECT/LOCK/UNLOCK for any credential on non-root registries — intended opt-in.
- TokenModule handle secret wiped on consume only for TokenModule instances — foreign LxTokenInt keeps copy; record-side wipe still neutralizes.
- revokeTokensForTarget SECURITY denial emits TOKEN_REVOKED success=false — consistent.

## Close recommendation

YES after DOC-01 — require its review to confirm GAP-1/GAP-2 explicitly written into module-security.md + known-issues.md, and Q-2 + centralized issuance gating carried to stage-2 intake. No production-code changes required.
