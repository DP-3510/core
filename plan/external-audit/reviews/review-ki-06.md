# Review ki-06 — Advisory API-compat check in build (D17)

- step: ki-06 (stage: implementation), review round 1
- date: 2026-12-16
- verdict: APPROVED (source-level; no exec/write tools — verification evidence reused from implementer report)

## Evidence inspected

- `core/pom.xml` (full file): japicmp-maven-plugin 0.28.0 block lines 208–243; exec-maven-plugin 3.8.0 block lines 187–206.
- `core/japicmp-baseline.sh` (new, 75 lines, full read).
- Spec: `plan/external-audit/sections/06-known-issues-closure.md` ki-06 (lines 121–134); assessment D17 fix sketch; PLAN.md gate section.
- `plan/external-audit/STATUS.md` ki-06 row + implementer evidence entry (line 137).
- External: japicmp plugin docs/plugin descriptor cross-check for flag and report naming.
- Not verifiable by reviewer: `core/target/` absent at review time; `git worktree list` / `mvn` not runnable (no exec tools).

## Checks

| Criterion | Result |
|---|---|
| API-compat check present, runs in `verify` | PASS — `cmp` goal, verify phase (pom:234–242) |
| Compares built jar vs previous version | PASS — file-based oldVersion = baseline jar built from HEAD~1 (no release tags exist; JAPICMP_BASELINE_REF override provided) |
| Advisory only, never fails build | PASS — all 5 breakBuild* flags false (pom:227–231); script exits 0 on every path |
| Plugin versions pinned, ≥7 days old, no SNAPSHOT/latest | PASS — japicmp 0.28.0 (2026-11-27), exec-maven-plugin 3.8.0, literal pins |
| Baseline script: detached worktree, recursion guard, cleanup | PASS — mktemp worktree under target/, JAPICMP_BASELINE_BUILD guard, trap EXIT → `git worktree remove --force` + `rm -rf` |
| Report artifact produced | PASS per implementer evidence (real diffs detected and correctly classified compatible); target/ since cleaned — orchestrator confirmation at wave-final verify |
| Pom conventions, no unrelated edits | PASS — plugin placement/style consistent, no stray changes |

## Blocking findings

None.

## Non-blocking observations

1. Unreachable-edge advisory hole: if the baseline build fails AND the just-built jar is also missing, the script warns that "japicmp will fail on the missing baseline file" — could fail `verify`. Unreachable at `post-integration-test` (jar exists after `package`); optional future hardening.
2. Implementer reported report filenames as `japicmp-compat-report.{diff,md,xml,html}`; japicmp docs indicate single-execution reports are named `japicmp.*`. Cosmetic; confirm filename on next verify run.
3. `CURRENT_JAR` glob takes `head -n 1`; multiple leftover jars from non-clean builds could pick an older one — `clean verify` usage makes this a non-issue.

## Fix table

(none required)

## Re-review required?

No fix cycle. Wave-final `mvn clean verify` will confirm the report artifact end-to-end.
