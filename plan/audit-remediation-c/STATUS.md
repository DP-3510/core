# STATUS — audit-remediation-c

- Initiative: `audit-remediation-c`
- Title: Remediate "Core Remediation Plan — Security, Integrity, Lifecycle & Runtime Reliability" report (48 findings)
- State: VERIFYING (all steps APPROVED; published to dev; CI watch + PR pending)
- Work type: `sec` (predominantly security + reliability; final classification confirmed at planning)
- Purpose branch: `dev` (repo rule: all changes first on `dev`; merge to `main` only after green CI on `dev`)
- Target repository: `/home/main/Projects/Repositories/own/sdks/core` (read+write for plan artifacts and approved production changes)
- Authorized read-only research roots: target repo only. The source report lists GitHub blob URLs (main branch) — local `dev` HEAD is the verification baseline.
- Mailbox: `orch/` deleted 2026-12-18 by user ("not actual anymore") — no mailbox protocol.
- Last updated: 2026-12-18

## Source material

- User-pasted "Core Remediation Plan" report dated 2026-12-18, 48 findings + general requirements + adversarial test suite + implementation order (Stages A–F) + definition of done.
- Findings 1–25: partially preserved decisions; several lack original descriptions (explicitly stated in report) → those items are UNVERIFIABLE unless concrete API names exist in code.
- Findings 26–48: concrete, with file pointers.

## User directives (2026-12-18)

- Scan report, compare with current implementation, determine fix plan.
- Identify places where a fix might break BC; apply the same fix discipline.
- Execute the auto dev pipeline autonomously (~2h unattended).
- After work: verify each problem really fixed, create tests, check docs (update if needed), follow dev protocol.
- Split commits, push on `dev`, when CI is green open PR with `main`.

## Step table

| id | stage | state | review | notes |
| --- | --- | --- | --- | --- |
| R1 | research | DONE | - | verify-registry-security.md written |
| R2 | research | DONE | - | verify-execution.md written |
| R3 | research | DONE | - | verify-perf-lifecycle.md written |
| R4 | research | DONE | - | verify-secrets-oom-diagnostics.md written |
| reg-1 | implementation | REVIEWED | APPROVED | F27/F40/F39 registry identity+collision; review-reg-1.md |
| exec-1 | implementation | REVIEWED | APPROVED | F31/F38/F42 execution locking+admission; reviews/review-exec-1.md |
| net-1 | implementation | REVIEWED | APPROVED | F28 bounded body-reader queue; reviews/review-net-1.md B1 resolved — reviews/review-net-1-r2.md: awaitAnyReadStart varargs covers all 3 latch streams in both tests; reviewer-run trio 3/3 green (45 tests each) |
| diag-1 | implementation | REVIEWED | APPROVED | F47 exception diagnostics sanitization; r4 review-diag-1-r4.md — R3-B1 dense-k=v quadratic fixed (100k→42ms, was 9.2s), R3-B2 unterminated `<...>` fixed, boundaries documented; residual R4-N1 backtick/`>`/`|`-led value leak filed non-blocking (ship-with-docs candidate) |
| mm-1 | implementation | REVIEWED | APPROVED | F44/F45/F43-stage1/F16 ModuleManager; review-mm-1.md B1 resolved — review-mm-1-r2.md: latch-gated 12-thread race test testConcurrentLifecycleWritesSerializeUnderLifecycleLock verified (exact 1-store/11-reject Phase A detects missing CORE_LIFECYCLE_LOCK); ModuleManagerRuntimeTest 16/0 fail reviewer-run |
| perf-1 | implementation | REVIEWED | APPROVED | F32/F34/F35; review-perf-1.md B1 resolved — review-perf-1-r2.md; concurrency test testConcurrentStartCallsStartEachEngineExactlyOnce verified (real threads, latch-gated overlap, exactly-once asserts); start-vs-stop race still deferred to perf-2 (F36 coordinator STOPPING) |
| tok-1 | implementation | REVIEWED | APPROVED | F29 handle wipe + F16 :878; review-tok-1.md; reviewer-run: *Token*Test 113/0 fail + TokenManagerConcurrencyTest (excluded.groups='') 4/0 fail |

## Deviation log

- 2026-12-18 — initiative created; mailbox removed by user; autonomous execution authorized including push to dev + PR to main after green CI.

## Verification evidence log

- 2026-12-18 reg-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryManagerModuleTest,ModuleManagerRuntimeTest,RegistryModuleTest,RootProtectionModeLatchTest' -DfailIfNoTests=false` → BUILD SUCCESS, 39 tests, 0 failures (reviewer-run, not implementer evidence).
- 2026-12-18 perf-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='PerfCoordinatorModuleTest,GcControllerModuleTest,GcMonitorModuleTest,ModuleBuilderControllerModuleTest' -DfailIfNoTests=false` → BUILD SUCCESS, 40 tests, 0 failures (reviewer-run).
- 2026-12-18 tok-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='*Token*Test' -DfailIfNoTests=false` → BUILD SUCCESS, 113 tests, 0 failures; `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerConcurrencyTest' -Dtest.excluded.groups='' -DfailIfNoTests=false` → BUILD SUCCESS, 4 tests, 0 failures (reviewer-run; concurrency tag excluded by default pom config).
- 2026-12-18 diag-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false` → BUILD SUCCESS, 14 tests, 0 failures (reviewer-run). Adversarial probe `/tmp/scrubprobe.java` (26 crafted inputs vs compiled `SecretScrubber`) confirmed 4 leak classes — see reviews/review-diag-1.md.
- 2026-12-18 diag-1 re-review (r2): `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false` → BUILD SUCCESS, 17 tests, 0 failures (reviewer-run). Probe `/tmp/scrubprobe2.java` (~45 inputs) verified all B1–B4 fixes; timing harness `/tmp/scrubtime.java` measured quadratic blowup (10k→0.58s, 40k→8.6s, 80k→>20s) and confirmed `token=<x>` / unterminated-quote leaks — see reviews/review-diag-1-r2.md.
- 2026-12-18 diag-1 r3 review: `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false` → BUILD SUCCESS, 19 tests, 0 failures (reviewer-run; testCompile unblocked). Probes `/tmp/ScrubProbe3.java` (~50 inputs) + `/tmp/ScrubTime3.java`: r2 cases verified fixed, but dense `k=v` runs still quadratic (100k→9.2s) and `token=<abc` unterminated-angle leaks — see reviews/review-diag-1-r3.md.
- 2026-12-18 diag-1 r4 review: `mvn -B -ntp -f core/pom.xml test -Dtest='SecretScrubberTest,ExceptionDiagnosticsTest' -DfailIfNoTests=false` → BUILD SUCCESS, 21 tests, 0 failures (reviewer-run). Probe `/tmp/ScrubProbe4.java` (~30 inputs + 12 timing shapes): two-phase design verified, all r3 cases fixed, dense shapes linear (16–48ms @100k); new non-blocking residual R4-N1 — values led by backtick/`>`/`|` unmatched — see reviews/review-diag-1-r4.md.
- 2026-12-18 exec-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionWorkerPoolAndSchedulerTest,ExecutionManagerModuleTest' -DfailIfNoTests=false` → BUILD SUCCESS, 39 tests, 0 failures (reviewer-run).
- 2026-12-18 mm-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerRuntimeTest,ModuleManagerModuleTest,RuntimeDegradedModeModuleTest,ShutdownControllerModuleTest,TerminateCommandTest' -DfailIfNoTests=false` → BUILD SUCCESS, 45 tests, 0 failures (reviewer-run).
- 2026-12-18 perf-1 r2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='PerfCoordinatorModuleTest' -DfailIfNoTests=false` → BUILD SUCCESS, 13 tests, 0 failures (reviewer-run).
- 2026-12-18 mm-1 r2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerRuntimeTest' -DfailIfNoTests=false` → BUILD SUCCESS, 16 tests, 0 failures (reviewer-run).
- 2026-12-18 net-1 review: `mvn -B -ntp -f core/pom.xml test -Dtest='NetworkRequestSenderAuditRemediationTest,ModulesDefaultsTest,ModulesNegativePathsTest' -DfailIfNoTests=false` → FAILED 3/3 reviewer runs on `testWaitEnabledBodyReaderQueueTimesOutAndRejects:235` (awaitAnyReadStart monitors 2 of 3 latch streams; stream→send binding races body-reader submission order); same test solo PASS, class alone PASS 10/10, both pairwise combos PASS; `bash tools/docs/check-docs.sh` → docs checks: OK (reviewer-run).
- 2026-12-18 net-1 r2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='NetworkRequestSenderAuditRemediationTest,ModulesDefaultsTest,ModulesNegativePathsTest' -DfailIfNoTests=false` → BUILD SUCCESS 3/3 reviewer runs, 45 tests, 0 failures each (14:32:21 / 14:32:31 / 14:32:41); verdict APPROVED — reviews/review-net-1-r2.md.
- 2026-12-18 exec-2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionModuleTest,ExecutionModuleBuilderTest,ExecutionWorkerPoolAndSchedulerTest,ExecutionManagerModuleTest' -DfailIfNoTests=false` → BUILD SUCCESS, 64 tests, 0 failures (reviewer-run).
- 2026-12-18 reg-2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='*Registry*Test,*Token*Test,*Secret*Test,*Security*Test,*RootProtection*Test' -DfailIfNoTests=false` → BUILD SUCCESS, 282 tests, 0 failures (reviewer-run); verdict CHANGES_REQUESTED — reviews/review-reg-2.md.
- 2026-12-18 perf-2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='*Perf*Test,*Gc*Test,*Memory*Test,*Adaptive*Test' -DfailIfNoTests=false` → first run 1 error (`NoClassDefFoundError AdaptivePolicyEngineModuleTest$1`, transient concurrent-compile noise), retry BUILD SUCCESS, 175 tests, 0 failures (reviewer-run).
- 2026-12-18 reg-2 r2 review: `mvn -B -ntp -f core/pom.xml test -Dtest='*Registry*Test,*Token*Test,*Secret*Test,*Security*Test,*RootProtection*Test' -DfailIfNoTests=false` → BUILD SUCCESS, 284 tests, 0 failures (reviewer-run); verdict APPROVED — reviews/review-reg-2-r2.md (B1 closed: applySeedBatch/clearForTests credential-gated pre-lock; N1 closed: requestProtect forwards credential).

## Publication record

- 2026-12-18 — 7 split commits pushed to origin/dev (646502d..277f041): c2d8324 registry/token/secret security; 4cca464 ModuleManager lifecycle/OOM; cd26772 execution admission/permits; 07624d4 perf lifecycle; 622c142 bounded body-reader queue; da50160 exception diagnostics sanitization; 277f041 docs.
- Verification: `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, 1472 tests, 0 failures (incl. japicmp baseline); `bash tools/docs/check-docs.sh` → OK.
- Deferred to user decision (documented in PLAN.md §2/§8): F43 getter removal (BC), F26/F41 null-token contract, F4/F9 secret-store auth, F46 full OOM initiative, F24+unnamed findings unverifiable.
- CI run 50307757313 on dev push failed only on flaky `AdaptivePolicyEngineModuleTest.testStopDrainsInFlightTickAndRejectedStartDuringDrain:466` (drain-window deadline raced); deflaked deadline wait loop, re-ran test class green, pushed fix commit 8952113 (277f041..8952113).
- CI run 50308370541 on dev push 8952113 — GREEN (all 3 jobs: docs, verify core 1m35s, vuln scan).
- PR https://github.com/DP-3510/core/pull/28 opened dev → main; awaiting user review. Not merged.

## Corrected finding accounting (user recovery data, 2026-12-18)

Authoritative classification preserved in `TRACEABILITY.md` (same directory). Summary: 22 fixed+tested, 1 partial (F37), 2 deprecation/docs-only (F43, F46), 4 deferred architectural (F26, F41, F4, F9), 3 no-fix-in-report (F1, F3, F13), 1 already-fixed (F25), 16 unrecoverable (F2, F5–F8, F10–F12, F14, F15, F17, F20–F24). Classifications must not change without new code-level or historical evidence.

Independent audit references (not F-numbered) also recorded in TRACEABILITY.md: AUD-SEC-001 previously fixed (6c75a57/8f3a771, verified by inspection); AUD-SEC-002 revoker-identity residual under Model A; AUD-SEC-003 TokenManager fixed, RegistryModule residual verification in progress; FINAL-SEC-003 Model A boundary; FINAL-SEC-004 unlock-minting/root-id/collision/replaceModule items.

## Focused residual verification (2026-12-18 session)

- sec-verify-2 (AUD-SEC-002 revoker identity): DONE — accepted residual under Model A, no defect. Evidence: research/verify-audsec-002.md; disposition recorded in TRACEABILITY.md §3.
- sec-verify-3 (AUD-SEC-003 registry foreign-SPI): DONE — RegistryModule CLEAN; RegistryManagerModule RESIDUAL confirmed → step sec-mgr-1 implemented + reviewed APPROVED (reviews/review-sec-mgr-1-r2.md). Evidence: research/verify-audsec-003.md. Fix UNCOMMITTED on dev pending user publication decision.
- sec-mgr-1 step: RegistryManagerModule.java + new RegistryManagerForeignSpiTest.java (10 tests). Reviewer-run 81 tests green; r2 re-review APPROVED (reviews/review-sec-mgr-1-r2.md) after subclass-bypass fix (exact-type dispatch).
- Full verification: `mvn -B -ntp -f core/pom.xml test` → BUILD SUCCESS, 1482 tests, 0 failures (2026-12-18).
- sec-mgr-2 (pre-commit verification of sec-mgr-1): DONE — 3 concerns resolved. isRoot() contract javadoc fixed (LxRegistryInt/LxRegistryManagerInt/RegistryModule); ABA unregister race found+fixed via REGISTRY_GENERATIONS; exact-type dispatch verified compatible+documented. 6 new deterministic race tests (ForeignSpiTest now 16). Review APPROVED (reviews/review-sec-mgr-2.md; reviewer-run 44+117 tests green). Research: research/verify-sec-mgr-1-contracts.md, research/verify-sec-mgr-1-atomicity.md.
- Final regression: `mvn -B -ntp -f core/pom.xml test` → BUILD SUCCESS, **1488 tests, 0 failures** (2026-12-18, post-sec-mgr-2).
- Changes remain UNCOMMITTED on dev per execution policy ("do not automatically commit, push"). Awaiting user decision on publication.
- 2026-12-18 — user authorized publication: sec-mgr-1+sec-mgr-2 committed as a0d1eea (production) + 0c7f331 (tests), pushed to dev. CI run 50337216266 GREEN. dev was BEHIND main → merged origin/main into dev (6ad3f52, clean ort merge, ci.yml+pom.xml bumps only), CI run 50337674207 GREEN.
- 2026-12-18 — PR #28 MERGED to main at 16:27:34Z (merge commit, repo convention). Initiative CLOSED.

## Follow-up work (2026-12-18, post-merge, uncommitted)

- bytes-1: Parse.toBytes + parseBytes env parsing (decimal KB/MB/GB, case-insensitive, decimals) + 5 *_BYTES vars migrated + docs pages. Review APPROVED (reviews/review-bytes-1.md). UNCOMMITTED on dev.
- docs-env-sync: full docs/env-example gap audit → ~20 docs files fixed (2.0.0 staleness, module lists +root-protection-module, counts 122→127 vars / execution→15, env-file trees) + docker/java-21/core-env + expl/ examples synced + NEW root-protection.env.example + compose wiring. Review APPROVED (reviews/review-docs-env-sync.md; check-docs OK, 127 vars verified). UNCOMMITTED on dev.
- docker-images repo (../other/docker-images, dev): java-21/core-env/*.env synced to all builder vars + NEW root-protection.env + compose/README/CHANGELOG. Review CHANGES_REQUESTED→fixed→APPROVED r2 (reviews/review-docker-images-env-r2.md). UNCOMMITTED.
- docker-images repo round 2 (cfg-2): NEW java-21/core-env/security.env + progress.env (+ root-protection.env) + compose/README/CHANGELOG updates; verified against SecurityModuleBuilder/ProgressModuleBuilder/RootProtectionModuleBuilder (names, defaults 32/16 and 80/13/71/120/24/48/500/8, floors 16/1/71). Review APPROVED (reviews/review-cfg-2-docker-images.md). UNCOMMITTED.
- Module-gap audit (research, no action): candidates for future dedicated config modules — terminal progress knobs (hardcoded widths/intervals), token/security params (secret length, TTL, id-gen attempts). Awaiting user decision; not implemented.
- 2026-12-18 — user approved implementing all module gaps as env-configurable scopes: cfg-1 created security-module (SECURITY_TOKEN_SECRET_LENGTH_CHARS, SECURITY_TOKEN_ID_GENERATION_ATTEMPTS) + progress-module (8 TERMINAL_PROGRESS_* vars), both BASIC, defaults = old constants, lazy fail-safe resolution, no config reads under TOKEN_LOCK. Review APPROVED (reviews/review-cfg-1.md; reviewer-run 268 tests green). cfg-2 docs/env sync: 10 var pages x2 trees, counts 127→137, module lists →9 basic keys, security.env.example+progress.env.example, compose/expl/docker-images synced. Reviews APPROVED (reviews/review-cfg-2-docs.md, review-cfg-2-docker-images.md; check-docs OK on 542 files). Full suite: 1527 tests, 0 failures. ALL UNCOMMITTED on dev (core) + dev (docker-images). Awaiting publication decision.

| net-1 | implementation | REVIEWED | APPROVED | F28 bounded body-reader queue; reviews/review-net-1.md B1 resolved — reviews/review-net-1-r2.md: awaitAnyReadStart varargs covers all 3 latch streams in both tests; reviewer-run trio 3/3 green (45 tests each) |
| perf-1 | implementation | DONE | APPROVED (review-perf-1-r2.md) | F32/F34/F35 |
| tok-1 | implementation | DONE | APPROVED (review-tok-1.md) | F29 handle wipe + F16 token result check |
| perf-2 | implementation | REVIEWED | APPROVED | F33/F36/F37-partial; review-perf-2.md; reviewer-run: *Perf*Test,*Gc*Test,*Memory*Test,*Adaptive*Test → 175 tests, 0 failures (1 transient NoClassDefFoundError on first run, green on retry) |
| reg-2 | implementation | REVIEWED | APPROVED (review-reg-2-r2.md) | F48/F30 READ auth + store policies; r1 B1/N1 resolved — applySeedBatch/clearForTests now WRITE-policy gated pre-lock via credential overloads (no-arg forms pass null → denied on owner-policy stores, quiet permit on open-policy MODULE_STORE seed/reset path); requestProtect forwards credential; reviewer-run 284 tests, 0 failures |
| exec-2 | implementation | REVIEWED | APPROVED | F18/F19 permit wait + task states; reviews/review-exec-2.md; reviewer-run: ExecutionModuleTest+BuilderTest+WorkerPoolAndSchedulerTest+ManagerModuleTest 64/0 fail |
