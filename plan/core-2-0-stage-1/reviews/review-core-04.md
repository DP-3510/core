# Review — CORE-4 (docs), round 2 (re-review after fix cycle)

- Step: CORE-4 — Document root protection modes, token requirements, CORE category, new env vars
- Stage: docs · Review round: 2 (round 1 = CHANGES_REQUESTED; round-1 findings summarized below)
- Date: 2026-12-17
- Reviewer: independent subagent review

## Verdict: APPROVED

Both round-1 blocking findings are resolved correctly against the current tree, and the
acceptance gate `bash tools/docs/check-docs.sh` passes (re-run by this reviewer).

## Round-1 findings → resolution

1. **B-1 stale "open policy / in-flight" claims — FIXED.**
   - `docs/core/universal-registry.md`: Source header now lists
     `RootRegistrySecurityPolicyModule`; contract row (`:43`) states the production root runs the
     fail-closed `RootRegistrySecurityPolicyModule`, `OpenSecurityPolicyModule` is the default
     only for policy-less registries; root-privilege bullet (`:148-159`) now accurately describes
     `LxTokenInt` → `TokenAuthorizationPolicyModule` → `LxTokenManagerInt.validateToken`,
     `null` permitted only for `LOCK`, non-token credentials denied. Verified against
     `security/RootRegistrySecurityPolicyModule.java:43-117` and
     `RegistryManagerModule.createWithRootRegistry` (`registry/RegistryManagerModule.java:299-318`,
     used by `RegistryBootstrapModule.processing():76`) — the doc now matches landed code.
   - `docs/operations/known-issues.md:253-266`: bullet retitled "Root protection is
     token-gated end to end"; residual limitation correctly narrowed to test-scoped escapes
     (`getRegistryStore()`, `clearForTests()`).
   - `docs/testing/guarantees-registry.md:132`: root-mutation row upgraded to `covered`,
     citing `RootProtectionTokenTest` — verified the class exists and genuinely exercises the
     production factory root (`createWithRootRegistry`) with valid/revoked/expired/foreign-scope
     token scenarios, exactly-one-denial, and revoke-vs-mutate linearization
     (`core/src/test/.../registry/RootProtectionTokenTest.java:39-40,60-318`). Status upgrade is
     justified, not inflated.
   - `guarantees-registry.md:134`: `documented-limitation` row correctly re-scoped to
     test-scoped escapes + open-policy default for registries built without a policy argument —
     accurate per `RegistryModule` ctor default (`new OpenSecurityPolicyModule()` when null).
   - No remaining "open policy in-flight" claims in the evergreen tree (grep-verified;
     only unrelated "in-flight" usages remain).

2. **B-2 env-var count — FIXED.**
   - `docs/reference/configuration/README.md:10` now "**122 variables**", `:386` "(122 pages)";
     `docs/testing/guarantees-registry.md:160` "all 122 env vars".
   - Reviewer independently re-counted: 122 distinct `environment.parse*` names in
     `core/src/main/java` (incl. lowercase `mTLS_ENABLED`) = 122 per-variable pages under
     `docs/reference/configuration/variables/` (1:1). No stray "119" remains outside
     `docs/2.0.0/**`.

## Evidence inspected (round 2)

- `git diff`/`grep` of the corrected sections in `universal-registry.md`, `known-issues.md`,
  `guarantees-registry.md`, `configuration/README.md`.
- Code cross-check: `RootRegistrySecurityPolicyModule.java:43-117`,
  `RegistryManagerModule.java:299-318`, `RegistryBootstrapModule.java:76`,
  `RegistryModule` open-policy default ctor path.
- Test citation check: `RootProtectionTokenTest.java` exists and pins the production-root
  token pipeline.
- Env census: `grep -rhoE 'parse[A-Za-z]+\("[A-Za-z_0-9]+"' core/src/main/java` → 122 unique;
  `find docs/reference/configuration/variables -name '*.md' ! -name README.md` → 122.
- `bash tools/docs/check-docs.sh` re-run: markdownlint 0 issues, links OK, mermaid OK,
  freshness OK — "docs checks: OK".

## Round-1 record (summary)

Round 1 verdict was CHANGES_REQUESTED on two factual defects: (B-1) docs claimed the production
root still ran the open security policy with token wiring "in flight" while
`RootRegistrySecurityPolicyModule` was already wired via `createWithRootRegistry`; (B-2) env-var
count stated 119 vs the real 122 (three SEC/BUG client vars omitted). Both are now corrected.

## Non-blocking observations (carried forward, unchanged)

- Stale `RegistryUnlockToken` references remain in `docs/architecture/module-orientation.md:233`,
  `docs/core/module-registry.md:213`,
  `docs/core/module-registry/examples/custom-locked-store.md:88,114` — deferred to DOC-01 per the
  implementer; keep on that step's checklist.
- `docs/2.0.0/components/HttpClients.md` edit (SEC-001 override note) is outside CORE-4's declared
  touches; harmless, noted for publication split attribution.
- RGP-4b remains IMPLEMENTING; if it changes root-policy behavior further, evergreen docs may need
  a follow-up touch — current text accurately describes the landed state.

## Re-review

Not required — step is APPROVED.
