# FND-02a review — Core root package move (round 1)

- Step: FND-02a (implementation, mechanical move)
- Stage reviewed against: `plan/execution-management/sections/01-foundation-module-orientation.md` §1.2/§1.6 + step card FND-02a
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (all produced independently by reviewer)

1. **Git state / no commits**: `git log` HEAD = `295d4cd` (unchanged); `git status --porcelain` = 259 entries, all wave-state `M`/`RM`/`??` — no commits, no stash. Moves staged as `RM` renames (rename history preserved).
2. **Old package fully gone**: `grep -rn "io\.github\.dp3510\.core\.main" core/src` → **0 hits** (covers package decls, imports, javadoc, wildcards). `core/src/main/java/io/github/dp3510/core/main/` directory does not exist. Remaining `.../available_commands/main/` dirs are the unrelated terminal-command group.
3. **HEAD inventory vs moved set**: `git ls-tree -r HEAD` shows exactly 5 files under `main/` (`ModuleManager`, `CoreStarter`, `CoreBootstrap`, `CoreRuntimeStatus`, `CoreBootstrapProgressController`) + `tools/CoreVersion.java` + test `tools/CoreVersionTest.java` — all 7 present under `io/github/dp3510/core/core/` (main) and `core/core/` (test). Nothing left behind, nothing extra.
4. **Package decls**: all 6 main files declare `package io.github.dp3510.core.core;` (line 1); `CoreVersionTest` declares the same in the mirrored test package per §1.6.
5. **Content unchanged except package decl**: `diff <(git show HEAD:<old path>) <new path>` per file — `CoreBootstrap`, `CoreBootstrapProgressController`, `CoreVersion`: **zero** non-package diff lines. `ModuleManager` (106), `CoreStarter` (34), `CoreRuntimeStatus` (16) non-package diff lines are **all** pre-approved REN-01/REN-02 `XConfigurations`→`XModule` renames (verified by filtering: every differing line contains Configurations/configurations/Module/module or is brace context of renamed blocks). No FND-02a-attributable logic change.
6. **No FND-02b scope creep**: `grep "ModuleManagerModule|REGISTRY|LxModuleRegistryInt" core/.../core/ModuleManager.java` → empty; moved files' interface imports (`LxTerminalProgress*Int`) identical to HEAD. `interfaces/` changes in tree are FND-01's (17 new untracked `Lx*Int` + 1 modified) — parallel-agent scope, not attributable to FND-02a.
7. **Test tree**: zero old-package refs in `core/src/test`; `CoreVersionTest` diff vs HEAD = package decl + REN-05/REN-01 updates only (expected version literal, `MainModule` type). No `main` test package existed at HEAD.
8. **expl/ boundary**: `grep -rln "io\.github\.dp3510\.core\.main" expl/` → 7 files (3 `.java` consumer sources + docs/env) still on old package — correct, FND-11 scope (expl migrates last; not part of `core/pom.xml` build).
9. **Build (reviewer-run)**: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, `Tests run: 594, Failures: 0, Errors: 0, Skipped: 0` (~22s), jar `core-2.0.0-beta-01-SNAPSHOT.jar` built, jacoco 152 classes.
10. **Import sweep**: 88 files under `core/src` reference `io.github.dp3510.core.core.` (incl. the 6 moved files' own package decls); 44 test files reference the new package. `MainModule.java:5` imports `io.github.dp3510.core.core.CoreVersion`. Repo-wide `io.github.dp3510.core.tools.CoreVersion` → only hits are historical `plan/oss-readiness-core/step-evidence/**` snapshots (not live code).

## Acceptance criteria check

- `mvn clean verify` green → **PASS** (594 tests, reviewer-produced).
- `grep -rn "io.github.dp3510.core.main.ModuleManager" core/src` → **0 hits** (stronger than "only intended references").

## Findings

None blocking.

## Non-blocking observations

- Docs/prose still reference the old package: 12 files under `docs/`+`README.md`, 16 total incl. `expl/` — DOC-*/FND-11 scope per plan precedent; noted, not a defect.
- Staged rename index entries carry pre-edit (HEAD-identical) content with package-decl fixes unstaged in worktree — cosmetic wave-state artifact, consistent with prior steps; no action.
- Implementer claimed "~87 files" import-updated; reviewer counts 88 `core.core.` references — immaterial.

## Re-review required?

No. Step APPROVED.
