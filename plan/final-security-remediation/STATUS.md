# final-security-remediation — STATUS

Initiative: respond to "Final Security & Reliability Remediation Report" (reviewed commit c37835b = dev HEAD).
Repo: /home/main/Projects/Repositories/own/sdks/core, branch dev.

## Findings → disposition pipeline
| ID | Finding | Priority | Type | State |
|----|---------|----------|------|-------|
| FINAL-SEC-001 | Scope validation TOCTOU (validateScope on foreign impl, snapshot reads getters separately) | HIGH | code | verifying |
| FINAL-SEC-002 | Foreign LxTokenInt/LxTokenScopeInt callbacks under registry MUTATION_LOCK | HIGH | code/contract | verifying |
| FINAL-SEC-003 | Owner/revoker identity trust — Model A (trusted composition root) vs Model B (security context) | ARCH | user decision | pending |
| FINAL-SEC-004 | Root protection trust model — threat model A (trusted in-process) vs B (untrusted extensions) | HIGH | user decision | pending |
| FINAL-VAL-001 | Execute all test tiers: all-tests, concurrency, integration, jcstress, mutation (PIT scope!), security-scan (NVD_API_KEY) | HIGH | verification | pending |

## Constraints (from report §7 + standing rules)
- Domain-independent; no app identity providers.
- BC preserved unless user approves break (BC veto rule applies).
- Atomicity via snapshots/version rechecks; fail closed; no superficial fixes.
- Mutation testing must expand PIT target to security-critical packages (TokenManager, RegistryModule, ExecutionManager).

## Log
- 2026-12-17 intake: report received; verification researchers dispatched.

## User decisions (2026-12-17)
- SEC-003: MODEL A — trusted composition root. Docs: identities are claims; RegistryBootstrapModule is authorized production caller; review registerPrivilegedRevoker exposure; tests reflect model. NO security-context abstraction.
- SEC-004: HYBRID — close generic-mint hole only: generic issueToken must NOT issue registry-unlock type; bootstrap path stays functional; prevent type-id squatting; review replaceModule; document trusted-JVM bound + STRICT_PROTECTION ≠ sandbox. BC mandatory — inspect all issuance paths first, report impact.
- VAL-001: all-tests + concurrency-tests + integration-tests + jcstress (review outcomes) + PIT mutation EXPANDED to TokenManager/RegistryModule/ExecutionManager + Trivy on final commit + japicmp. SKIP OWASP dep-check (no NVD_API_KEY).
- Acceptance: independent final-diff review vs requirements; CI on final SHA; PIT survivors in security code reviewed.

## Steps
| ID | Scope | Deps | State |
|----|-------|------|-------|
| FSR-01 | SEC-001: snapshot-first ordering in prepareIssuancePlan + tests | — | DONE (review ACCEPT, dcaa0d08; doc-order nits → FSR-04) |
| FSR-02 | SEC-002: hoist isUnlockTokenApplicable pre-lock in mutateUnlocked + tests | — | DONE (review ACCEPT, 7e0d0985; zero foreign SPI under MUTATION_LOCK, deny details byte-identical) |
| FSR-03 | SEC-004 hybrid: gate registry-unlock issuance + anti-squat + replaceModule review + BC check | FSR-01 | DONE (re-review ACCEPT, 7575b4c5; unforgeable PRIVILEGED_TYPE_TOKEN stamp at root boundary, attack replay denied; non-blocking obs: privileged+publiclyIssuable type mintable via public issueToken → docs line in FSR-04) |
| FSR-04 | SEC-003 Model A docs + registerPrivilegedRevoker hardening review + tests | FSR-03 | DONE (review ACCEPT, 3076e568; revoker impl-only, zero prod callers, trusted-claims docs verified) |
| FSR-05 | VAL-001: all tiers + PIT expanded + Trivy + japicmp + report review | all | DONE (all tiers green: 1404/1449/1502 tests, jcstress 748/748 OK, PIT expanded security 73.6%/registry 82.4%/ExecutionManagerModule 44% kill — survivors classified in report, Trivy clean on shipped surfaces, japicmp compatible-additive, docs gate OK; report: research/fsr-05-verification.md) |
- 2026-12-17 FSR-03 review: CONDITIONAL REJECT → user decision: F1 mandatory architectural fix AT AUTHORIZATION BOUNDARY (capability, not type-id list); F2 getTypeId() inside try — mandatory; F3 docs sync. FSR-03 not resolved until alternative capability-escalation path eliminated + boundary verified.
- 2026-12-17 FSR-03 F1/F2/F3 implemented (uncommitted, dev): TokenModule carries PRIVILEGED_TYPE_TOKEN stamp (package-private ctor, unforgeable); RegisteredTokenType binds PUBLICLY_ISSUABLE + PRIVILEGED at registration; public issueToken rejects non-publicly-issuable types ("type-not-issuable") and public registerTokenType rejects RESERVED_TYPE_IDS ("reserved-type-id"); RegistryModule root UNLOCK/WRITE requires the stamp via isPrivilegedTypeTokenAuthorized; RegistryBootstrapModule.issueRootUnlockToken uses registerPrivilegedTokenType + issuePrivilegedToken; getTypeId() inside try (F2); docs synced (security.md, module-security.md, known-issues.md, registry.md api, universal-registry.md, guarantees-registry.md; check-docs.sh green). Tests: 1413/1413 green (full mvn test), concurrency profile green (RegistryConcurrencyTest flake observed once — timing-dependent non-root test, 3/3 + full-class reruns green, unrelated to change). BC: public issueToken("registry-unlock") now rejected — intentional approved behavior change; TokenModule ctor gained a param (package-private, test-only callers updated); LxTokenTypeInt gained a default method (BC-safe).
- 2026-12-17 FSR-03 re-review ACCEPT (7575b4c5): F1 capability hole closed via registration-channel stamp enforced at isPrivilegedTypeTokenAuthorized on every root path; F2/F3 verified.
- 2026-12-17 FSR-04 review ACCEPT (3076e568): Model A docs + revoker review + contract tests verified.
- 2026-12-18 FSR-05 DONE: full VAL-001 verification green — default 1404 / concurrency 1449 / integration 1502 tests all pass; jcstress 748/748 OK (direct runner, -cpu 8 -hs 768, JcstressQuietSink test-infra); PIT expanded to security.* (450 mutants, 73.6% kill), registry.* (467, 82.4%), ExecutionManagerModule (487, 44% — timeout/observability-skewed, classified non-blocking); Trivy fs clean on live manifests (findings only in gitignored plan/ evidence); japicmp MINOR compatible-additive; check-docs.sh OK. Required fix: TokenOperationEventTest skips synthetic fields (PIT probe fields broke reflection assertion). Report: research/fsr-05-verification.md.
- 2026-12-18 INITIATIVE COMPLETE: FSR-05 all tiers green (1404/1449/1502 tests, jcstress 748/748, PIT 3 scopes analyzed, Trivy clean, japicmp additive-only). Final holistic review found doc defects only (D1 stale MUTATION_LOCK claims, D2 CHANGELOG gaps, D3 typo) — fixed in 646502d. CI green on dev; merged dev→main (e9de3c8). Docs-drift sweep also landed (453df08, 2c2323c).
