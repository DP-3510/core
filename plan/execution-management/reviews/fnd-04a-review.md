# FND-04a review — terminal core orientation (Terminal + command controller)

- Step: FND-04a (stage: implementation, review round 1)
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `sections/01-foundation-module-orientation.md` §FND-04a (goal, touches, acceptance) + §1.1–1.5 contract catalog and fixed-root boundary.
- `STATUS.md` step table row FND-04a + implementer notes (2026-12-15 entry) + FND-02b/FND-05 precedent notes.
- `git status`/`git diff HEAD` on `terminal/TerminalModule.java` (git-mv from `Terminal.java`, similarity 58%), `terminal/TerminalCommandControllerModule.java` (rename-only + `core.core` import), `core/core/ModuleManagerModule.java`, `core/core/ModuleManager.java` terminal block, `interfaces/Lx{Terminal,Startable,Stoppable,CommandController}Int.java`, `setters/Command{, _}Setter.java` diffs, new `TerminalModuleTest.testInitTerminalRegistersFixedRootEntry`.
- Independently re-ran `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 604, Failures: 0, Errors: 0, Skipped: 0** (~22s), jar `core-2.0.0-beta-01-SNAPSHOT.jar` built. Tree is currently green — no sibling turbulence at review time.
- Own greps: `\bTerminal\b` over `core/src/main` → only log-message strings/comments (e.g. "Terminal session capture…", `InterruptibleInputStream.java:17` stale `Terminal.start()` comment — FND-04b tools scope, correctly deferred); `TerminalCommandController` without `Module` suffix → 0 hits; `class Terminal\b|new Terminal(` → 0.

## Findings (by severity)

No blocking findings.

Verified against acceptance criteria:

1. **Interfaces/signatures** — `TerminalModule implements LxTerminalInt, LxStartableInt, LxStoppableInt` (TerminalModule.java:24). `placeCommand`/`replaceCommand`/`removeCommand`/`invokeCommand`/`interruptActiveCommand` → `ProcessingResult<Boolean>` matching `LxTerminalInt` exactly; `start()`/`stop()` → `ProcessingResult<Boolean>` matching `LxStartableInt`/`LxStoppableInt`; all bodies wrapped in try/catch returning `ProcessingResult.error(EXCEPTION,…)`; already-running early return `success(INFO,…,false)` at line 209; `stopAndWait`, `fetchConsoleController`, `fetchCommandController`, package-private `setConsoleController` preserved (lines 72–83, 285–303). `LxTerminalInt` needed no change — FND-01 signatures already matched. `TerminalCommandControllerModule` already implemented `LxCommandControllerInt`; rename-only diff confirmed (class name + package import, zero logic delta).
2. **Fixed root** — `ModuleManagerModule.isFixedRootType` extended to `TerminalModule.class` (line 86) so typed `replaceModule`/`removeModule`/`storeModule` reject it; new 3-arg `storeFixedRootModule(Class,String,T)` (lines 374–395) writes typed+keyed entries bypassing guards, null clears both; `ModuleManager.initTerminal`/`setTerminal` route through it under `TERMINAL_KEY="terminal"` (ModuleManager.java:428–453). New test asserts typed+keyed same-instance registration and keyed+typed add/replace/remove rejection.
3. **Scope** — `available_commands/` and `setters/` edits are compile-required repoints only (`Terminal`→`TerminalModule` param/field types, package-import repoints); `Command_Setter` still present (correctly FND-04b scope per §FND-04a goal "setter-side in FND-04b if still present"); `TerminalProgressCommandAdapter` untouched by this step (its `LxProgress*Int` repoint is FND-05's, documented). No orientation logic leaked into sibling-owned files.
4. **No commits** — HEAD unchanged at `295d4cd`; all changes staged/untracked working-tree only.

## Non-blocking observations

- **Guard-strictness asymmetry (flag for planner/orchestrator):** `TerminalModule` typed registration is guarded via `isFixedRootType` (typed replace/remove/storeModule rejected), while FND-05's `TerminalProgressControllerModule` is keyed-only (`LxProgressControllerInt.class` typed replace still succeeds — noted in FND-05 review). Section §1.4 mandates "fixed root … cannot override" without prescribing enforcement form; the asymmetry is defensible (terminal has a concrete fixed class, progress is interface-keyed) but a consolidation/unification decision belongs to a later step (FND-10 audit or dedicated consolidation).
- **Two `storeFixedRootModule` overloads coexist:** 3-arg typed+keyed (FND-04a) vs 2-arg keyed-only (FND-05). Different signatures, both bypass guards correctly; acceptable interim — flag for consolidation step.
- **`fetchTerminal`/`getTerminal` return concrete `TerminalModule`**, not `LxTerminalInt`. No spec text mandates interface-typed getters; consistent with FND-02b facade posture (concrete getters preserved). `LxTerminalInt` is not separately registered as a typed key — terminal is reachable via `TerminalModule.class` + `"terminal"` key. Acceptable; FND-10 may decide whether a role-interface typed entry is wanted.
- Stale comment `Terminal.start()` at `terminal/tools/InterruptibleInputStream.java:17` — correctly deferred to FND-04b (tools domain).
- docs/`expl` references to `Terminal`/`TerminalCommandController` untouched — FND-10/FND-11 scope.

## Another review pass required?

No. Step approved as implemented.
