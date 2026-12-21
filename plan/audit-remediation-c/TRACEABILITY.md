# TRACEABILITY — audit-remediation-c

Finding-by-finding accounting for the "Core Remediation Plan — Security, Integrity, Lifecycle & Runtime Reliability" report (48 findings), corrected per user-supplied recovery data (2026-12-18). This file is the authoritative local record; `plan/` is gitignored.

## 1. F1–F48 classification

| Status | Findings | Count |
|---|---|---:|
| Fixed + tested | F16, F18, F19, F27–F30, F31–F36, F38–F40, F42, F44, F45, F47, F48 | 22 |
| Partially fixed | F37 | 1 |
| Deprecation only / documentation only | F43, F46 | 2 |
| Deferred — architectural decision required | F26, F41, F4, F9 | 4 |
| No fix in original report | F1, F3, F13 | 3 |
| Already fixed before current remediation | F25 | 1 |
| Unrecoverable — original description unavailable | F2, F5–F8, F10–F12, F14, F15, F17, F20–F24 | 16 |
| **Total** | | **48** |

Do not change these classifications without new code-level or historical evidence. The 16 unrecoverable findings cannot be verified or fixed; no descriptions were invented.

## 2. Independent audit references (not F-numbered)

Recorded independently of the F1–F48 classification. Where evidence is unavailable it is marked unverified; no commit references, test results or original descriptions were invented.

### AUD-SEC-001 — Token issuance scope-validation TOCTOU
- Area: `TokenManagerModule.prepareIssuancePlan()`.
- Status: **previously fixed** before this remediation, in commits `6c75a57` ("Hardened token issuance and validation per security audit") and `8f3a771` ("Closed token issuance TOCTOU and privileged root-unlock capability gaps").
- Evidence: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` ~:700-755 — scope normalized into immutable `TokenScopeModule` snapshot outside `TOKEN_LOCK`, snapshot validated and bound to record+handle (`FINAL-SEC-001` discipline); comments cite `AUD-SEC-001 / D-TSM-01`. Verified by code inspection 2026-12-18 (this session). Not re-tested in this initiative.

### AUD-SEC-002 — Unauthenticated owner/revoker identity
- Area: `TokenManagerModule.revokeToken(tokenId, revoker)` and related owner/privileged-revoker paths.
- Status: **residual under accepted Model A trusted-JVM threat model** — see Phase 2 verification result in §3 (pending/recorded below after verification completes).

### AUD-SEC-003 — SPI callbacks under locks
- Area: TokenManager SPI calls; RegistryModule foreign handles.
- Status: TokenManager side **previously fixed** (commits `6c75a57`, `8f3a771`; user SPI hoisted out of `TOKEN_LOCK`, `AUD-SEC-003b / D-TSM-03` comments at `TokenManagerModule.java` ~:301-306). RegistryModule residual-path verification: see §3.

### FINAL-SEC-003 — Same-JVM trust boundary
- Accepted design Model A: trusted JVM. No claim of isolation from arbitrary reflection/instrumentation/malicious code already at equivalent JVM privilege. This is the governing threat model for all residual-risk dispositions.

### FINAL-SEC-004 — Registry unlock and module replacement
- Generic registry-unlock token minting blocked: `isPubliclyIssuable=false` types minted only via impl-only `issuePrivilegedToken` (composition root `RegistryBootstrapModule.issueRootUnlockToken`); verified in `TokenManagerModule.issueTokenInternal` ~:720-731.
- Root-ID invariant (`core-root` reserved) and registry ID-collision protection: fixed in this remediation, step reg-1, commit `c2d8324`.
- `replaceModule()` trust boundary: documented; exact doc location recorded in §3 verification notes.

## 3. Focused residual verification (2026-12-18 session)

### AUD-SEC-002 — revoker identity: ACCEPTED RESIDUAL under Model A (no defect)

Full evidence: `research/verify-audsec-002.md`. Summary:

- `isRevokerPermitted` (`TokenManagerModule.java:1445-1462`) is verbatim `String` equality vs record owner / `PRIVILEGED_REVOKERS` — deliberate "trusted claims" design, documented in `module-security.md:130-183`, `known-issues.md:282-311`, `guarantees-registry.md:143`.
- No caller-trust boundary exists or is needed under Model A: `revokeToken`/`issueToken` sit on public `LxTokenManagerInt` reachable via `ModuleManager.getTokenManager()`, but any caller reaching it already has equivalent JVM privileges. No terminal/remote/external path invokes revocation; only production issuance caller is `RegistryBootstrapModule.issueRootUnlockToken`.
- Privileged channel (`registerPrivilegedRevoker`, `registerPrivilegedTokenType`, `issuePrivilegedToken`) is impl-only, absent from `LxTokenManagerInt`, pinned by `SecurityContractsTest.java:84-100`.
- **Residual risk statement:** becomes a vulnerability only under Model B — if `LxTokenManagerInt` is ever exposed to less-trusted code (plugin sandbox, remote/terminal adapter, deserialization). Also: `owner` is a caller-supplied claim at issuance, so a trusted-but-sloppy caller can mint-then-revoke tokens owned by others' claims. `registerPrivilegedRevoker` currently has zero production callers (empty privileged set — revocation is effectively owner-claim-only). Model-B fix would require unforgeable identity objects (analogous to `OwnerCredentialSecurityPolicyModule`/`STORE_CREDENTIAL`); design change, not defect fix.
- Disposition: **no code change**; documented accepted residual.

### AUD-SEC-003 — registry foreign SPI under locks: DEFECT FOUND AND FIXED

Full evidence: `research/verify-audsec-003.md`.

- `RegistryModule`: **CLEAN** — all 28 `synchronized(MUTATION_LOCK)` blocks enumerated; zero foreign SPI inside (own final-field getters, JDK-only `Class`/`String` calls only); all policy/token SPI resolved pre-lock; no `ProcessingResult` construction inside monitor (T-0002 holds); `IN_PRIVILEGED_BATCH` cleared on all paths; no ABBA cycle (`REGISTRIES_LOCK → MUTATION_LOCK`, `TOKEN_LOCK → MUTATION_LOCK` leaf orderings verified).
- `RegistryManagerModule`: **RESIDUAL-RISK confirmed** — foreign `LxRegistryInt.isRoot()`/`getLockState()`/`getRegistryId()` were invoked inside `REGISTRIES_LOCK` (`applyRegisterRegistry`, `findRootRegistry`, `applyUnregisterRegistry`). A blocking foreign impl could park all manager operations; a `RegistryModule` subclass could bypass any `instanceof` dispatch.
- **Fix (step sec-mgr-1, uncommitted on dev):** foreign reads hoisted out of `REGISTRIES_LOCK`; `ROOT_REGISTRY`/`ROOT_REGISTRY_ID` cache replaces the under-lock `findRootRegistry()` scan; unregister is two-phase for foreign handles with identity re-verification (exact-type `getClass() == RegistryModule.class` keeps the atomic `lockIfUnlocked` path for base-type handles only); new WARNING rejection for unregister identity swap.
- **Regression tests:** `RegistryManagerForeignSpiTest` (10 tests) — latch-blocked foreign `isRoot()`/`getRegistryId()` prove manager ops never park on `REGISTRIES_LOCK`; subclass-bypass tests; reentrancy; lock-order; exception paths.
- **Review:** `reviews/review-sec-mgr-1.md` CHANGES_REQUESTED (subclass bypass) → fixed → `reviews/review-sec-mgr-1-r2.md` **APPROVED**. Reviewer-run: 81 tests green incl. concurrency-tagged suite.
- **Documented residual:** for foreign (non-`RegistryModule`) impls the UNLOCKED sample in unregister is not atomic with removal — unavoidable without foreign cooperation, strictly narrower than before; root-flagged foreign registries removed post-COMPLETED stay UNLOCKED (no atomic consume). `isRoot()` stability is now load-bearing for the root cache — candidate for an `LxRegistryInt` doc note at docs-sync.
- **Publication:** fix is local/uncommitted pending user decision (no auto-commit per execution policy).

### sec-mgr-1 pre-commit verification (2026-12-18) — three concerns resolved

Research: `research/verify-sec-mgr-1-contracts.md`, `research/verify-sec-mgr-1-atomicity.md`. Implementation step sec-mgr-2, review `reviews/review-sec-mgr-2.md` **APPROVED**.

1. **isRoot() contract — DOCUMENTED.** `RegistryModule.ROOT`/`REGISTRY_ID` are `final`, ctor-set, no setter; no dynamic path exists. The immutability guarantee text was misplaced in `LxRegistryInt` javadoc (sat above `getRegistryId()`); fixed — `isRoot()` now carries the contract, `getRegistryId()` its own stability line, class javadoc states the manager samples both once at registration and that violating stability voids root-protection bookkeeping. Root cache verified coherent: set/cleared atomically with map put/remove; no clear/reset/seed path touches the manager map — no stale-cache path. Foreign impls CAN lie about isRoot() — undetectable, now an explicit stated precondition (consistent with declared-truth trust model).
2. **Unregister atomicity — ABA race FOUND AND FIXED.** Map↔root-cache invariant proven unreachable-to-diverge. But identity-only re-verification had a real ABA hole: same-instance remove+re-register during foreign evaluation was silently unregistered. Fixed via `REGISTRY_GENERATIONS` (monotonic counter, per-id generation stored on every put, removed on every unregister; phase-2 requires identity AND generation match → WARNING rejection preserves the live registration). Remaining documented residuals: (a) foreign root UNLOCKED-sample is non-atomic — a foreign root transitioning to LOCKED between sample and removal is removed while LOCKED (unavoidable without foreign-facing atomic consume; exact `RegistryModule` keeps atomic `lockIfUnlocked` consume); (b) double-unregister loser gets ERROR/"unknown" (cosmetic). Six deterministic latch/callback race tests added (`RegistryManagerForeignSpiTest` now 16 tests).
3. **Exact-type dispatch — COMPATIBLE, DOCUMENTED.** Zero `extends RegistryModule` in production; only test subclasses exist (none unregistered except new test helper). BC clean (private members only). Subclass/foreign unregister loses the atomic UNLOCKED-consume — now an explicit documented posture in `RegistryModule` class comment, `LxRegistryInt`, and `LxRegistryManagerInt.unregisterRegistry` javadoc. Root protection preserved for subclasses (gate via sampled isRoot+getLockState).

Files changed by sec-mgr-2: `RegistryManagerModule.java` (generations), `LxRegistryInt.java`, `LxRegistryManagerInt.java`, `RegistryModule.java` (comments), `RegistryManagerForeignSpiTest.java` (+6 tests). Still uncommitted pending user publication decision.
