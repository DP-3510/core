# PLAN — core-2-0-stage-1

- slug: `core-2-0-stage-1`
- created: 2026-12-17
- last-updated: 2026-12-17
- STATUS: APPROVED (all 32 steps APPROVED; critic loop 4/4 discharged; awaiting publication decision)

## 1. Goal

Implement audit Stage 1 for DP-3510/core: fix execution-engine partial-dispatch correctness (AUD-001) and land the universal registry / module-security / token infrastructure with secure secret storage, root protection modes, and CORE output classification (AUD-002).

## 2. Scope

Confirmed: AUD-001, AUD-002 (§4.1–§4.7), applicable cross-cutting concurrency (§10) and logging (§11) requirements for the touched subsystems.

Non-goals: AUD-003 logging interception completeness, AUD-004 HTTP memory budget, AUD-005 lifecycle/bootstrap formal model, AUD-006 retry policy, AUD-007 type validation, function inventory, CI/coverage gates, full documentation program — all deferred to follow-on initiatives per audit §14.

## 3. Current-state constraints

From `research/`: AUD-001 flaw CONFIRMED but narrowed — `terminalTaskCount==0` at `ExecutionManagerModule.java:598` fires only on mid-dispatch exception escape or non-conforming foreign SPI; built-in rejection paths synthesize per-slot FAILED first. Universal registry layer exists (ur-01..20); `ModuleSecInt`/token infra/protection modes are greenfield; `RegistryUnlockToken` is capability-by-obscurity, irrevocable, no secrets; `SecretManagerModule` is the char[] sanitization reference. `LogStatus.CORE` exists as severity; CORE-as-category needed the new `LogEventCategory` design (landed CORE-1). Reuse map: `RegistryBootstrapModule` ordering, char[] discipline, CAS exactly-once lattice.

## 4. Conventions

DP-3510 style (see `.devin/rules/dmitrij-java-style.md` pointer → `/home/main/.codex/skills/dp3510-java-style/SKILL.md` and `dp3510-coding-concepts`): ProcessingResult everywhere, no exceptions, UPPER_SNAKE sections, `Lx...Int` contracts, `...Module` impls, 4-space LF, no streams/lambdas/var/Optional, `for (int i...)` loops, terminal commands via setters, progress bars per action (nested sessions supported since 1.5.1-beta-01). Repo rules: work on `dev`, never `main`; CI green on `dev` before any promotion. Public Apache-2.0 repo — no backward-compat requirement for 2.0 (owner decision, audit §2).

## 5. Proposed structure

Three planner sections (authoritative detail lives there):
- `sections/01-execution-dispatch.md` — AUD-001: per-TaskRun `TaskDispatchState` claim + shared `WorkloadRun.pendingTaskCount`; acceptance linearization at `WorkerPoolInt.submit` return; conservative foreign-SPI fallback (never synthesize FAILED for ambiguous slots).
- `sections/02-security-token-infra.md` — AUD-002 infra: `interfaces/security/` contracts (`LxModuleSecInt`, polymorphic `LxTokenInt`, `LxTokenManagerInt`, `LxTokenSecretInt` char[] secrets), `security/` impls, token audit triple, SEC-01..06/TOK-01..05/DOC-01 + orchestrator addendum SEC-07.
- `sections/03-root-protection-core-output.md` — AUD-002 modes + CORE output: `RootProtectionModule` (STRICT/DYNAMIC_ACCESS), mode latch in `RegistryBootstrapModule.completeBootstrap`, `IN_PRIVILEGED_BATCH` bypass closure, `LogEventCategory` pipeline + `core-events.log` channel, RGP-1..4b/CORE-1..4.

## 6. Ecosystem integration

Core is L0. Downstream consumers (infra-plane-integration-sdk, services) use core artifacts; audit explicitly accepts 2.0 API breaks. Sibling repos are NOT authorized read roots — integration impact assessed from core's own public surface only; cross-repo verification deferred to consumer initiatives.

## 7. Data contracts

Frozen by SEC-01 APPROVED (`reviews/review-sec-01.md`): `interfaces/security/` — `ModuleProtectionState` (UNPROTECTED/LOCKED/UNLOCKED), `SecurityOperationKind` (READ/WRITE/LOCK/UNLOCK/PROTECT/UNPROTECT), `SecurityTokenState` (ACTIVE/REVOKED/EXPIRED), `LxSecurityPolicyInt`, `LxModuleSecInt`, `LxTokenScopeInt`, `LxTokenSecretInt` (char[] `TokenSecretAction`, no String secret), `LxTokenInt`, `LxTokenTypeInt`, `LxTokenManagerInt`. Token audit payload: `security/TokenOperationEvent` 9 fields, provably secret-free (TOK-02 APPROVED). CORE routing: `LogEventCategory` ROUTINE/CORE; CORE bypasses all-off suppression, console gate `CORE_EVENT_OUT_PUT`, file channel `core-events.log` (CORE-2 in flight).

## 8. Deployment plan

Not relevant — library repository; no deployable image. Version already `2.0.0-beta-01-SNAPSHOT`.

## 9. Control and operational surface

Env vars (builders landed/in-flight): `ROOT_PROTECTION_MODE` (STRICT default / DYNAMIC_ACCESS), `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`; `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`; `FILE_LOGGING_CORE_EVENT_OUT_PUT`, `FILE_LOGGING_CORE_EVENT_FILE_NAME`. Mode latch is one-time at `completeBootstrap`; issuance permission via `isRootTokenIssuancePermitted()`. Details in sections/02+03.

## 10. Step decomposition

Live state in `STATUS.md`. Index (deps in brackets):
- Section 01 (AUD-001): EXE-01 primitives [] → EXE-02 schedulers [EXE-01] ∥ EXE-03 strategies [EXE-01] → EXE-04 manager reconciliation [EXE-02,EXE-03] → EXE-05 test alignment → EXE-06 deterministic accounting → EXE-07 cancellation/shutdown/foreign → EXE-08 docs → EXE-09 verification sweep.
- Section 02 (AUD-002 infra): SEC-01 contracts [] → TOK-01 VOs [SEC-01] ∥ TOK-02 audit triple [SEC-01] → TOK-03 manager issuance [TOK-01,TOK-02] → TOK-04 validation/revocation → TOK-05 secure-storage+concurrency matrix; SEC-02 registry contract adoption [SEC-01] → SEC-03 token-authorized registry paths [SEC-02,TOK-04,SEC-04] → SEC-04 token manager wiring → SEC-05 → SEC-06; DOC-01; SEC-07 ModuleManager contract impl [SEC-02] (user decision).
- Section 03 (AUD-002 modes+CORE): RGP-1 mode enum/config [] → RGP-2 latch [RGP-1] → RGP-3a completeBootstrap [RGP-2] (3b issuance retarget deferred to token chain) → RGP-4a bypass closure [] → RGP-4b token migration [RGP-4a + token contract]; CORE-1 category plumbing [] → CORE-2 file channel [CORE-1] → CORE-3 emitter retag [CORE-1,RGP-2,token emitter soft] → CORE-4 docs [RGP-3,RGP-4a,CORE-3].
- Approved deviations: RGP-3 split into 3a/3b; SEC-07 added; early execution authorized by user 2026-12-17.

## 11. Verification plan

Maven build: `mvn -B -ntp -f core/pom.xml clean verify` (baseline ~1176 tests per external-audit mat-08). Test profiles exist: `slow-tests`, `concurrency-tests`, `integration-tests`, `all-tests` (mat-06). JCStress separate. Docs check: `bash tools/docs/check-docs.sh`. Exact commands confirmed during planning.

## 12. Publication plan

Purpose branch `dev`. Logically separated commits: execution-engine fix; security/token contracts; token infrastructure + secure storage; root protection + bootstrap coordination; CORE output; tests; docs. Push only on explicit user request.

## 13. Open questions

- ~~Confirm Stage-1-only scoping~~ — user implicitly confirmed by ordering execution; stages 2–5 remain follow-on initiatives.
- Relationship to in-flight `external-audit` mat/doc waves on `dev` — uncommitted license/audit-fragment changes coexist in tree; commits must be split by concern at publication.
- ~~Token infra naming/placement~~ — resolved: `interfaces/security/` contracts + `security/` impls.
- ~~`RegistryUnlockToken` fate~~ — subsumed by universal token infra in SEC-03/RGP-4b.
- Section-02 Q-1: bundled-vs-detached token proof — design supports both; bundled chosen unless audit demands detached (gate item).
- Section-02 Q-3: env token limits — resolved naturally via `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` on RootProtectionModule.
- Section-01 OQ-1..4: conservative foreign fallback, ambiguous-run WARNING semantics, engine-internal dispatch state, terminalTaskCount diagnostic-only — recorded in sections/01 for gate review.
