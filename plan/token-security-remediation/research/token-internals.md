# token-security-remediation — internals verification

(Researcher report persisted; source: subagent 42d03cf6, 2026-12-17.)

## AUD-SEC-001 — CONFIRMED

Scope retained by reference in 3 places, no snapshot:
- `TokenRecordModule.java:27,52` — `this.SCOPE = scope` verbatim (secret gets `Arrays.copyOf` :53, scope does not); `getScope()` :60 live.
- `TokenManagerModule.java:586-595` (record ctor) + `:621` (handle ctor).
- `TokenModule.java:56` handle; `getScope()` :99.

Live-read sites: `validateTokenLocked` `permits` gate :776-777 (authoritative, every validation); `revokeTokensForTargetLocked` `getTargetSecurityId` :712-713; audit fields :670-671,:945-956,:980-991; `RegistryModule.isTokenApplicableToRegistry` :1075-1077 (handle scope, under MUTATION_LOCK for mutateUnlocked).

Mechanism: mutable impl flips `permits()`/`getTargetSecurityId()` post-issuance → privilege escalation, revocation evasion, audit forgery. Same trust class as documented "public issueToken mints core-root" limitation but silently defeats "record scope is authoritative" invariant (:774-775).

Fix shapes ranked: (1) normalize at issuance `new TokenScopeModule(scope.getTargetSecurityId(), scope.getPermittedOperations())` stored in record+handle — cheapest, kills mutability AND removes user `permits()` SPI from hot path; tradeoff: `TokenManagerModuleTest.java:81` `assertSame(scope, token.getScope())` must change. (2) snapshot in ctors. (3) contract-only doc. (4) flatten to primitives (most invasive).

## AUD-SEC-003 — CONFIRMED

SPI under `synchronized(TOKEN_LOCK)` (:161):
- Issuance-only: `validateScope` :543, `getMaxActiveTokens` :557, `getSecretLengthChars` :573, `getDefaultTtlMicros` :580.
- Every validateToken: `scope.permits` :777, `authorizeUse` :789, `isSingleUse` :826. Also `token.getSecret()`/`presentedSecret.useSecret` :803-812 — `LxTokenInt` SPI on presented handle may be foreign impl.
- Second lock site: `RegistryModule.java:890→1077` user `scope.permits()` under registry `MUTATION_LOCK`.

Lock ordering: TOKEN_LOCK → token-store MUTATION_LOCK (leaf); target-registry MUTATION_LOCK acquired only after validateToken returns → no ABBA in core. Hazards: user callback blocking/holding a monitor whose owner needs TOKEN_LOCK + availability (slow authorizeUse serializes ALL token ops).

Feasibility:
- Easy: `getSecretLengthChars`, `getDefaultTtlMicros`, `isSingleUse` snapshot at `registerTokenType`; `getMaxActiveTokens` caveat — `RegistryUnlockTokenTypeModule` resolves lazily per call (:58-71), caching needs documented refresh rule.
- `validateScope`: no store-state dep → pre-lock + cheap inside-lock recheck type still registered.
- `authorizeUse`/`permits`: hard — pipeline intentionally linearizes (:288-296); moving out = TOCTOU; safe variant needs per-record state version/epoch (doesn't exist). Interim: SPI contract clause (non-blocking, no lock acquisition, fast) + SEC-001 fix makes `permits` built-in immutable.
- Precedent: `LxSecurityPolicyInt.authorize` invoked OUTSIDE MUTATION_LOCK in `RegistryModule.checkPermission` :238.

Concurrency coverage gap: no test uses blocking/re-entrant/mutating SPI impl; no lock-hold boundary assertions.

## Settled items (don't re-litigate)

- Public `issueToken` bypasses STRICT gate — documented module-security.md:95-105, known-issues.md:253-270.
- Replaceable token manager = swappable oracle — module-security.md:41-48.
- `getRegistryStore()` escape — TokenManagerModule:77-85.
