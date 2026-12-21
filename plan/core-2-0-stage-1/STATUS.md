# STATUS — core-2-0-stage-1

- Initiative: `core-2-0-stage-1`
- Title: Core 2.0 Stage 1 — Critical Correctness and Security Foundations (AUD-001 execution dispatch + AUD-002 universal registry/security/token infrastructure + CORE output)
- State: COMPLETE (awaiting publication decision — no commits made per git rule)
- Stage: implementation complete; critic loop done; approval gate pending
- Work type: `impr` (mixed fix/dev/sec content; purpose branch `dev` per repo rule)
- Purpose branch: `dev` (never `main`; merge to `main` only after green CI on `dev`)
- Baseline: `1121ceb18ced432e6ad459993f86a84b530b3924` on `origin/main` (merge of dev tip `8aced6a`); audited version `2.0.0-beta-01-SNAPSHOT`
- Source spec: user-pasted "Core 2.0 — Engineering Remediation Audit" (2026-12-16), sections AUD-001, AUD-002, §10–§11 cross-cutting, §14 Stage 1
- Target repository: `/home/main/Projects/Repositories/own/sdks/core` (read+write)
- Authorized read-only research roots: target repo only. No sibling-repo read access authorized.
- Mailbox: `orch/` present; T-0001/T-0002 DONE; no OPEN tasks. Pipeline runs as direct user request, not a mailbox task.
- Last updated: 2026-12-17 (all 32 steps APPROVED; critics C1–C4 reported; DOC-01 critic-2 patch in flight)

## Scope decision (intake)

The audit is a 5-stage program (§14). This initiative covers **Stage 1 only**:

- AUD-001 — Execution Engine partial dispatch correctness (critical).
- AUD-002 — Universal Registry Architecture, Universal Module Security Contract, Universal Polymorphic Token Infrastructure, Secure Token Storage/Memory Sanitization, Root Protection (STRICT_PROTECTION / DYNAMIC_ACCESS one-time mode), CORE output classification (§4.1–§4.7 of the audit).

Stages 2–5 (AUD-005 lifecycle/bootstrap, AUD-007 type validation, AUD-004 HTTP memory budget, AUD-006 retry policy, AUD-003 logging interception completeness, full verification/docs/CI) are follow-on initiatives to be planned after Stage 1 lands, since they depend on Stage 1 architecture (CORE category, token infra, module security contract). Recorded as an open question at the planning gate.

## Overlap map (existing initiatives — must not duplicate)

| initiative | state | relevance |
|---|---|---|
| `universal-registry` | ur-01..ur-20 all APPROVED; acceptance sweep done; publication state to verify | Already delivered: `interfaces/registry/` contracts, `core/registry/` RegistryModule/RegistryManagerModule/RegistryOperationEvent emitter, `RegistryUnlockToken` capability, `RegistryBootstrapModule`, root LOCK + token-gated root mutations, registry concurrency tests, `docs/core/universal-registry.md`. Stage 1 AUD-002 builds ON this — generalizes security to `ModuleSecInt`, replaces/extends token capability with universal token infra, adds CORE output category. |
| `execution-management` | APPROVED — EXECUTING | Built the execution engine (`core/execution/`): ExecutionManagerModule, ExecutionWorkerPoolModule, ActiveWorkloadRun, schedulers/strategies. AUD-001 is a correctness fix on top of this code. |
| `external-audit` | APPROVED — EXECUTING (fix/ki/mat/doc waves; ki wave committed on dev unpushed) | Prior external audit of same repo; fix-01..13 touched execution admission/dispatch. AUD-001's `terminalTaskCount == 0` flaw may be residual or new — research must verify against current source. Its mat/doc waves still in flight — coordinate, don't collide. |
| `module-registry`, `interfaces-reorg`, `nested-progress-bars`, others | various | Lower direct overlap; researchers should skim STATUS files only if a finding touches them. |

## Current stage summary

Intake done. Next: parallel research wave (execution engine dispatch path; registry/security/token current state; logging pipeline + output categories; prior-initiative artifacts). Then group planning → critic loop → user gate.

## Step table

| id | stage | state | review | notes |
|---|---|---|---|---|
| R1 | research | DONE | - | execution dispatch path vs AUD-001 → research/execution-dispatch.md. Headline: flaw CONFIRMED but narrowed — terminalTaskCount==0 heuristic at ExecutionManagerModule.java:598 fires only on mid-dispatch exception escape or non-conforming foreign SPI; all built-in rejection paths synthesize per-slot FAILED first |
| R2 | research | DONE | - | registry/security/token inventory vs AUD-002 → research/registry-security-token.md. Headline: universal registry layer exists (ur-01..20 committed); ModuleSecInt/token-infra/STRICT-DYNAMIC modes are greenfield; RegistryUnlockToken is capability-by-obscurity, irrevocable, no secrets; SecretManagerModule is the char[] sanitization reference |
| R3 | research | DONE | - | logging pipeline + CORE output → research/logging-pipeline.md. Headline: LogStatus.CORE exists as severity w/ own toggles; CORE-as-category needs design fork (new LogEvent field vs retag); suppression point LogEventProcessorModule.java:35; interceptor register TOCTOU at LogEventPipelineModule.java:63-66 |
| R4 | research | DONE | - | prior initiatives + lifecycle → research/prior-art-lifecycle.md. Headline: REUSE map — RegistryBootstrapModule ordering, char[] discipline, LogStatus.CORE, CAS exactly-once lattice all reusable; mode-latch timing and mutateUnlocked-under-DYNAMIC_ACCESS are open questions |
| P-A | planning | DONE | - | sections/01-execution-dispatch.md delivered by f447b152: TaskDispatchState per-TaskRun model + shared pendingTaskCount; EXE-01..09 chain; OQ-1..4 recorded |
| P-B | planning | DONE | - | sections/02-security-token-infra.md delivered by 2b0476e8: LxModuleSecInt + polymorphic LxTokenInt infra, char[] secrets; SEC-01..06/TOK-01..05/DOC-01; Q-1/Q-3/Q-6 open (Q-6 resolved YES → SEC-07) |
| P-C | planning | DONE | - | sections/03-root-protection-core-output.md delivered: mode latch in completeBootstrap, STRICT/DYNAMIC issuance-policy split, IN_PRIVILEGED_BATCH bypass closure, LogEventCategory design, 8 steps (RGP-1..4b, CORE-1..4) |
| RGP-1 | implementation | APPROVED | review-rgp-01.md (r1) | reviewer re-ran tests 9/0/0 + compile green; 5 non-blocking nits |
| RGP-4a | implementation | APPROVED | review-rgp-4a.md (r1) | reviewer re-ran 31/31 tests + compile green; guard placement/flag lifecycle/concurrency verified; 2 integration-test failures confirmed as intended fallout → owned by RGP-3a |
| CORE-1 | implementation | APPROVED | review-core-01.md (r1) | reviewer re-ran 41+11 tests + compile green; ROUTINE byte-identical, CORE bypass only in processor, sink delegation verified |
| SEC-01 | implementation | APPROVED | review-sec-01.md (r1) | reviewer re-ran compile + 7/7 tests green; all 10 contracts verified line-by-line vs §2 sketches; no String secret; contracts frozen |
| TOK-01 | implementation | APPROVED | review-tok-01.md (r1) | reviewer re-ran 12/12 + compile green; secret paths audited airtight; 4 non-blocking notes forwarded to TOK-03/04 |
| TOK-03 | implementation | APPROVED | review-tok-03.md (r1) | reviewer audited secret paths line-by-line; 29/29 isolated tests green; deviations adjudicated acceptable; D-SEC-6 manager-wide cap DEFERRED (optional, per-type limits only in stage 1) |
| TOK-04 | implementation | APPROVED | review-tok-04.md (r1) | reviewer re-ran 20/20 + compile green; secret confinement/validation order/revocation rules verified; 6 non-blocking notes |
| TOK-05 | implementation | APPROVED | review-tok-05.md (r1) | reviewer re-ran 10/10+3/3 + own jcstress 136/136; all 8 §4.3.11 items genuinely covered; deviations adjudicated |
| SEC-04 | implementation | APPROVED | review-sec-04.md (r1) | reviewer verified seed-in-atomic-batch/replaceability/accessor/lazy-registration; 28 tests green |
| SEC-03 | implementation | APPROVED | review-sec-03.md (r1) | reviewer: compile+51 unit+7 concurrency+18 integration green; all 4 deviations accepted; forwarded O-1/O-2 to RGP-4b, O-3 rescope to SEC-05 |
| SEC-07 | implementation | APPROVED | review-sec-07.md (r1) | reviewer re-ran 34/34 + compile green; view pattern exact, token-free functional ops proven, UNPROTECTED unreachable |
| EXE-02 | implementation | APPROVED | review-exe-02.md (r1) | reviewer verified diff directly; mark ordering/shared counter/reconcile confirmed; 27 tests green |
| EXE-04 | implementation | APPROVED | review-exe-04.md (r1, conditional on sibling compile) | reviewer verified three-way decision vs D-EXE-4/6 exactly; terminalTaskCount diagnostic-only; isolated javac + 11 manual tests green; 3 regression failures = expected EXE-05 fallout |
| EXE-03 | implementation | APPROVED | review-exe-03.md (r1) | reviewer re-ran 27/27 + compile green; shared-counter/mark-ordering/partition-consistency verified; 1 plan-level edge flagged for EXE-06/07 (null-slot double-decrement, test-only reachability) |
| CORE-3 | implementation | APPROVED | review-core-03.md (r2) | completion agent fixed missing emitManagementResult + ShutdownController/CoreStarter retags + 2 test classes; reviewer re-verified compile + 56/56 green; judgment calls adjudicated acceptable |
| SEC-02 | implementation | APPROVED | review-sec-02.md (r1) | reviewer confirmed generics clash real + view deviation minimal-correct; 28+7 tests green; 2 downstream notes forwarded (double-gate, null-auth branch for SEC-03) |
| TOK-02 | implementation | APPROVED | review-tok-02.md (r1) | reviewer re-ran 7/7 + compile green; 9-field spec exact, no-secret proven, emitter mirrors registry precedent |
| RGP-2 | implementation | APPROVED | review-rgp-02.md (r1) | reviewer re-ran 14 tests + compile green; latch rules/T-0002/volatile verified |
| RGP-3a | implementation | APPROVED | review-rgp-03a.md (r1) | reviewer re-ran 35 tests green; latch ordering/ur-04 invariant/test migrations verified; RegistryBootstrapModule.java freed → CORE-3 unblocked |
| EXE-01 | implementation | APPROVED | review-exe-01.md (r1) | reviewer forced recompile -Werror green + 2/2 tests; CAS rules verified line-by-line; zero call-site changes confirmed; 4 non-blocking notes for EXE-06/07 |
| CORE-2 | implementation | APPROVED | review-core-02.md (r1) | reviewer re-ran 18+10+34 tests green; CORE file channel verified, ROUTINE byte-identical |
| EXE-05 | implementation | APPROVED | review-exe-05.md (r1) | reviewer verified marking-contract intent (not expectation hack); flipped assertion is correct D-EXE-4 behavior; 13+9 green |
| EXE-06 | implementation | APPROVED | review-exe-06.md (r1) | reviewer ran 9/9 green; determinism of S6/S9 verified against production code; fakes don't bypass code under test |
| EXE-07 | implementation | APPROVED | review-exe-07.md (r1) | reviewer independently re-ran 5/5 concurrency + 25/25 all-tests green; S10–S12b scenarios verified line-by-line; no sleeps |
| EXE-08 | implementation | APPROVED | review-exe-08.md (r1) | reviewer verified all 6 docs vs actual code line-by-line; mermaid valid; check-docs.sh re-run PASS; SPI javadoc EXE-01 claim confirmed |
| EXE-09 | implementation | APPROVED | exe-09-verification (agent report) | clean verify 1364/1364 green; targeted concurrency 29/29; -Pconcurrency-tests verify 1406/1406; first-run NoClassDefFound = concurrent target/ interference, resolved on retry — AUD-001 COMPLETE |
| SEC-05 | implementation | APPROVED | review-sec-05.md (r1) | reviewer verified D2 matrix exact, gate ordering, no bypass; 28 integration tests green; foreign-manager fail-closed noted |
| SEC-06 | implementation | APPROVED | sec-06-verification (agent report) | fresh evidence: clean verify 1364/1364, -Pconcurrency-tests 1406/1406, grep zero legacy refs, registry suites 33+28 green; sweep was absorbed by SEC-03/05 |
| RGP-3b | implementation | APPROVED | absorbed-by SEC-03+SEC-05 | issuance retarget + isRootTokenIssUancePermitted gating — entire RGP-3b scope delivered and reviewed under SEC-03/SEC-05 |
| RGP-4b | implementation | APPROVED | review-rgp-4b.md (r1) | reviewer verified O-1/O-2 closed, adversarial bypass checks clean, 45+13+28+11 tests green; open-policy direct-construction remains documented trust-boundary limitation |
| CORE-4 | implementation | APPROVED | review-core-04.md (r2) | r1 CHANGES_REQUESTED (stale open-policy claims + env count 119→122) → fixed → r2 APPROVED; check-docs.sh PASS |
| DOC-01 | implementation | APPROVED | review-doc-01.md (r1) | reviewer verified signatures/semantics/census arithmetic line-by-line; stale-ref sweep clean; check-docs.sh re-run PASS 497 files |

## Deviation log

- 2026-12-17 intake: scoped initiative to audit Stage 1 only (AUD-001 + AUD-002 + cross-cutting §10–11 applicable parts). Rationale: audit §14 mandates staged order; later stages depend on Stage 1 contracts. Flagged for user confirmation at planning gate.
- 2026-12-17 user order: "start already executing planned parts, there is no need to wait" — execution began on section-03 steps with `depends_on: []` (RGP-1, RGP-4a, CORE-1) while planners A/B finish sections 01/02 and before the full-plan approval gate. Steps dependent on unfinished sections (EXE-*, SEC-*/TOK-*, RGP-2/3/4b, CORE-2/3/4) remain gated on their `depends_on`. Plan-immutability rule relaxed for this partial execution; full PLAN.md assembly + critic loop still required before dependent waves.
- 2026-12-17 user decision: section-02 open question Q-6 resolved YES — `ModuleManager`/`ModuleManagerModule` must implement `LxModuleSecInt` in stage 1. Added as step SEC-07 (depends_on SEC-02); spec appended to sections/02 §9.
- 2026-12-17 all 3 planner sections delivered (P-A DONE); PLAN.md assembled with step index; EXE-01 launched (depends_on []). Remaining pipeline obligations: critic loop (4 critics) + full-plan approval gate — execution continues per-step on `depends_on` per user early-execution order.
- 2026-12-17 SEC-02 deviation ACCEPTED: `RegistryModule` exposes `getSecurityContract()` (private `SecurityContractView implements LxModuleSecInt`) instead of direct `implements` — `LxRegistryInt.requestLock()`/`LxModuleSecInt.requestLock()` have incompatible generic returns (RegistryLockState vs ModuleProtectionState) under -Werror. Same view pattern applies to SEC-07 (ModuleManagerModule). Downstream steps use `registry.getSecurityContract()`.
- 2026-12-17 agent-loss event: 5 background agents (reviewers of TOK-03/SEC-07/EXE-02/EXE-03/CORE-3 + implementers of EXE-02/CORE-3) vanished without completion notifications; their file changes persisted in the working tree. Fresh reviewers launched for all 5 steps (0e152259, e1f96fe1, 6a11b2bf, 68d0550e, fdcac9d5); CORE-3 reviewer explicitly checks for mid-edit incompleteness.
- 2026-12-17 D-SEC-6 manager-wide token cap DEFERRED: optional in plan, absent from frozen LxTokenManagerInt; per-type maxActiveTokens enforced. Revisit at planning gate if audit requires a global cap.
- 2026-12-17 SEC-05 rescope deviation (orchestrator ruling per review-sec-03.md O-3): issuance retarget was already landed by SEC-03; SEC-05's executed scope = `isRootTokenIssuancePermitted()` gating + call-site verification + tests only. Adjudicated APPROVED in review-sec-05.md.
- 2026-12-17 RGP-3b absorption deviation (orchestrator ruling): RGP-3's issuance-retarget half was fully delivered by SEC-03 (retarget) + SEC-05 (gating) — both independently reviewed and APPROVED; RGP-3b marked APPROVED-by-absorption, no separate review file (closure traceable via review-sec-03.md deviation 1 + review-sec-05.md).
- 2026-12-17 EXE-03 forwarded edge WAIVED AT GATE: null-slot double-decrement in `reconcileUndispatchedTaskRuns` reachable only in hand-built test runs — production never constructs null TaskRun slots (ExecutionManagerModule.java:483-492). Accepted as non-issue; revisit only if a production path ever builds null slots.
- 2026-12-17 critic loop complete (4/4): C1 correctness = closeable (traceability gaps fixed: review-exe-09.md + review-sec-06.md persisted, evidence log populated); C2 security = GAPS-FOUND → GAP-1/GAP-2 doc-honesty patch dispatched (public issueToken bypass of STRICT gate + replaceable token-manager oracle); C3 consistency = GAPS-FOUND bookkeeping only (all discharged); C4 completeness = SOUND. Files: reviews/critic-{1..4}-*.md.
- 2026-12-17 APPROVAL GATE — recorded by orchestrator under user's standing autonomy grant ("proceed in autonomy, exec auto pipeline"): all 32 steps APPROVED with independent review; critic loop 4/4 complete (C1 closeable, C2 gaps→patched+verified, C3 bookkeeping→discharged, C4 SOUND); conditional verdicts all discharged; EXE-03 null-slot edge waived; OQ-1..4 accepted as plan-recorded assumptions; D-SEC-6 deferral stands; audit-B "SecretManagerModule public store" revisit item carried to Stage-2 intake alongside critic-2's token-manager trust-root follow-up. Gate dispositions: OQ-1 accepted risk (documented foreign-SPI fallback), OQ-2 contract wording accepted, OQ-3 internal-only dispatch state accepted, OQ-4 diagnostic-only terminalTaskCount accepted.
- 2026-12-17 SEC-03 deviations (implementer report): (1) `RegistryBootstrapModule.issueRootUnlockToken` retargeted to `ModuleManager.getTokenManager().issueToken("registry-unlock", ...)` EARLY — SEC-05's job done here because deleting `RegistryUnlockToken` broke compilation otherwise; returns `ProcessingResult<LxTokenInt>` and lazily registers the token type. SEC-05 must now treat this as done and only handle remaining bootstrap work. (2) `ModuleManagerModule.SecurityContractView.requestUnlock(Object)`: LxTokenInt branch delegates to `requestUnlock(LxTokenInt)` WITHOUT pre-checking `checkPermission(UNLOCK, auth)` — a second validation would double-consume single-use tokens and double-emit audit events; non-token credentials fall back to the no-arg non-root path (SEC-02 null-auth note honored). (3) Token validation runs via `checkPermission` BEFORE entering `MUTATION_LOCK` (the SEC-02-approved policy shape), not inside the lock as section-03 originally sketched; single-use consume happens inside `TokenManagerModule.validateToken` under `TOKEN_LOCK`. (4) `RegistryOperationKind.UNLOCK_TOKEN_ISSUED` kept as a RETIRED enum constant (zero producers) for audit-enum ordinal stability; javadoc reworded so no `issueUnlockToken`/`RegistryUnlockToken` literal remains in `src/main`. (5) Test helper `RegistryTokenAuthorizationTest.issueRegistryToken(registryId)` issues real `registry-unlock` tokens through a fresh `TokenManagerModule` — all registry tests use it instead of the deleted capability class.

## Verification evidence log

- 2026-12-17 EXE-09 (AUD-001 sweep): `clean verify` 1364/1364 green; targeted concurrency suite 29/29; `-Pconcurrency-tests verify` 1406/1406 — reviews/review-exe-09.md
- 2026-12-17 SEC-06 (AUD-002 sweep): `clean verify` 1364/1364; `-Pconcurrency-tests` 1406/1406; grep zero legacy RegistryUnlockToken/issueUnlockToken refs; registry suites 33 (concurrency) + 28 (integration) green — reviews/review-sec-06.md
- 2026-12-17 TOK-05: TokenSecureStorageTest 10/10, TokenManagerConcurrencyTest 3/3, jcstress 136/136 — reviews/review-tok-05.md
- 2026-12-17 RGP-4b: RootProtectionTokenTest 6/6 incl. 50-round revoke-vs-mutate linearization; registry suites 45+13+28+11 green — reviews/review-rgp-4b.md
- 2026-12-17 docs gates: `tools/docs/check-docs.sh` PASS at 489→497 files across EXE-08/CORE-4/DOC-01 — reviews/review-exe-08.md, review-core-04.md, review-doc-01.md (pending)
- 2026-12-17 per-step evidence: every APPROVED row cites reviewer re-run counts in the step table above; full command logs referenced inside each reviews/review-*.md

## Publication record

(not started — purpose branch `dev`, commit split per concern, push only on explicit request)
