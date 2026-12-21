# FND-05 review — tools/progress/ orientation (FIXED root)

- Step: FND-05 (implementation, section 01-foundation-module-orientation.md §Step FND-05)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `git status`/`git diff HEAD`: no commits; HEAD unchanged; all work is staged `git mv` renames + worktree edits. 313 changed paths repo-wide reflect the whole in-flight FND wave; FND-05-owned paths (`tools/progress/**`, `interfaces/Lx*Progress*.java`, `core/core/ModuleManager{,Module}.java` progress block, `TerminalProgressCommandAdapter`, mirroring tests) are all present.
- Independent normalized diffs (old file vs `*Module`, stripping `Module` suffix + interface renames + `LogOutput`→`LogOutputModule.getInstance()` + `core.main`→`core.core`):
  - `TerminalProgressController`→`TerminalProgressControllerModule`: **0 residual diff lines**.
  - `TerminalProgressDisplayController`, `TerminalProgressLineBuilder`, `Interactive/Simple/PreTerminalProgressRenderer`, `NestedTerminalProgressSessionRenderer`: **0 residual each**.
  - `TerminalProgressRunner`: only `LxTerminalProgressTaskInt`→`LxProgressTaskInt` (3 sites + import).
  - `TransientProgressFooterController`: only `LogOutput.`→`LogOutput.getInstance().` (2 sites, FND-06a sibling API).
  - `TerminalProgressRendererResolver`: only `core.main.ModuleManager`→`core.core.ModuleManager` import.
  - `CoreBootstrapProgressController`→`CoreBootstrapProgressModule`: only package/class rename residuals.
  - `TerminalProgress`→`TerminalProgressModule`: only interface swap (`LxProgressSessionInt`+`LxProgressContextualCompletionInt`), `TerminalProgressLineBuilder(Module)` refs, `LogOutputModule.getInstance()`.
- Class declarations verified: `TerminalProgressControllerModule implements LxProgressControllerInt`; `TerminalProgressModule implements LxProgressSessionInt, LxProgressContextualCompletionInt`; renderers implement `LxTerminalProgress{Block,}RendererInt`; `TerminalProgressRendererResolverModule implements LxTerminalProgressRendererResolverInt`; internal collaborators (`Runner`, `DisplayController`, `FooterController`, `LineBuilder`) are `*Module` without a dedicated catalog role — flagged by implementer, acceptable (no fitting `Lx...Int` exists).
- Value types kept concrete per OQ-1: `TerminalProgressState`, `TerminalProgressMode`, `TerminalProgressStatus`, `TerminalProgressFinalMessageContext` — all unmodified in git status.
- Deleted interfaces: `LxTerminalProgressInt`, `LxTerminalProgressControllerInt`, `LxTerminalProgressTaskInt`, `LxTerminalProgressContextualCompletionInt` deleted; HEAD surfaces diffed — replacements cover them 1:1 (`LxProgressSessionInt` = old `LxTerminalProgressInt` verbatim; `LxProgressControllerInt` = old controller Int with `LxTerminalProgressInt` params retyped to `LxProgressSessionInt`; `LxProgressTaskInt.processing(LxProgressSessionInt)`; `LxProgressContextualCompletionInt` identical). Renderer/resolver/block-renderer Ints retained as the `LxTerminalProgress*Int` family.
- Old-name greps over `core/src`: `LxTerminalProgress{Int,ControllerInt,TaskInt,ContextualCompletionInt}` → 0 hits; old class names word-boundary → only legitimate accessor names (`get/set/initTerminalProgressController`) — no stale type references. `ModuleModule` double-suffix → 0 hits.
- Fixed-root enforcement read directly in `core/core/ModuleManagerModule.java`: `FIXED_ROOT_KEYS` includes `terminal-progress-controller` (`TERMINAL_PROGRESS_CONTROLLER_KEY`, line 26); keyed `addModule`/`replaceModule`/`removeModule` reject fixed keys with `LogStatus.WARNING` (lines 260, 281, 321); new keyed `storeFixedRootModule(String,Object)` (lines 400-418) rejects non-fixed keys AND `"module-registry"` self-key, null removes — matches FND-02b composition-root pattern. `ModuleManager.setTerminalProgressController`/`initTerminalProgressController` store under BOTH `LxProgressControllerInt.class` typed and the keyed fixed root (ModuleManager.java:366, 380).
- Wiring test `core/src/test/.../TerminalProgressModuleWiringTest.java` (new `testProgressControllerIsRegisteredAsFixedRoot`, lines 51-66): asserts keyed registration + add/replace/remove rejection on the fixed key — satisfies acceptance "replacement rejected (test)".
- Nested-progress machinery (T-0001): normalized diffs show `SESSIONS` registry, display controller, parent-aware overloads, blink driver, render locks all preserved verbatim; `TerminalProgressNestingTest`, `TerminalProgressControllerModuleTest`, `TerminalProgressModuleTest` green.
- Shared edits minimal: `ModuleManagerModule` +`storeFixedRootModule` overloads + `TERMINAL_PROGRESS_CONTROLLER_KEY` constant; `ModuleManager` progress block retyped to `LxProgressControllerInt`. The 8 `XModuleModule`→`XModule` test-file typo fixes leave zero `ModuleModule` remnants — correct fixes, not masking (build is green).
- **Build (own evidence)**: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, Tests run: **604, Failures: 0, Errors: 0, Skipped: 0** (~22s), jacoco 164 classes, jar `core-2.0.0-beta-01-SNAPSHOT.jar`. Whole tree currently green — no sibling turbulence at review time.

## Findings

None blocking.

## Non-blocking observations

1. **Typed-registry replaceability of the progress controller**: `ModuleManagerModule.isFixedRootType` (lines 82-92) covers only `ModuleManagerModule.class` + `TerminalModule.class`, so typed `replaceModule(LxProgressControllerInt.class, …)`/`removeModule` still succeed — fixed-root enforcement for the progress controller is keyed-only. This matches the FND-02b established design (enforcement clause §1.3 specifies keyed `replaceModule`/`addAdditionalModule` rejection) and the implementer flagged it explicitly; `storeModule` must remain the composition-root seam. Consistent with sibling precedent (FND-02b review accepted keyed-only model). Orchestrator/planner may wish to confirm whether typed fixed-root-type protection should extend to `LxProgressControllerInt` in a later hardening pass — note `storeModule`/`storeFixedRootModule(Class,…)` would need the same bypass treatment `TerminalModule` already gets.
2. `TerminalProgressRunnerModule`, `TerminalProgressDisplayControllerModule`, `TransientProgressFooterControllerModule`, `TerminalProgressLineBuilderModule` carry `*Module` suffix without a dedicated `Lx...Int` role (internal collaborators). Plan catalog has no fitting role; flagged for FND-10 docs sweep.
3. `docs/2.0.0/architecture/module-orientation.md` catalog does not yet list `LxProgressTaskInt`/`LxProgressContextualCompletionInt`; `docs/2.0.0/components/TerminalProgress.md` + `expl/**` still reference old names — FND-10/FND-11 scope, correctly untouched.
4. `TerminalProgressCommandAdapter` kept its non-`Module` name (terminal/tools helper rename is FND-04b scope); only the progress-role repoint was done here — matches the FND-04a/FND-05 boundary note.
5. Two `storeFixedRootModule` overloads exist (typed `(Class,String,T)` unguarded-on-key vs keyed `(String,Object)` fixed-key-validated). Both are composition-root APIs; the typed one is shared with FND-04a's TerminalModule wiring. Acceptable, but worth a line in module-orientation.md eventually.

## Verification evidence produced by this reviewer

- `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, 604 tests, 0 failures (own run).
- Normalized old-vs-new diffs for all 11 renamed progress classes + `CoreBootstrapProgressModule` + `TerminalProgressCommandAdapter` + `LxTerminalProgressRendererResolverInt`.
- Greps: deleted-interface names, old class names, `ModuleModule`, keyed-guard code read.

## Recommendation

Approve. No re-review required unless the orchestrator decides the typed-registry fixed-root gap (observation 1) must be closed before wave gate — that would be a small follow-up touching `ModuleManagerModule.isFixedRootType` + registration path, owned jointly with FND-02b/FND-04a precedent.
