# Review — DOC-01 (docs, final step of core-2.0-stage-1)

- **Step:** DOC-01 — `docs/core/module-security.md` + contract pages + registry/secrets doc updates + guarantees rows
- **Stage:** docs (final)
- **Review round:** 1
- **Date:** 2026-12-17
- **Reviewer:** independent subagent review

## Verdict: APPROVED

## Evidence inspected

### New pages vs. actual code (independent spot-check)

`docs/core/module-security.md` (231 lines) and `docs/api/interfaces/security.md`
(240 lines) were read in full and checked against the real sources:

- **Signature fidelity** — all 10 `interfaces/security` types verified
  (`core/src/main/java/io/github/dp3510/core/interfaces/security/`): 7
  interfaces (`LxModuleSecInt`, `LxSecurityPolicyInt`, `LxTokenInt`,
  `LxTokenManagerInt`, `LxTokenScopeInt`, `LxTokenSecretInt`, `LxTokenTypeInt`)
  + 3 enums (`ModuleProtectionState`, `SecurityOperationKind`,
  `SecurityTokenState`). Every documented signature matches the real
  declarations, including `checkPermission(SecurityOperationKind, Object)`,
  `issueToken(String, String, LxTokenScopeInt)`,
  `validateToken(LxTokenInt, SecurityOperationKind, String)`,
  `useSecret(TokenSecretAction)` with nested `TokenSecretAction.execute(char[])`,
  and all `LxTokenTypeInt` methods.
- **Enum values** — `UNPROTECTED/LOCKED/UNLOCKED`,
  `READ/WRITE/LOCK/UNLOCK/PROTECT/UNPROTECT`, `ACTIVE/REVOKED/EXPIRED` all
  match exactly.
- **Token-manager semantics** — verified against `security/TokenManagerModule.java`
  and `security/RegistryUnlockTokenTypeModule.java`:
  `TOKEN_STORE_ID = "core-token-registry"` (line 58), `TOKEN_LOCK` single
  monitor (line 64), `getRegistryStore()` test escape (line 85),
  `TYPE_ID = "registry-unlock"` (line 41), scope restricted to
  `{UNLOCK, WRITE}` (lines 88–127), no TTL (`getDefaultTtlMicros` → null,
  line 77), not single-use (line 80), cap via
  `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` default `8`
  (`modules/RootProtectionModule.java:22-23`, `STRICT_PROTECTION` default).
- **Facade accessors** — `ModuleManager.getTokenManager()` at
  `ModuleManager.java:451`, `getModuleRegistrySecurity()` at line 100 —
  line numbers cited in the doc are exact.
- **Bootstrap path** — `RegistryBootstrapModule.issueRootUnlockToken()` at
  line 312 returns `ProcessingResult<LxTokenInt>`; `seedDefaults` registers
  `TokenManagerModule` as typed `LxTokenManagerInt` module
  (`ModuleManagerModule.java:752`) — matches the doc.
- **JVM-limitation notes (D-SEC-10)** — `char[]`-cannot-defeat-`String`/
  heap-dump/reflection framing is accurate and links to the real
  `operations/known-issues.md` anchor "Secret material in immutable strings"
  (line 103). The Vault `String`-copy note in `secrets-management.md` was
  verified against `VaultServerAdapterModule.buildVaultRequest` (lines
  122–163): `String` copies created, nulled after use, `char[]` wiped in
  `finally`, throwable intentionally not propagated with static error
  message — doc description is faithful.
- **Mermaid** — 2 diagrams present (token lifecycle stateDiagram, authorization
  flowchart); `check-mermaid: OK` independently re-run (22 blocks / 497 files).

### Guarantees rows

`docs/testing/guarantees-registry.md` new "Root protection, tokens & core
output" section: every cited test class was verified to exist on disk —
`TokenSecureStorageTest`, `TokenManagerConcurrencyTest`,
`jcstress/TokenManagerStressTest`, `RegistryTokenAuthorizationTest`,
`RootProtectionTokenTest`, `RootProtectionModeLatchTest`,
`RegistryBootstrapProtectionModeTest`, `RegistryModuleSecurityTest`,
`ModuleManagerSecurityTest`, `SecurityContractsTest`, `TokenSecretModuleTest`,
`TokenOperationEventTest`, `CoreOutputClassificationTest`,
`LogEventCategoryTest` family all present under `core/src/test/java`.

### Census recount (module-orientation.md)

Independent grep census over `core/src/main/java/io/github/dp3510/core`:
- 105 files matching `^public interface` (doc claims 105) ✓
- 32 files matching `^public (final )?(enum|@interface)` (doc claims 32) ✓
- 223 public classes; doc splits 135 impl + 5 extends + 83 remainder = 223 ✓
- Sum 105+32+135+5+83 = 360 public types; 367 total `.java` files minus 7
  non-public files (2 event emitters + 5 package-info) = 360 ✓
- Arithmetic claim verified.

### Stale-ref sweep

`grep -rn "RegistryUnlockToken\b\|issueUnlockToken" docs/ --include='*.md'`
excluding `2.0.0/` returns exactly 3 hits, all historical "retired class no
longer exists" notes in `docs/api/interfaces/registry.md:125`,
`docs/core/module-registry.md:216`, `docs/core/universal-registry.md:52` —
acceptable per acceptance. `core/src` has zero `RegistryUnlockToken`/
`issueUnlockToken` references outside `RegistryUnlockTokenTypeModule`.

### Env count

122 is consistent across `docs/README.md:23,37`,
`docs/development/onboarding.md:97,159`,
`docs/reference/configuration/README.md:10,386`, and the guarantees-registry
footer link text.

### docs/2.0.0/ isolation

`git diff docs/2.0.0/components/HttpClients.md` shows only the SEC-001
double-opt-in (`TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`) row change — predates
DOC-01 as claimed; no other `docs/2.0.0/**` edits.

### Other claimed touches

- `docs/core/README.md` index row for `module-security.md` added; stale
  `RegistryUnlockToken` mention in the `universal-registry.md` row replaced.
- `docs/api/README.md` totals updated: 99 `interfaces/` files (91 `Lx*Int` +
  `Processing` + 7 enums) + 11 `execution/spi` = 110 types — independently
  verified (91 Lx files, 11 spi interfaces + package-info).
- `CHANGELOG.md` entries for root protection, CORE log category, and the
  security/token wave present and accurate.
- `docs/core/logging/FileLogging.md` documents `core-events.log` /
  `FILE_LOGGING_CORE_EVENT_OUT_PUT` / `FILE_LOGGING_CORE_EVENT_FILE_NAME`
  consistently with the guarantees row.

### Verification command re-run

`bash tools/docs/check-docs.sh` — **PASS** (independently produced):
markdownlint 0 issues / 497 files, check-links OK, check-mermaid OK (22
blocks), check-freshness OK, "docs checks: OK".

## Findings

None blocking. No deviations from the approved plan, spec §3 Step DOC-01, or
house doc conventions (`templates/subsystem-page.md` shape, `**Last verified:**`
footers present on both new pages).

## Non-blocking observations

- Implementer report said "guarantees-registry.md +5 rows"; the diff actually
  adds a 12-row "Root protection, tokens & core output" section (earlier
  rows landed with prior steps' doc updates in the same uncommitted tree).
  Cosmetic reporting discrepancy only — content verified correct.
- `docs/api/interfaces/security.md` usage snippet correctly notes the
  impl-only cast boundary (`((RegistryModule) rootRegistry).requestUnlock(token)`)
  matching the documented trust model.

## Follow-up

No further review pass required for DOC-01. Step is complete; pipeline may
proceed to close/publication per orchestrator decision.
