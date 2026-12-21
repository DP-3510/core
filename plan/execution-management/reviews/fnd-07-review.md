# Review — FND-07 (round 1)

- Step: FND-07 — tools/performance/ + tools/security/ + secrets/ + Environment orientation
- Stage: implementation review
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status`/`git log`: no commits; renames staged as `RM` (git mv), new interfaces untracked `??` — consistent with the no-commit pipeline rule. 313 changed paths total across the whole in-flight initiative; FND-07-relevant paths verified individually.
- Old-name greps over `core/src` (word-boundary): `\bPerformanceMonitor\b`, `\bPerformanceLineBuilder\b`, `\bSecretManager\b` → **0 hits**. `\bEnvironment\b` → only log/string literals (e.g. `"=== Environment"`, `"Environment variable ..."`), no type references. Old filenames absent; test mirrors renamed (`PerformanceMonitorModuleTest`, `PerformanceLineBuilderModuleTest`, `SecretManagerModuleTest`, `EnvironmentModuleTest`).
- Interfaces read in full: `LxPerformanceMonitorInt` (now `extends LxStartableInt + LxStoppableInt + LxMetricsRowProviderInt`, declares only `isActive()`), `LxMetricsLineBuilderInt` (new, `build(PerformanceMetrics,int)→ProcessingResult<TerminalFooterLine>`), `LxMetricsRowProviderInt`, `LxSecretStoreInt`, `LxEnvironmentInt`, `LxRemoteSecretsSourceInt` (param retyped `SecretManager`→`LxSecretStoreInt`).
- `PerformanceMonitorModule.java` (full read): `start()`/`stop()` return `ProcessingResult<Boolean>` per role interfaces; `fetchMetricsRow(int)` captures `PerformanceMetrics.capture()` + delegates to `LINE_BUILDER.build(...)` with **no console access** — console-independent claim verified, sane signature for PERF-09 headless reuse. Console guard retained inside `start()`/`refreshTick()` as before.
- `PerformanceLineBuilderModule.java` (full read): `build(...)` replaces `processing(...)`, validates args, returns `ProcessingResult<TerminalFooterLine>`; formatting logic unchanged.
- `SecretManagerModule.java` (full read): implements full `LxSecretStoreInt` incl. nested `SecretAction`; `put`/`get`/`remove` return `ProcessingResult`; `get` missing/null key → failed result (WARNING "not stored" / ERROR "key is null"); defensive-copy + zeroing semantics preserved.
- `EnvironmentModule.java` (full read): implements every `LxEnvironmentInt` member; covariant `EnvironmentModule` returns on `with`/`withAll`; static `system()`/`of` factories preserved (old `Environment` was already an instance class with static factories — call sites repointed mechanically, e.g. `EnvironmentModule.of(values)` in ~20 test files).
- Consumers of `LxSecretStoreInt.get` (now `ProcessingResult<char[]>`): `CustomHttpClientBuilder` (checks `getSuccess()` before `getData()`, zeroes in finally), `VaultServerAdapterModule` (ternary on `getSuccess()`, null/empty guards, SECURITY errors), `SslSetter` (`use`/`SecretAction`), `NetworkSecretsLoader`, env loaders, `CoreStarterModule` (`exist` checks), commands — no silent null derefs found.
- `PerfStatsCommand`: toggle semantics unchanged — `initPerformanceMonitor()` → `getPerformanceMonitor()` (`LxPerformanceMonitorInt`) → `isActive()`/`start()`/`stop()`; non-console path prints stats section as before. `ShutdownController.shutdown` calls `performanceMonitor.stop()` on the role interface.
- `ModuleManagerModule` seeds `LxEnvironmentInt.class→EnvironmentModule.system()` and `LxSecretStoreInt.class→new SecretManagerModule()` — identical posture to the old `ModuleManager` static block (verified via `git show HEAD`), now keyed by role interfaces. `ModuleManager` getters retyped (`getEnvironment`/`setEnvironment`/`setEnvironmentVariable`→`LxEnvironmentInt`/`ProcessingResult<LxEnvironmentInt>`, `getSecretManager`→`LxSecretStoreInt`, `get/setPerformanceMonitor`→`LxPerformanceMonitorInt`, `initPerformanceMonitor` stores `new PerformanceMonitorModule()` under `LxPerformanceMonitorInt.class`).
- `PerformanceMetrics`, `tools/Parse`, `tools/security/Sensitive` — untouched (no `M` flags), matching the OQ-1 stateless/value classification.
- Catalog: `docs/2.0.0/architecture/module-orientation.md` gained `LxMetricsLineBuilderInt` row alongside `LxMetricsRowProviderInt`.
- Tests: `SecretManagerModuleTest` asserts failed results for missing/null keys; `ShutdownControllerTest.RecordingPerformanceMonitor` re-implemented on the redesigned interface (`start()`+`fetchMetricsRow`+`stop()`+`isActive`).

## Verification run by reviewer

- `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, Tests run: 604, Failures: 0, Errors: 0, Skipped: 0 (~24s). Reproduced the implementer's claimed green independently.

## Findings

Blocking: none.

Non-blocking observations:

1. `PerformanceMonitorModule` constructor takes the concrete `PerformanceLineBuilderModule` rather than `LxMetricsLineBuilderInt` — a role-interface-typed parameter would be more polymorphic, but concrete-module ctor injection is an established codebase pattern; not a plan violation.
2. `ModuleManager.getSecretManager()` retains its old name while returning `LxSecretStoreInt` — consistent with the "keep existing identifiers" rule and FND-02b getter posture; a future rename could be considered but is out of scope.
3. `SecretManagerModule.get` logs a WARNING on every missing key; `VaultServerAdapterModule.fetchSecrets` calls `get` directly (no `exist` pre-check), so a missing Vault secret produces a WARNING log before the SECURITY error. Acceptable per logging conventions; noted only.
4. `fetchMetricsRow` is currently consumed only by tests — it exists for PERF-09 (headless metrics), which is a declared dependent step. Justified.

## Scope check

Touches domain respected: `tools/performance/**`, `tools/security/**` (unchanged), `secrets/**`, `tools/Environment*`, `interfaces/`, `core/ModuleManager*`, tests. Shared-file repoints (builders→`LxEnvironmentInt`, loaders/adapters→`LxSecretStoreInt`, commands→role interfaces, `LxRemoteSecretsSourceInt` retype) are compile-required mechanical edits explicitly flagged in implementer notes and consistent with sibling-step ownership boundaries (FND-08b/FND-09a/FND-09b own deeper orientation of those files). Sibling turbulence (FND-03 etc.) not observed in FND-07 files at final green.

## Re-review required?

No — approved as-is.
