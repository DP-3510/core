# PLAN — token-security-remediation

- slug: `token-security-remediation`
- created: 2026-12-17
- last-updated: 2026-12-17
- STATUS: DRAFT (awaiting gate approval)
- work type: `sec`
- purpose branch: `dev` (public repo — `dev` first, CI green before any `main` promotion; never commit to `main`)

## 1. Goal

Remediate the three confirmed/dispositioned findings of the "CORE — Engineering Security Audit Report — Universal Token Infrastructure" inside DP-3510/core's token infrastructure (`security/`, `interfaces/security/`, `registry/RegistryModule.java` call sites, security tests, and the token-security doc surface):

- **AUD-SEC-001 (CONFIRMED):** `LxTokenScopeInt` was retained by reference at issuance — a mutable foreign scope impl could flip `permits()`/`getTargetSecurityId()` post-issuance (privilege escalation, revocation evasion, audit forgery). Fix: normalize-at-issuance immutable `TokenScopeModule` snapshot stored in BOTH record and handle.
- **AUD-SEC-002 (DISPOSITIONED by user 2026-12-17):** owner/revoker identity strings are unauthenticated claims; a library cannot authenticate callers. Docs-only: document the trusted-identity boundary. No credential machinery.
- **AUD-SEC-003 (CONFIRMED):** user-defined `LxTokenTypeInt`/`LxTokenInt`/`LxTokenSecretInt` SPI callbacks execute inside `TOKEN_LOCK`. Fix (gate-approved epoch redesign): hoist every callback that CAN safely leave the critical section (cheap type getters snapshotted at registration, `validateScope`, `getMaxActiveTokens`, scope normalization on issuance), and restructure `validateToken` into a two-phase preview/commit protocol — a `VERSION` epoch field on `TokenRecordModule` bumped on every transition lets ALL remaining user SPI (`authorizeUse`, `getSecret()`/`useSecret`, scope `permits`) run outside `TOKEN_LOCK` while the commit revalidates version+state atomically under the lock. After remediation `TOKEN_LOCK` contains zero user code on every path.

## 2. Scope

In scope: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java`, `TokenRecordModule.java`, `TokenModule.java`, `TokenScopeModule.java`, `RegistryUnlockTokenTypeModule.java` (only if needed), `core/src/main/java/io/github/dp3510/core/interfaces/security/{LxTokenTypeInt,LxTokenScopeInt,LxTokenInt,LxTokenSecretInt}.java` (Javadoc contract clauses only — no signature changes), `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java:1070-1082` (verify-only; expected no code change), token security tests under `core/src/test/java/io/github/dp3510/core/security/` (+ `jcstress/TokenManagerStressTest.java` verification), and docs `docs/core/module-security.md`, `docs/api/interfaces/security.md`, `docs/core/universal-registry.md`, `docs/testing/guarantees-registry.md`, `docs/operations/known-issues.md`, `CHANGELOG.md`.

Non-goals: AUD-SEC-002 implementation (user-excluded); changes to `LxRegistryInt`/`LxTokenManagerInt` signatures; any repo outside `core`; commits/pushes (publication only on explicit request, split by concern, on `dev`). The epoch redesign stays inside `security/` + `interfaces/security/` Javadoc — `TokenRecordModule` is internal (in-memory store payload, no serialization), so the `VERSION` field is backward-compatible.

## 3. Current-state constraints

Verified by `research/token-internals.md` + `research/call-paths.md` (2026-12-17):

- Scope stored by reference in 3 places: `TokenRecordModule.java:27,52` (ctor `:52`, `getScope()` `:60`), `TokenManagerModule.java:586-595` (record) + `:621` (handle), `TokenModule.java:56`. Live-read sites: `validateTokenLocked` `permits` gate `:776-777`, `revokeTokensForTargetLocked` `getTargetSecurityId` `:712-713`, audit fields `:670-671,:945-956,:980-991`, `RegistryModule.isTokenApplicableToRegistry` `:1075-1077`.
- `TokenScopeModule` is ALREADY immutable (defensive copy + `unmodifiableSet`); exposure is foreign `LxTokenScopeInt` impls only. Zero production callers pass mutable/custom scopes — only `RegistryBootstrapModule.issueRootUnlockToken` (built-in immutable scope). Fix is behavior-neutral for all in-repo callers.
- SPI under `synchronized(TOKEN_LOCK)` (`TokenManagerModule.java:161`): issuance-only `validateScope` `:543`, `getMaxActiveTokens` `:557`, `getSecretLengthChars` `:573`, `getDefaultTtlMicros` `:580`; every `validateToken`: `scope.permits` `:777`, `authorizeUse` `:789`, `isSingleUse` `:826`, plus presented-handle `token.getSecret().useSecret` `:803-812` and `token.getTokenId()` `:746`.
- `getMaxActiveTokens` must NOT be registration-snapshotted: `RegistryUnlockTokenTypeModule.getMaxActiveTokens` (`RegistryUnlockTokenTypeModule.java:58-71`) lazily resolves `RootProtectionModule.ROOT_PROTECTION_MAX_ACTIVE_TOKENS`, which latches during `completeBootstrap` — registration can precede the latch.
- Precedent to copy: `type.getTypeId()` is already read OUTSIDE the lock in `registerTokenType` `:95`; `LxSecurityPolicyInt.authorize` runs outside `MUTATION_LOCK` in `RegistryModule.checkPermission` (`RegistryModule.java:238`).
- Lock ordering `TOKEN_LOCK → MUTATION_LOCK` (leaf) is proven; no ABBA in core. Hazards are user-callback blocking/lock-acquisition and availability (a slow `authorizeUse` serializes ALL token ops).
- `TokenManagerModuleTest.java:81` asserts `assertSame(scope, token.getScope())` — must change to semantic equality (snapshot is a new instance). `TokenManagerModuleTest.java:40` `assertSame(type, requireTokenType(...))` must KEEP passing → `requireTokenType` must keep returning the raw registered `LxTokenTypeInt`.
- Interfaces have NO `unregisterTokenType` — the type map is add-only; an inside-lock identity recheck is cheap defense, not a correctness requirement.
- `RegistryModule.java:1075-1077` calls `scope.permits` on the PRESENTED handle's scope under registry `MUTATION_LOCK`. After SEC-001 all core-issued handles carry built-in `TokenScopeModule` (cheap, no user code) → the core path self-resolves; a FOREIGN `LxTokenInt` handle can still return a foreign scope — same trusted-identity class as SEC-002, documented not fixed.
- **Gate revision (2026-12-17):** user REJECTED the contract-clause residual for `authorizeUse`/`useSecret` — full SPI evacuation via epoch two-phase `validateToken` is REQUIRED. `TokenRecordModule` is an in-memory `RegistryModule` payload (not `Serializable`, no persistence path) → a `VERSION` field is backward-compatible. New `"state-changed"` denial detail on `TOKEN_VALIDATION_DENIED` audit events.
- Settled, do not re-litigate: public `issueToken` bypasses the STRICT issuance gate (documented `module-security.md:95-105`, `known-issues.md`); replaceable token manager = swappable oracle (`module-security.md:41-48`); `getRegistryStore()` escape (`TokenManagerModule.java:77-85`).

## 4. Conventions

DP-3510 style (pointer rules → `/home/main/.codex/skills/dp3510-java-style/SKILL.md`, `dp3510-coding-concepts`): `ProcessingResult<T>` everywhere, never throw, `LogStatus` severity, UPPER_SNAKE member sections, validators before other functions, `Lx*Int` contracts, `...Module` impls, 4-space LF, no streams/lambdas/var/Optional/records, `for (int i...)` loops, T-0002 DeferredResult discipline (critical sections fill private carriers; every `ProcessingResult`/audit event constructed AFTER monitor release). Interfaces stay SOURCE-COMPATIBLE — Javadoc/contract clauses only, zero signature changes (research confirms). English corrections applied to touched text. Work on `dev`; split commits by concern at publication; push only on explicit request.

## 5. Proposed structure

One planner section (authoritative detail):
- `sections/01-remediation.md` — design decisions D-TSM-01..06 (D-TSM-04 = epoch two-phase validate protocol), step decomposition TSM-01..08, test matrix, migration/doc touch list, residual-risk statement, open questions for the gate.

## 6. Ecosystem integration

Core is L0; downstream repos (infra-plane-integration-sdk, services) consume the artifact. All changes are behavior-compatible for conforming callers: scope snapshot is transparent for built-in `TokenScopeModule` inputs (only object identity changes), SPI hoisting preserves per-call semantics except the three snapshotted scalars which become registration-bound (contract-documented). No signature changes → no downstream source impact. Cross-repo verification deferred to consumer initiatives (same posture as stage-1).

## 7. Data contracts

No contract shape changes. `interfaces/security/` Javadoc gains SPI invocation-boundary clauses: callbacks (`authorizeUse`, `useSecret`, scope `permits`) are invoked OUTSIDE the token lock during two-phase `validateToken`; the record `VERSION` epoch recheck preserves atomicity — exact clause text specified in section 01. `LxTokenManagerInt` pipeline ORDER is UNCHANGED (exists → ACTIVE/not-expired → scope permits → `authorizeUse` → constant-time secret match → single-use consume); execution becomes preview (lock-free) → version-verified commit (under `TOKEN_LOCK`).

## 8. Deployment plan

Not applicable — library repository, no deployable artifact. Version remains `2.0.0-beta-01-SNAPSHOT`.

## 9. Control and operational surface

No new env vars, commands, or modules. Audit event kinds/payloads unchanged. The only operator-visible change is documentation of the SPI contract clause and the SEC-002 trusted-identity boundary.

## 10. Step decomposition

Live state in `STATUS.md`. Index (deps in brackets):
- TSM-01 immutable scope snapshot @ issuance [ ] — AUD-SEC-001 impl + tests (incl. `assertSame`→semantic fix).
- TSM-02 token-type policy snapshot holder [TSM-01] — cheap getters bound at `registerTokenType` outside `TOKEN_LOCK`.
- TSM-03 `issueToken` critical-section restructure [TSM-02] — `validateScope`/`getMaxActiveTokens`/scope-normalization hoisted pre-lock; inside-lock type-identity recheck + atomic limit/insert preserved.
- TSM-04 record `VERSION` epoch field [] — parallel-safe (`TokenRecordModule.java` + new test file, disjoint from the TokenManagerModule chain).
- TSM-05 two-phase `validateToken` epoch recheck [TSM-03, TSM-04] — ALL user SPI outside `TOKEN_LOCK`; `"state-changed"` detail; interface Javadoc accuracy clauses.
- TSM-06 AUD-SEC-002 trusted-identity boundary docs [] — docs-only, parallel-safe.
- TSM-07 documentation sweep [TSM-05, TSM-06] — module-security/interfaces/security/guarantees/known-issues/CHANGELOG claim updates (SPI-under-lock limitation REMOVED, upgraded to covered).
- TSM-08 verification sweep [TSM-07] — `clean verify`, `-Pconcurrency-tests`, `-Pjcstress` (existing `RevokeVersusValidate`/`IssueAtLimit` must pass unmodified), docs check.

## 11. Verification plan

- `mvn -B -ntp -f core/pom.xml clean verify` (baseline ~1176 tests).
- `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests` (re-includes `@Tag("concurrency")`; `TokenManagerConcurrencyTest`).
- `mvn -B -ntp -f core/pom.xml verify -Pjcstress` — full JCStress run incl. `jcstress/TokenManagerStressTest.RevokeVersusValidate`/`IssueAtLimit` linearization (existing scenarios must pass UNMODIFIED — the epoch recheck preserves exactly-one-success); bounded smoke allowed during development: `-Djcstress.iters=1 -Djcstress.time=50` (opt-in profile, `core/pom.xml:616+`).
- `bash tools/docs/check-docs.sh` for doc steps.
- New/updated tests: mutable-foreign-scope snapshot test, fail-closed null/empty foreign scope test, registration-snapshot semantics test, `assertSame` migration.

## 12. Publication plan

Purpose branch `dev` (repo AGENTS.md: never work on `main`; CI green on `dev` before promotion). Logically separated commits at publication: (1) SEC-001 scope snapshot + tests, (2) SEC-003a/b SPI hoisting (holder + issuance restructure) + tests, (3) SEC-003c epoch field + two-phase validate + tests, (4) SEC-002 boundary docs, (5) docs sweep, (6) changelog. Push/PR only on explicit user request.

## 13. Open questions

Gate items (full detail in section 01 §7):
1. **Fail-closed normalization:** reject issuance when the normalized snapshot has null/empty target or ops (recommended — no dead credentials) vs. issue a token that can never validate. Default: reject. (User requested clarification at the previous gate — orchestrator re-asks; epoch redesign does not affect this.)
2. **`assertSame` test change:** `TokenManagerModuleTest.java:81` becomes semantic-equality assertions — confirm acceptable (unavoidable consequence of snapshotting).
3. ~~`authorizeUse` design choice~~ — ANSWERED at gate: epoch-based two-phase redesign approved; contract-clause residual rejected.
4. **`getMaxActiveTokens` freshness:** per-`issueToken`-call pre-lock read (recommended; preserves lazy RootProtection resolution) vs. registration snapshot (rejected — latch ordering makes it wrong).
5. **Parallelism:** TSM-04 (epoch field) and TSM-06 (SEC-002 docs) may run parallel to the TSM-01..03 chain — confirm wave preference.
