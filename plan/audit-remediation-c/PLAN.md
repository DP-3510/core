# PLAN — audit-remediation-c

- Slug: `audit-remediation-c`
- Created: 2026-12-18 · Last updated: 2026-12-18
- STATUS: APPROVED (user directive 2026-12-18: "exec auto dev pipeline, I'll not present for about 2 hours so proceed alone" — autonomous execution authorized; BC-breaking items deferred to user review at PR stage)
- Source: user-pasted "Core Remediation Plan" report, 48 findings.

## 1. Goal

Remediate all verifiable confirmed findings from the report against `dev` HEAD, preserving backward compatibility wherever feasible, with tests, docs sync, split commits on `dev`, green CI, then PR to `main`.

## 2. Scope

IN: findings verified CONFIRMED/PARTIAL in `research/verify-*.md` that can be fixed without breaking public API contracts.
OUT (deferred — require explicit user decision, documented in final report + PR):
- F43 full removal of `ModuleManager.getExecutionWorkerPool()` (public API break) → deprecate + dangerous-use docs only.
- F26/F41 null-token non-root mutation contract (documented intentional design) → mitigated via store-level security policies (F30/F48), contract unchanged.
- F4/F9 token auth on `LxSecretStoreInt` (interface/BC change) → documented.
- F46 full OOM protection suite (reserve, OOM state machine, admission control, shedding, process monitoring, shutdown guarantee) → architectural initiative; only in-module safe subset considered if time permits, else deferred whole.
- F24, F2, F5, F7, F14, F15, F17, F20, F21, F22, F23 → original descriptions unavailable; UNVERIFIABLE.
- F1, F3, F13 → report itself says "no fix". F25 → already implemented (RootProtectionMode latch).

## 3. Current-state constraints

See `research/verify-registry-security.md`, `verify-execution.md`, `verify-perf-lifecycle.md`, `verify-secrets-oom-diagnostics.md` — all file:line evidence there is authoritative.

Key cross-cutting constraints:
- Never construct `ProcessingResult`/log while holding a monitor lock (T-0002 deadlock lesson) — security `authorize` calls must be resolved BEFORE entering locks.
- No external SPI calls inside internal locks (F31/F32/F37 pattern).
- char[]-only secrets, wipe-after-use, constant-time compare.
- DP-3510 style: ProcessingResult<T>, validators after getters/setters, no streams/lambdas/var/enhanced-for, 4-space indent.
- Concurrency tests mandatory for lock/shared-state changes.
- `mvn -B -ntp -f core/pom.xml clean verify` + `bash tools/docs/check-docs.sh` must stay green.

## 4. Conventions

Follow `/home/main/.codex/skills/dp3510-java-style/SKILL.md` and `/home/main/.codex/skills/dp3510-coding-concepts/SKILL.md` exactly.

## 5. Step decomposition

### Step reg-1 — Registry identity & collision integrity (F27, F40, F39)
- touches: `registry/RegistryManagerModule.java`, `core/ModuleManager.java` (registerConsumerRegistryStore), `core/RegistryBootstrapModule.java`, constant relocation for ROOT_REGISTRY_ID
- acceptance: `core-root` id can never be registered as non-root (both directions of invariant decided+documented); id collision with different instance logs SECURITY error not silent skip; tests for impostor-root rejection and collision detection; compile+targeted tests green.

### Step exec-1 — Execution locking & admission (F31, F38, F42)
- touches: `execution/ExecutionWorkerPoolModule.java`, `execution/ExecutionManagerModule.java`
- acceptance: no consumer SPI under permitGate; shutdownInitiated checked+set under admissionGate (no post-shutdown admission); registerOwnerToken rejects different-token overwrite (idempotent same-instance OK); concurrency tests for shutdown race and double registration.

### Step net-1 — Bounded HTTP body-reader queue (F28)
- touches: `modules/ClientsModule.java`, `builders/env/modules/ClientsModuleBuilder.java`, `tools/network/NetworkRequestSenderModule.java`, env docs
- acceptance: finite queue + wait-enabled/wait-millis knobs (additive ctor overloads); RejectedExecutionException → WARNING result; cancelled tasks purged; tests for saturated pool/full queue.

### Step diag-1 — Exception diagnostics sanitization (F47)
- touches: `tools/debugging/ExceptionDiagnostics.java` (+ possible scrubber helper)
- acceptance: exception messages redacted of credential-like fragments before entering diagnostics; class name + safe context retained; tests with secret-bearing messages assert redaction.

### Step mm-1 — ModuleManager hardening (F44, F45, F43-stage-1)
- touches: `core/ModuleManager.java`, `ModuleManagerModule.java` (F16 result checks :671,:692,:695), affected tests
- acceptance: setOutOfMemoryDetected mark-only (16 test sites migrated to resetForTests); lifecycle transition guard rejects illegal transitions (define ordering; FAILED/TERMINATED latch semantics decided+documented; test seam for restores); getExecutionWorkerPool deprecated + dangerous-use javadoc + docs updated; ignored ProcessingResults at ModuleManagerModule sites now checked.

### Step perf-1 — Perf coordinator/builder/GC fixes (F32, F34, F35)
- touches: `modules/perf/PerfCoordinatorModule.java`, `builders/ModuleBuilderControllerModule.java`, `modules/perf/GcMonitorModule.java`, `modules/perf/GcControllerModule.java`
- acceptance: engine SPI start/stop outside LIFECYCLE_LOCK with per-engine results honored; rebuild fails if old coordinator stop fails; unregisterNotifications per-bean try/catch + result propagated; tests.

### Step perf-2 — Engine drain & lifecycle state (F33, F36, F37-partial)
- touches: `modules/perf/AdaptivePolicyEngineModule.java`, `MemoryManagerModule.java`, `GcControllerModule.java`, `PerfMetricsRegistryModule.java`, `MemoryScopeRegistry.java`
- depends_on: perf-1 (shared files)
- acceptance: AdaptivePolicy bounded drain (copy GcController pattern); STOPPING tri-state prevents start-during-drain in all engines+coordinator; MemoryScopeRegistry gains removeScope/clearScopes (BC-safe addition) + probe-contract documented; concurrency tests.

### Step tok-1 — Token handle secret wipe + result checks (F29, F16-token)
- touches: `security/TokenManagerModule.java`, `security/TokenModule.java`, `TokenManagerModule.java:860` result check
- acceptance: issued TokenModule handles' secret copies wiped on REVOKED/EXPIRED/CONSUMED/mass-revoke/shutdown via weak-ref registry under TOKEN_LOCK; no unbounded handle list; tests for wipe on each transition + concurrent validate/revoke.

### Step reg-2 — Read authorization & sensitive-store policies (F48, F30)
- touches: `registry/RegistryModule.java` (READ gating on all read methods), `secrets/SecretManagerModule.java`, `security/TokenManagerModule.java` (store policy injection), possibly new policy module
- depends_on: tok-1 (TokenManagerModule), reg-1 (registry files)
- acceptance: every read method enforces checkPermission(READ) resolved BEFORE MUTATION_LOCK; denial returns null/false/empty + SECURITY log (never indistinguishable-from-missing where contract allows — document choice); metadata getters (getLockState/getRegistryId/isRoot) stay ungated; SECRET_STORE and TOKEN_STORE get restrictive policies so direct-store access is gated; OpenSecurityPolicy unchanged (permissive default preserved); full test suite green — if root-registry internal reads break, thread tokens internally or document deviation.

### Step exec-2 — Permit wait bound + task-state API (F18, F19) [if capacity]
- touches: `modules/ExecutionModule.java`, `ExecutionModuleBuilder.java`, `ExecutionWorkerPoolModule.java`, `LxExecutionManagerInt.java`, `ExecutionManagerModule.java`
- acceptance: bounded/unbounded wait modes via config; immutable Map<String,state> snapshot API; additive only.

### Step docs-1 — Documentation sync
- touches: docs/** for new env vars, deprecations, security model, lifecycle semantics; run check-docs.sh

### Step verify-1 — Full verification
- `mvn -B -ntp -f core/pom.xml clean verify` + `bash tools/docs/check-docs.sh` green.

## 6. Verification plan

Exact commands: `mvn -B -ntp -f core/pom.xml clean verify`; `bash tools/docs/check-docs.sh`; targeted `mvn -f core/pom.xml test -Dtest=...` per step. CI: `.github/workflows/ci.yml` jobs verify+docs+vulnerability-scan on push to dev.

## 7. Publication plan

Branch `dev` (current). Split commits by concern: (1) registry security, (2) execution reliability, (3) perf lifecycle, (4) token/secrets hardening, (5) network bounds, (6) diagnostics sanitization, (7) ModuleManager hardening, (8) tests where separable, (9) docs, (10) plan artifacts? — plan/ trees: check whether prior initiatives committed plan dirs (they exist in repo → yes, plan/ is tracked). Push origin dev once at end; open PR dev→main after green CI.

## 8. Open questions (deferred to user at PR review)

- F43 getter removal approval; F26/F41 contract change; F4/F9 secret-store auth; F46 OOM initiative scope; F45 FAILED→STARTED retry legitimacy (implementer must pick conservative default: FAILED terminal-latched unless evidence otherwise — recorded here as decision: FAILED latches like TERMINATED, SHUTTING_DOWN→TERMINATED allowed, NOT_STARTED/BASIC_STARTED/STARTED forward-only, tests get reset seam).
