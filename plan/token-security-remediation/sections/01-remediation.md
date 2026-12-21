# Section 01 — Token security remediation (AUD-SEC-001/002/003)

Planner: subagent. Scope: `security/` + `interfaces/security/` + the `RegistryModule.java:1070-1082` call site + token tests + token-security docs. Evidence: `research/token-internals.md`, `research/call-paths.md` (verified 2026-12-17), direct source reads cited inline. **Revision 2 (gate answer 2026-12-17):** the user REJECTED the contract-clause residual for AUD-SEC-003 — full SPI callback evacuation via an epoch-based two-phase `validateToken` is now REQUIRED (D-TSM-04 redesigned below).

---

## 1. Design decisions and rationale

### D-TSM-01 — AUD-SEC-001: normalize scope to built-in `TokenScopeModule` at issuance (research fix shape 1)

At issuance, after `validateScope` passes and BEFORE the record/handle are built, normalize the caller-supplied `LxTokenScopeInt` into `new TokenScopeModule(scope.getTargetSecurityId(), scope.getPermittedOperations())`. The SAME snapshot instance is passed to both `TokenRecordModule` and `TokenModule` — `TokenScopeModule` is already immutable (defensive copy + `unmodifiableSet`, `TokenScopeModule.java:30-46`), so sharing one instance is safe and cheap.

Why this shape (ranked by research): it kills mutability AND removes user `permits()` SPI from the validation path — after this step `record.getScope()` is ALWAYS a built-in `TokenScopeModule`, so `scope.permits(...)` at `validateTokenLocked` `:777`, `scope.getTargetSecurityId()` at `:671/:713/:956/:991`, and `RegistryModule.isTokenApplicableToRegistry` `:1077` (for core-issued handles) execute zero user code.

Rejected: ctor-level normalization in `TokenRecordModule`/`TokenModule` (defense-in-depth but package-private ctors have exactly one caller — the manager; single normalization point is clearer); flattening scope to primitives (most invasive, changes `getScope()` return contract).

**Fail-closed normalization (gate Q-1, default = reject — unchanged by the epoch redesign):** after building the snapshot, if `snapshot.getTargetSecurityId()` is null/empty OR `snapshot.getPermittedOperations()` is null/empty, reject issuance with the existing `"scope-rejected"` detail. Rationale: `TokenScopeModule`'s ctor logs an error but still constructs an object whose `permits()` always returns false — issuing it would mint a credential that can never validate (dead token + wasted active slot). Foreign scopes returning null/empty are malformed input; rejecting at issuance is the fail-closed reading of "record scope is authoritative".

**Test impact:** `TokenManagerModuleTest.java:81` `assertSame(scope, token.getScope())` MUST change — the stored scope is now a different instance. Replace with semantic assertions: `assertEquals("target-a", token.getScope().getTargetSecurityId())`, `assertTrue(token.getScope().permits(SecurityOperationKind.WRITE, "target-a"))`, `assertFalse(token.getScope().permits(SecurityOperationKind.READ, "target-a"))`, and `assertNotSame(scope, token.getScope())` to pin the snapshot semantics.

### D-TSM-02 — AUD-SEC-003a: bind cheap type-policy scalars at `registerTokenType`, outside `TOKEN_LOCK`

Introduce a private static holder `RegisteredTokenType` inside `TokenManagerModule`: fields `LxTokenTypeInt TYPE`, `int SECRET_LENGTH_CHARS`, `Long DEFAULT_TTL_MICROS`, `boolean SINGLE_USE`. `TOKEN_TYPES` becomes `Map<String, RegisteredTokenType>`.

At `registerTokenType` (which already reads `type.getTypeId()` outside the lock at `:95` — the precedent): read all four values BEFORE `synchronized(TOKEN_LOCK)` and store the holder. `getMaxActiveTokens` is deliberately NOT snapshotted (see D-TSM-03). `requireTokenType` keeps returning the RAW `LxTokenTypeInt` (`holder.TYPE`) so `TokenManagerModuleTest.java:40` `assertSame` still passes.

Issuance/validation then read `holder.SECRET_LENGTH_CHARS` (`:573`), `holder.DEFAULT_TTL_MICROS` (`:580`), `holder.SINGLE_USE` (`:826`) — plain field reads, zero SPI. Contract consequence (documented in TSM-07): these three scalars are bound once at registration; a type impl that returns different values per call sees registration-time values. All in-repo impls (`RegistryUnlockTokenTypeModule`, 6 test doubles) return constants — behavior-neutral.

### D-TSM-03 — AUD-SEC-003b: hoist `validateScope` + `getMaxActiveTokens` + scope normalization out of `TOKEN_LOCK` on the issuance path

Restructure `issueToken` into two phases:

**Pre-lock (no monitor):**
1. Argument validation (unchanged).
2. `ensureRegistryStoreRegistered()` (unchanged — already pre-lock).
3. Brief `synchronized(TOKEN_LOCK)` block that ONLY reads `TOKEN_TYPES.get(tokenTypeId)` into a local holder (map read must stay under the lock; everything else leaves it).
4. `type.validateScope(scope)` — pure issuance-time policy, no store-state dependency (research §token-internals: "no store-state dep → pre-lock").
5. `type.getMaxActiveTokens()` — resolved per `issueToken` CALL, not per registration: `RegistryUnlockTokenTypeModule` reads latched `RootProtectionModule` state (`RegistryUnlockTokenTypeModule.java:58-71`), and the protection-mode latch lands during `completeBootstrap`, possibly AFTER type registration. Per-call pre-lock read preserves the lazy semantics exactly; the value may be marginally stale relative to a concurrent latch flip — documented, acceptable (latch is one-time).
6. Scope normalization per D-TSM-01 (the two getter calls are user SPI — they belong outside the lock too).

**Inside `TOKEN_LOCK` (`issueTokenLocked`, restructured):**
1. Re-lookup `TOKEN_TYPES.get(tokenTypeId)`; reject `"unknown-type"` if absent; verify `relookup == preLockHolder` (identity — defensive; no unregister exists, so this can only fail under documented `getRegistryStore`-class misuse).
2. `sweepExpiredLocked` (unchanged).
3. `countActiveTokensLocked(tokenTypeId) >= preReadMaxActiveTokens` → `"limit-reached"` (the count+insert atomicity is preserved; only the policy VALUE was pre-read).
4. `generateUniqueTokenIdLocked`, `TokenSecretModule.generate(holder.SECRET_LENGTH_CHARS)`, TTL from `holder.DEFAULT_TTL_MICROS`, record insert, handle build — all unchanged, now fed by snapshot fields and the normalized scope.

TOCTOU honesty: the pre-lock `validateScope`/`getMaxActiveTokens`/normalization results are used inside the lock without re-execution. That is SAFE because none of them depends on token-store state (scope/type are caller inputs; the limit value is a policy scalar). The store-state-dependent check — active count vs limit — remains fully inside the lock. This mirrors the `RegistryModule.checkPermission` precedent (`LxSecurityPolicyInt.authorize` outside `MUTATION_LOCK`, state check inside).

### D-TSM-04 — AUD-SEC-003c (REVISED, gate-approved): epoch-based two-phase `validateToken` — FULL SPI evacuation

**Requirement (user decision):** NO user-defined SPI may execute inside `TOKEN_LOCK` — not `authorizeUse`, not a foreign handle's `getSecret()`/`useSecret`/`TokenSecretAction`, not foreign scope `permits()`. The linearization guarantee must be preserved via a record state version/epoch recheck. Design below resolves all six mandated questions.

#### 4.1 State version/epoch

`TokenRecordModule` gains `private volatile int VERSION` initialized `0` in the ctor, with package-private `int getVersion()`. The SINGLE mutation point is `setState(...)`: every lifecycle transition — `ACTIVE→REVOKED` (revoke, consume), `ACTIVE→EXPIRED` (lazy expiry in `getTokenState`/`validateToken`/`issueToken`/`getTokenIds`/`sweepExpiredTokens`) — executes `this.STATE = state; this.VERSION++` (or `VERSION = VERSION + 1`).

**Invariant (verified against every `setState`/`wipeSecret` call site):** every transition of a STORED record goes through `setState` and therefore bumps `VERSION`. `wipeSecret` is always paired with `setState` on stored records; the only `wipeSecret`-without-`setState` sites are failed-issuance cleanup on records that are never inserted (`:603`) or removed from the store (`:636-637`) — unreachable by `validateToken` (`store.get` returns null → `unknown-token`). Records are in-memory `RegistryModule` payloads only — **no serialization/persistence path exists** (`TokenRecordModule` is not `Serializable`, the store is an in-memory map), so the new field is backward-compatible.

#### 4.2 Two-phase protocol

**Phase A — preview (NO monitor held):**
1. Argument validation + best-effort audit fields from the handle (`token.getTokenId()`/`getTokenTypeId()`/`getOwner()` — foreign getters, already outside the lock today at `:309-321`). Pin `token.getTokenId()` into a single local used for ALL store fetches and audit context, and invoke `token.getSecret()`/`presentedSecret` exactly once — foreign `LxTokenInt` getters can return different values per call; without pinning a handle returning id-A then id-B could validate against a different record than the audit context claims.
2. Brief `synchronized(TOKEN_LOCK)` read: `record = TOKEN_STORE.get(tokenId)` + `holder = TOKEN_TYPES.get(record.getTokenTypeId())`. Release immediately. If record is null → reject `unknown-token` directly (ids are never resurrected; no phase B needed). If `record.getState() != ACTIVE` → cheap early-out reject `not-active` WITHOUT running user SPI (dead tokens never reach `authorizeUse` — preserves the "forged handle never reaches the expensive gates" ordering). If `isTimeExpired(record, now)` → still proceed to phase B (lazy expiry must transition+audit under lock; see 4.4).
3. Capture preview: `version = record.getVersion()`, `scopePermits = record.getScope().permits(operation, target)` (built-in immutable scope post-TSM-01 — pure), then run user SPI outside any lock: `authorizeResult = holder.TYPE.authorizeUse(token, operation, targetSecurityId)`; `secretMatched` via `presentedSecret.useSecret(action)` where the action performs `TokenSecretModule.constantTimeEquals(recordSecretSnapshot, secretCopy)`.

**Phase B — commit (inside `synchronized(TOKEN_LOCK)`):**
1. `record = TOKEN_STORE.get(tokenId)` → null → `unknown-token`.
2. **Version + identity + state recheck (all three required):** `record == preview.record && record.getVersion() == preview.version` else reject `"state-changed"` (NEW audit detail — a concurrent transition linearized first; the loser of revoke-vs-validate/consume-vs-validate observes this). The record-identity check (`==`) additionally closes the `getRegistryStore()` `replace`-same-key misuse where a different record object coincidentally shares the version. THEN `record.getState() != SecurityTokenState.ACTIVE` → reject `"not-active"` — REQUIRED belt: a transition landing between phase-A's state check and its version capture is invisible to the version recheck alone (the captured version already reflects it); without this recheck a REVOKED/EXPIRED record could validate.
3. Lazy expiry: `state==ACTIVE && isTimeExpired` → `setState(EXPIRED)` (bumps version) + `wipeSecret()` + `expiredRecords.add` → reject `not-active`.
4. Cheap built-in rechecks (defense, near-free): `record.getScope().permits(...)` on the immutable snapshot; `TOKEN_TYPES.get(record.getTokenTypeId()) == previewHolder` identity.
5. Consult preview verdicts IN ORDER: scope-denied → `authorizeUse` denial → secret-mismatch (`secretMatched==false`, including null/cleared presented secret — fail-closed).
6. Single-use consume: `holder.SINGLE_USE` → `setState(REVOKED)` + `wipeSecret()` + `consumedRecords.add` + `((TokenModule) token).clearSecret()` — all inside THIS hold, atomic with the version-verified authorization.
7. Complete success.

**Secret handling resolution (mandated Q2):** `useSecret` stays an action callback (`LxTokenSecretInt.TokenSecretAction.execute(char[])` hands a private copy). The compare runs INSIDE our action — `constantTimeEquals` is invoked by manager code, never by the foreign impl. To avoid exposing the LIVE master array to the action window, Phase A first takes `char[] masterSnapshot = record.copySecret()` (package-private defensive copy, `TokenRecordModule.java:82-84`) and wipes it in `finally`; the record's live array is never passed to user-reachable code. Compare timing: the compare may read a master snapshot taken before a concurrent wipe — but ANY wipe implies a `setState` transition ⇒ `VERSION++` ⇒ Phase B rejects. Therefore `secretMatched==true` is only ever honored when no transition occurred in `(preview read … commit)`, i.e. the compared bytes equal the current master bytes. Constant-time property of `constantTimeEquals` is unchanged; it now runs outside the lock (timing side-channel surface identical — it was never lock-dependent).

#### 4.3 TOCTOU enumeration — every interleaving closed by the version recheck

| interleaving | outcome | why closed |
|---|---|---|
| revoke commits between phase A read and phase B | validate denied `state-changed` | revoke does `setState(REVOKED)` → `VERSION++`; recheck `!=` → deny. Revoke linearized first — identical semantics to today ("revoke-first ⇒ later validations denied"). |
| single-use consume by a concurrent validate commits between phases | second validate denied `state-changed` | consume does `setState(REVOKED)` → `VERSION++`. Exactly-one-consume preserved. |
| expiry sweep / lazy expiry by another op commits between phases | validate denied `state-changed` (or `not-active` if OUR phase B performs the transition first) | sweep `setState(EXPIRED)` → `VERSION++`. If our phase B wins the lock first, WE do the lazy transition → `not-active` — same denial class as today. |
| record removed via `getRegistryStore()` misuse between phases | `unknown-token` | `store.get` null in phase B. Test-scoped escape, documented. |
| foreign `authorizeUse`/`useSecret` calls `manager.revokeToken`/`validateToken`/`getTokenState` synchronously (same thread) | inner op acquires `TOKEN_LOCK` freely (phase A holds NO monitor) → commits → outer phase B sees `VERSION++` → denied `state-changed` | reentrancy-safe AND linearizes correctly: the inner op happened-before the outer commit. Nested `validateToken` that consumes a single-use token bumps version → outer denied. This is CORRECT semantics, not a bug — the callback's mutation is just another racing operation. |
| foreign SPI spawns threads calling manager methods | those threads contend on `TOKEN_LOCK` normally; no deadlock (phase A holds nothing; phase B hold contains only built-in code) | lock ordering unchanged; cross-thread callbacks are ordinary racers resolved by version/lock. |
| `authorizeUse` reads external mutable state that changed mid-validate | policy result may be stale | SAME exposure as `LxSecurityPolicyInt.authorize` outside `MUTATION_LOCK` (`RegistryModule.java:238`) — policy freshness is the SPI author's domain, documented; the TOKEN STORE state it guards is version-protected. |

**Residual (honest, ~zero for the audit concern):** after this step `TOKEN_LOCK` contains ZERO user code on every path — issuance (D-TSM-03), validation (D-TSM-04), revocation, sweep, state reads (all scope/type access is built-in `TokenScopeModule`/holder fields). A blocking `authorizeUse` now stalls only ITS OWN `validateToken` call, not all token operations — the availability hazard is eliminated, not just documented. The only remaining user-code-under-lock surface in the repo is `RegistryModule.isTokenApplicableToRegistry` for FOREIGN `LxTokenInt` handles (presented-handle `getScope()` is caller-supplied; core-issued handles carry built-in scopes) — same trusted-input class as SEC-002, documented.

#### 4.4 Recheck semantics per outcome path (spec for implementer)

- valid → success + optional consume (4.2 steps 6-7).
- revoked-before-commit → `state-changed` denial (version mismatch).
- expired-and-transitioned-by-us → `not-active` (version matched, we performed the transition).
- expired-transitioned-by-other → `state-changed`.
- secret-mismatch with unchanged version → `secret-mismatch` (SECURITY) — unchanged.
- `authorizeUse` denial with unchanged version → `type-policy-denied` — unchanged detail.
- scope-denied → `scope-denied` — unchanged detail (built-in check, deterministic).
- record absent at either phase → `unknown-token` — unchanged.
- NEW detail string `"state-changed"` on `TOKEN_VALIDATION_DENIED` events — document in TSM-07 docs (audit consumers see one new detail value).

#### 4.5 jcstress `RevokeVersusValidate` preservation

The arbiter invariant "exactly one of {single-use validate, revoke} succeeds" still holds: validate success requires `VERSION` unchanged through its commit; revoke success requires `ACTIVE` at its commit. Validate-commit-first ⇒ revoke sees `REVOKED` → fails; revoke-commit-first ⇒ validate's version recheck fails → `state-changed` denial. Both-success and both-fail remain impossible. `IssueAtLimit` is untouched (issuance path already hoisted by D-TSM-03). A NEW jcstress or concurrency scenario MAY be added (validate-phase-A-spanning revoke via a latch-blocking `authorizeUse`) — recommended in TSM-05 tests; the existing two scenarios must pass unmodified.

#### 4.6 Interface Javadoc updates (replaces the rejected contract clause)

`LxTokenTypeInt.authorizeUse`, `LxTokenSecretInt.useSecret`/`TokenSecretAction`, `LxTokenInt.getSecret`, `LxTokenScopeInt` get ACCURACY clauses, not restriction clauses: callbacks are invoked OUTSIDE the token manager's internal lock during `validateToken`; implementations may block (only their own call stalls) but MUST NOT assume atomicity with the validation commit — the manager revalidates record state/version before consuming. `LxTokenTypeInt` scalars clause from D-TSM-02 unchanged. Zero signature changes.

### D-TSM-05 — AUD-SEC-002: document the trusted-identity boundary (docs-only, user-dispositioned)

New subsection in `docs/core/module-security.md` (and a pointer in `known-issues.md`): `owner` and `revoker` strings are UNAUTHENTICATED CLAIMS. The library verifies only internal consistency — revoker must equal the record owner verbatim or be in the impl-only `PRIVILEGED_REVOKERS` set (`TokenManagerModule.java:1046-1063`); `TokenAuthorizationPolicyModule` compares against `target.getSecurityId()` with no principal concept. WHO may supply these strings is the composition root's / caller's responsibility: in-process code is already trusted (it can call `issueToken`/`registerPrivilegedRevoker` directly — same class as the documented public-issuance limitation). No credential machinery is added; the boundary is stated, not enforced.

### D-TSM-06 — Docs claim updates (exact list)

- `docs/core/module-security.md`: (a) new "Scope snapshot" bullet — record+handle scope is an immutable `TokenScopeModule` normalized at issuance; foreign `LxTokenScopeInt` mutability cannot alter issued privileges; null/empty normalized scope rejects issuance. (b) New "SPI invocation boundary" bullet — issuance callbacks and ALL `validateToken` user SPI (`authorizeUse`, `getSecret`/`useSecret`) run OUTSIDE `TOKEN_LOCK`; atomicity is preserved by the record `VERSION` epoch recheck (`state-changed` denial detail); a blocking callback stalls only its own call. (c) New "Trusted-identity boundary" subsection (D-TSM-05). (d) Amend "record scope is authoritative" → "record scope SNAPSHOT is authoritative"; amend the validation-pipeline description to two-phase (preview → version-verified commit).
- `docs/api/interfaces/security.md`: contract text for `LxTokenTypeInt` (registration-bound scalars; `validateScope`/`getMaxActiveTokens`/`authorizeUse` invoked outside the token lock; epoch-recheck semantics on `authorizeUse`) and `LxTokenScopeInt`/`LxTokenSecretInt`/`LxTokenInt` notes.
- `docs/core/universal-registry.md:41-42` area: verify the `permits`-under-`MUTATION_LOCK` claim; update to note core-issued handles carry built-in scopes.
- `docs/testing/guarantees-registry.md:132-141` rows: update "Token-store validation pipeline" and "Token issuance is atomic" rows — pipeline ORDER unchanged but execution is two-phase with epoch recheck; SPI-under-lock guarantee upgraded from documented-limitation to covered (no residual row needed for `authorizeUse` — removed from limitations).
- `docs/operations/known-issues.md`: new documented-limitation entry — trusted-identity boundary pointer (SEC-002); the SPI-under-lock limitation is REMOVED/replaced by the epoch guarantee (if a prior entry exists, amend it); foreign-`LxTokenInt`-handle caveat for `RegistryModule.isTokenApplicableToRegistry`.
- `CHANGELOG.md` `[2.0.0-beta-01]`: one `### Security` entry describing the three remediations (snapshot, full SPI evacuation via epoch, docs boundary).

---

## 2. Step decomposition

Verification commands: unit `mvn -B -ntp -f core/pom.xml test -Dtest='<Class>'`; tier `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests`; full `mvn -B -ntp -f core/pom.xml clean verify`; jcstress `mvn -B -ntp -f core/pom.xml verify -Pjcstress` (bounded dev smoke: append `-Djcstress.iters=1 -Djcstress.time=50`); docs `bash tools/docs/check-docs.sh`.

### Step TSM-01 — Immutable scope snapshot at issuance (AUD-SEC-001)
- id: TSM-01
- stage: implementation
- title: Normalize `LxTokenScopeInt` to `TokenScopeModule` snapshot in `issueTokenLocked`; record+handle share it
- goal: No foreign scope object is ever retained post-issuance; mutable foreign scopes cannot change effective privileges; null/empty normalized scope rejects issuance fail-closed.
- depends_on: []
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` (`issueTokenLocked` only — scope normalization + snapshot passed to record/handle ctors), `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleTest.java` (`:81` assertSame→semantic), `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleValidationTest.java` or new `TokenScopeSnapshotTest.java`
- inputs: D-TSM-01; `research/token-internals.md` §AUD-SEC-001 fix shapes; `TokenScopeModule.java:26-47`
- outputs: snapshot normalization in the issuance path; updated `assertSame` test; NEW tests — (a) mutable foreign `LxTokenScopeInt` impl flips `permits()`/`getTargetSecurityId()` after issuance → `validateToken`/`revokeTokensForTarget` honor the issuance-time snapshot; (b) foreign scope returning null target or empty ops → issuance rejected `scope-rejected`, zero active tokens; (c) handle `getScope()` and record scope are the same immutable snapshot
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerModuleTest,TokenManagerModuleValidationTest,TokenScopeModuleTest'` green
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one concern on one class + tests

### Step TSM-02 — Token-type policy snapshot holder (AUD-SEC-003 cheap getters)
- id: TSM-02
- stage: implementation
- title: `RegisteredTokenType` holder; `SECRET_LENGTH_CHARS`/`DEFAULT_TTL_MICROS`/`SINGLE_USE` bound at `registerTokenType` outside `TOKEN_LOCK`
- goal: Three of the four cheap `LxTokenTypeInt` getters never execute under `TOKEN_LOCK`; `getMaxActiveTokens` explicitly excluded (lazy RootProtection resolution).
- depends_on: [TSM-01]
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` (`TOKEN_TYPES` map type, `registerTokenType`, `requireTokenType`, `issueTokenLocked` field reads, `validateTokenLocked` `isSingleUse` read), `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleTest.java` (registration-snapshot semantics test)
- inputs: D-TSM-02; `TokenManagerModule.java:90-141` (register/require), `:573,:580,:826` (call sites)
- outputs: `RegisteredTokenType` private static class; registration-time scalar capture; NEW test — a type whose getters return changing values sees registration-bound values at issuance/validation; `assertSame(type, requireTokenType(...))` still green
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerModuleTest,TokenManagerModuleValidationTest,TokenManagerConcurrencyTest'` green
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one class + map-type change

### Step TSM-03 — `issueToken` critical-section restructure (AUD-SEC-003 hoist)
- id: TSM-03
- stage: implementation
- title: Pre-lock `validateScope`/`getMaxActiveTokens`/scope-normalization; inside-lock identity recheck + unchanged atomic limit/insert
- goal: No user `LxTokenTypeInt`/`LxTokenScopeInt` code executes inside `TOKEN_LOCK` on the issuance path; check-and-insert atomicity and compensating cleanup preserved bit-for-bit.
- depends_on: [TSM-02]
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` (`issueToken`, `issueTokenLocked` signature/flow)
- inputs: D-TSM-03; `TokenManagerModule.java:144-177` (public entry), `:528-643` (locked section); `RegistryModule.java:238` (authorize-outside-lock precedent)
- outputs: two-phase `issueToken`; NEW/updated tests — issuance still rejects unknown-type/scope-rejected/limit-reached with identical audit details; a `validateScope` impl provably runs outside `TOKEN_LOCK` (e.g. impl calls `manager.getTokenState`/`sweepExpiredTokens` inside `validateScope` — must not deadlock and must observe pre-lock behavior); concurrency test still green
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerModuleTest,TokenManagerModuleValidationTest'` green
  - `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests -Dtest='TokenManagerConcurrencyTest'` green
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one method restructure on one class — the largest step; if it strains, split "pre-lock phase extraction" from "locked-section rewire" (flagged, not pre-split)

### Step TSM-04 — Record state version/epoch field (AUD-SEC-003 prerequisite)
- id: TSM-04
- stage: implementation
- title: `TokenRecordModule.VERSION` — volatile int, init 0, bumped inside `setState` on EVERY stored-record transition
- goal: A cheap, race-visible epoch that changes on every lifecycle transition (revoke/consume/expire) so the two-phase validator can detect any interleaved mutation.
- depends_on: [] (parallel-safe: touches `TokenRecordModule.java` + a NEW test file — disjoint from TSM-01..03's `TokenManagerModule.java`; recommended to land before TSM-05)
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenRecordModule.java` (`VERSION` field, `getVersion()`, `setState` bump), `core/src/test/java/io/github/dp3510/core/security/TokenRecordVersionTest.java` (new)
- inputs: D-TSM-04 §4.1; `TokenRecordModule.java:31,74-78`; all `setState` call sites in `TokenManagerModule` (`:370,:683,:763,:827,:857`)
- outputs: version field + bump; NEW tests — version increments on revoke/expire/consume transitions, stable across plain reads, `getState`/`getVersion` coherence
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenRecordVersionTest,TokenManagerModuleTest,TokenManagerModuleValidationTest'` green
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one field + one method + tests — small

### Step TSM-05 — Two-phase `validateToken` with epoch recheck (AUD-SEC-003 core)
- id: TSM-05
- stage: implementation
- title: Preview/commit split per D-TSM-04 §4.2–4.4 — `authorizeUse`, `getSecret()`/`useSecret`, scope `permits` all run OUTSIDE `TOKEN_LOCK`; commit rechecks `VERSION`+state under the lock
- goal: ZERO user SPI inside `TOKEN_LOCK` on the validation path; linearization preserved via version recheck; new `"state-changed"` denial detail; interface Javadoc accuracy clauses (§4.6).
- depends_on: [TSM-03, TSM-04]
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` (`validateToken`, `validateTokenLocked` → preview/commit restructure, `ValidationPreview` private carrier), `core/src/main/java/io/github/dp3510/core/interfaces/security/{LxTokenTypeInt,LxTokenSecretInt,LxTokenInt,LxTokenScopeInt}.java` (Javadoc ONLY — zero signature changes), `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleValidationTest.java` + new `TokenValidateEpochTest.java`, `core/src/test/java/io/github/dp3510/core/security/TokenManagerConcurrencyTest.java`
- inputs: D-TSM-04 §4.1–4.6; `TokenManagerModule.java:287-343` (entry), `:732-835` (locked section); `TokenSecretModule.java:62-91,123-168` (useSecret/generate/constantTimeEquals); `TokenRecordModule.java:82-90` (copySecret/secretForValidation/wipeSecret)
- outputs: two-phase validate; phase-B commit performs version+record-identity+ACTIVE-state triple recheck then lazy-expiry/cheap-rechecks/preview-verdicts/consume in order; NEW tests — (a) latch-blocking `authorizeUse` that lets a concurrent `revokeToken` land mid-validate → validate denied `state-changed`, revoke succeeded (THE epoch proof); (b) same for single-use consume-vs-validate; (c) expiry sweep between phases → `state-changed`/`not-active`; (d) secret-mismatch/authorizeUse-denial paths unchanged with unchanged version; (e) hostile SPI calling `manager.getTokenState`/`revokeToken` inside `authorizeUse` — no deadlock, correct linearization; (f) `jcstress/TokenManagerStressTest` existing scenarios unmodified; (g) hostile `LxTokenInt` returning different `getTokenId()` per call — pinned local validates the claimed id consistently; (h) `secretForValidation()` dead-code decision: keep method + its `TokenSecureStorageTest:387` reflective pin (simplest) or remove both together — implementer decides, no orphaned comment left
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerModuleTest,TokenManagerModuleValidationTest,TokenValidateEpochTest,TokenSecureStorageTest,TokenScopeModuleTest,TokenSecretModuleTest'` green
  - `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests -Dtest='TokenManagerConcurrencyTest'` green
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one method restructure + carrier class + tests — the largest step alongside TSM-03; split "preview extraction" from "commit rewire" if it strains (flagged, not pre-split)

### Step TSM-06 — AUD-SEC-002 trusted-identity boundary docs
- id: TSM-06
- stage: docs
- title: Document who may supply owner/revoker identity strings; library cannot authenticate callers
- goal: The unauthenticated-claims boundary is explicit in `module-security.md` + `known-issues.md`; zero code.
- depends_on: [] (parallel-safe with all impl steps — docs-only)
- touches: `docs/core/module-security.md` (new subsection), `docs/operations/known-issues.md` (pointer entry)
- inputs: D-TSM-05; `TokenManagerModule.java:1046-1063` (`isRevokerPermitted`), `TokenAuthorizationPolicyModule` (target-id comparison, no principal); STATUS.md user decision 2026-12-17
- outputs: boundary documentation — owner/revoker are claims verified only for internal consistency (owner-equality or `PRIVILEGED_REVOKERS` membership); supplying truthful identities is the composition root's responsibility; in-process callers are already trusted (same class as the documented public-issuance limitation)
- acceptance:
  - `bash tools/docs/check-docs.sh` green
- size: one doc concern

### Step TSM-07 — Documentation sweep (claim updates)
- id: TSM-07
- stage: docs
- title: Update module-security/interfaces-security/guarantees/known-issues/CHANGELOG for snapshot + epoch two-phase + boundary + `state-changed` detail
- goal: Every doc claim touched by TSM-01..06 reflects shipped behavior; guarantees-registry statuses honest; the SPI-under-lock limitation is REMOVED (upgraded to covered) not merely documented.
- depends_on: [TSM-05, TSM-06]
- touches: `docs/core/module-security.md`, `docs/api/interfaces/security.md`, `docs/core/universal-registry.md`, `docs/testing/guarantees-registry.md`, `docs/operations/known-issues.md`, `CHANGELOG.md` — exact claim list in §1 D-TSM-06
- inputs: D-TSM-06; this section; `STATUS.md`
- outputs: updated docs incl. `**Last verified:**` footers; CHANGELOG `### Security` entry
- acceptance:
  - `bash tools/docs/check-docs.sh` green
- size: one doc concern

### Step TSM-08 — Verification sweep
- id: TSM-08
- stage: verification
- title: Full build + concurrency tier + jcstress + docs check
- goal: Prove no regression across unit/concurrency/jcstress tiers and docs integrity; jcstress `RevokeVersusValidate`/`IssueAtLimit` must pass unmodified.
- depends_on: [TSM-07]
- touches: none (verification only; fixes route back to responsible steps)
- inputs: all prior outputs; `core/pom.xml` profiles (`concurrency-tests` `:451-456`, `jcstress` `:616+`)
- outputs: verification evidence for `STATUS.md` log
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests` green
  - `mvn -B -ntp -f core/pom.xml verify -Pjcstress` — `TokenManagerStressTest` reports OK/INTERESTING-grading per pom convention; bounded smoke `-Djcstress.iters=1 -Djcstress.time=50` acceptable if full run is time-prohibitive, with the substitution recorded
  - `bash tools/docs/check-docs.sh` green
- size: one sweep

Wave analysis: TSM-01 → TSM-02 → TSM-03 sequential (all touch `TokenManagerModule.java`). TSM-04 independent — may run parallel to TSM-01..03 (disjoint `TokenRecordModule.java` + new test file). TSM-05 after TSM-03+TSM-04 (same file + needs epoch). TSM-06 parallel anytime. TSM-07 after TSM-05+TSM-06. TSM-08 last.

---

## 3. Test matrix (summary)

| area | test class | tier |
|---|---|---|
| scope snapshot (mutable foreign scope, fail-closed null/empty, identity) | `security/TokenScopeSnapshotTest` (new) or `TokenManagerModuleValidationTest` | unit |
| registration-bound scalars | `security/TokenManagerModuleTest` (extended) | unit |
| issuance hoist (pre-lock SPI, unchanged reject details) | `security/TokenManagerModuleTest`, `TokenManagerModuleValidationTest` | unit |
| record version epoch | `security/TokenRecordVersionTest` (new) | unit |
| two-phase validate / epoch recheck | `security/TokenValidateEpochTest` (new), `TokenManagerModuleValidationTest` | unit |
| SPI-outside-lock + linearization | `security/TokenManagerConcurrencyTest` (extended) | `@Tag("concurrency")` |
| revoke/validate/consume linearization | `jcstress/TokenManagerStressTest` (unmodified scenarios must pass) | `-Pjcstress` |
| secret hygiene unchanged | `security/TokenSecureStorageTest`, `TokenSecretModuleTest` | unit |

---

## 4. Migration / doc touch list

| site | file:line | action |
|---|---|---|
| scope by reference (record) | `security/TokenRecordModule.java:27,52` | none — receives normalized snapshot from manager (ctor unchanged) |
| scope by reference (handle) | `security/TokenModule.java:56` | none — same |
| record version/epoch | `security/TokenRecordModule.java:31,74-78` | NEW `VERSION` field + bump in `setState` (TSM-04) |
| issuance SPI under lock | `security/TokenManagerModule.java:543,557,573,580` | hoist per D-TSM-02/03 |
| scope stored by ref | `security/TokenManagerModule.java:586-595,621` | pass normalized snapshot |
| validate SPI under lock | `security/TokenManagerModule.java:287-343,732-835` | two-phase preview/commit per D-TSM-04; `tokenId` hoist; `"state-changed"` detail |
| SPI contract text | `interfaces/security/LxTokenTypeInt.java`, `LxTokenSecretInt.java`, `LxTokenInt.java`, `LxTokenScopeInt.java` | Javadoc accuracy clauses (TSM-05) |
| `permits` under MUTATION_LOCK | `registry/RegistryModule.java:1070-1082` | VERIFY only — self-resolves for core-issued handles; foreign-handle caveat documented |
| assertSame scope | `test/.../TokenManagerModuleTest.java:81` | → semantic equality (TSM-01) |
| docs | `docs/core/module-security.md`, `docs/api/interfaces/security.md`, `docs/core/universal-registry.md`, `docs/testing/guarantees-registry.md`, `docs/operations/known-issues.md`, `CHANGELOG.md` | D-TSM-06 claim list |

No production call-site changes required anywhere: zero callers pass mutable/custom scopes (census), and no interface signatures change.

---

## 5. Residual-risk statement (post-epoch)

After TSM-01..05 the `TOKEN_LOCK` critical sections contain ZERO user-defined code on every path: issuance callbacks hoisted (D-TSM-03), all validation SPI (`authorizeUse`, `getSecret()`/`useSecret`/`TokenSecretAction`, scope `permits`, `isSingleUse`) executes in the lock-free preview phase, and atomicity is carried by the `VERSION` epoch recheck at commit. Remaining honest residuals, all documented rather than hidden:

1. A blocking/malicious `authorizeUse` stalls only its OWN `validateToken` call — the manager-wide serialization hazard is eliminated.
2. `authorizeUse` freshness w.r.t. EXTERNAL (non-token-store) state is the SPI author's domain — identical exposure to `LxSecurityPolicyInt.authorize` outside `MUTATION_LOCK`.
3. `RegistryModule.isTokenApplicableToRegistry` can still invoke foreign scope code under registry `MUTATION_LOCK` for FOREIGN `LxTokenInt` handles only — trusted-input class, same as SEC-002.
4. The `"state-changed"` denial detail is new on `TOKEN_VALIDATION_DENIED` audit events — documented for audit consumers.

---

## 6. Constraints checklist (invariants for every step)

- Interfaces source-compatible: Javadoc only, zero signature changes.
- T-0002 DeferredResult discipline preserved: no `ProcessingResult`/audit event constructed inside `TOKEN_LOCK`; pre-lock rejections keep emitting exactly one outcome event. The two-phase validate uses a private `ValidationPreview` carrier filled lock-free and consumed inside the commit hold.
- Audit event kinds unchanged; ONE new `detail` value `"state-changed"` on `TOKEN_VALIDATION_DENIED` (documented TSM-07). `TOKEN_ISSUED` payload still carries no target.
- Lock ordering `TOKEN_LOCK → MUTATION_LOCK` unchanged; `VERSION` is a volatile int — no new locks, no new monitors.
- Compensating-issuance-cleanup and revoke/sweep semantics bit-for-bit preserved; `VERSION` bumps inside `setState` only.
- DP-3510 style: `ProcessingResult`, no exceptions, 4-space LF, no streams/lambdas/var/Optional, `for (int i...)`, UPPER_SNAKE sections, validators before other functions.
- No commits/pushes — publication is a separate explicit-request stage on `dev`.

---

## 7. Open questions for the gate

1. **Fail-closed normalization (D-TSM-01):** reject issuance on null/empty normalized scope target/ops (recommended) vs. issue a never-validatable token. Default recorded: reject. (User asked for clarification at gate — orchestrator re-asks; epoch redesign does not affect this.)
2. **`assertSame` → semantic equality** at `TokenManagerModuleTest.java:81` — unavoidable; confirm.
3. ~~`authorizeUse` residual~~ — ANSWERED: epoch redesign approved; contract clause replaced by D-TSM-04 two-phase protocol.
4. **`getMaxActiveTokens` freshness (D-TSM-03):** per-call pre-lock read (recommended) vs. registration snapshot — rejected because `RootProtectionModule` latch ordering can postdate registration.
5. **Wave preference:** TSM-04 (epoch field) and TSM-06 (SEC-002 docs) may run parallel to the TSM-01..03 chain; confirm no objection.
