# AUD-SEC-002 verification — Unauthenticated owner/revoker identity

Researcher: subagent_explore (read-only), 2026-12-18. No files modified.

## Methods inspected

- `TokenManagerModule.revokeToken(tokenId, revoker)` — `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java:333-367`
- `revokeTokenLocked` — `:922-961` (denial at `:951-954`, `"Access denied."` / `"revoker-not-permitted"`, `LogStatus.SECURITY`)
- `revokeTokensForTarget` / `revokeTokensForTargetLocked` — `:375-433` / `:968-1005` (privileged check `:977`, owner compare `:992`)
- `isRevokerPermitted` — `:1445-1462` — `revoker.equals(record.getOwner())` → `PRIVILEGED_REVOKERS.contains(revoker)`
- `registerPrivilegedRevoker` — `:1417-1439` — public on concrete class, **absent from `LxTokenManagerInt`**
- `issueToken` / `issuePrivilegedToken` / `issueTokenLocked` — `:259-266` / `:276-282` / `:785-916` (owner stored verbatim at `:845-854`)
- Owner storage — `TokenRecordModule.java:44-65` — `final OWNER`, `getOwner()`
- Privileged type channel — `registerPrivilegedTokenType` `:164-168`, `RESERVED_TYPE_IDS` `:87-89`, reserved-id rejection `:186-187`, `PUBLICLY_ISSUABLE` gate `:728-731`
- Composition-root caller — `core/.../core/RegistryBootstrapModule.java:325-446` — `issueRootUnlockToken()`; `ROOT_UNLOCK_TOKEN_OWNER = "registry-bootstrap"` (`:60`); casts to `TokenManagerModule` (`:388-400`)
- Manager exposure — `core/.../core/ModuleManager.java:554` — `public static LxTokenManagerInt getTokenManager()`; seeded at `ModuleManagerModule.java:803`

## Answers

1. **String-compared?** Yes, verbatim. `isRevokerPermitted` (`:1453-1456`) does `revoker.equals(record.getOwner())` or `PRIVILEGED_REVOKERS.contains(revoker)` — exact `String` equality, no credential, no normalization, no authentication. Owner stored verbatim at issuance (`:846-849`). Bulk path (`:977`, `:992`) identical. Deliberate and documented as "trusted claims" (`module-security.md:130-141`).
2. **Untrusted impersonation?** No caller-trust boundary on `revokeToken`/`revokeTokensForTarget`/`issueToken` — all on public `LxTokenManagerInt` (`LxTokenManagerInt.java:99-117`), reachable by any in-process code via `ModuleManager.getTokenManager()`. Under Model A acceptable: any caller reaching the static `ModuleManager` already has equivalent JVM privileges (could cast to `TokenManagerModule`, reflect into `PRIVILEGED_REVOKERS`, or read the store). No terminal command, remote trigger, or external boundary calls these methods — only production issuance caller is `RegistryBootstrapModule.issueRootUnlockToken` (`RegistryBootstrapModule.java:432`); `registerPrivilegedRevoker` has zero production callers (tests only).
3. **Privileged-revoker gate?** Impl-only placement + cast gating only — `registerPrivilegedRevoker` absent from `LxTokenManagerInt`; identical trust model to `registerPrivilegedTokenType`/`issuePrivilegedToken`. Input-validated, idempotent, linearized under `TOKEN_LOCK`. No additional gate; any cast defeats it — Model A accepts.
4. **Identity supply surface:** `owner`/`revoker` are public-interface params (`LxTokenManagerInt.java:79-117`); privileged mutators impl-only (`SecurityContractsTest.java:84-100` pins reflectively). No remote/terminal exposure.
5. **Model A consistency:** Consistent. Revocation linearizes under `TOKEN_LOCK`, atomic transitions, denied path emits `LogStatus.SECURITY` + failure event, comments acknowledge trusted-claim identity (`:1409-1416`, `:1442-1444`). Docs (`module-security.md:130-183`, `known-issues.md:282-311`, `guarantees-registry.md:143`) match code. Note: `RegistryBootstrapModule` documented as "designated site" for privileged-revoker registration but registers none — privileged-revoker set is empty in production; revocation is effectively owner-claim-only.

## Tests covering behavior

- `TokenManagerModuleValidationTest.java:320-356` owner/privileged/denial events; `:380-427` bulk rules; `:430-444` registration contract; `:447-469+` verbatim-claim equality (case-sensitive near-miss denied).
- `SecurityContractsTest.java:84-100` — privileged channel impl-only.

## Verdict

**No real defect within Model A.** String-compared identity is what FINAL-SEC-003 accepted, enforced consistently (single check + bulk equivalent), documented in three places matching code. Residual caveat (inherent to Model A, documented): `owner` is also a caller-supplied claim at issuance — a trusted-but-sloppy caller can mint a token whose owner is another party's claim, then revoke it trivially; `owner` is not proof of issuer. Becomes a real vulnerability only under Model B (plugin sandbox, remote/terminal adapter, deserialized command exposing `LxTokenManagerInt` to less-trusted code). Minimal Model-B fix would need an unforgeable identity object (analogous to `OwnerCredentialSecurityPolicyModule`/`STORE_CREDENTIAL` pattern) instead of `String` claims — design change, not defect fix.

**Disposition: acceptable residual under Model A.** No code change warranted. Optional sharpening: record that `registerPrivilegedRevoker` has no production caller (empty privileged set in production).
