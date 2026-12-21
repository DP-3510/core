# Strict-main baseline refresh after upstream advance

- initiative: `oss-readiness-core`
- research date: 2026-12-09
- trigger: `impl-00` hard gate found fresh `origin/main` had advanced before branch creation

## 1. New strict-main facts

Fresh `origin/main` after `git fetch origin`:

```text
commit=eed7931cc889afc706bab2466c0042e1226e16a6
parents=40961ac60efb23ea19f0dd2ff2c47c0b827a7d8e e41b8d527ad4e0484263bd65b245affe0763140d
subject=Merge pull request #16 from DP-3510/feature/core-1.5.0-runtime-logging-output
```

Validation commands run by the orchestrator showed:

```text
git diff --name-status origin/main e41b8d527ad4e0484263bd65b245affe0763140d
# no output

git merge-base origin/main feature/core-1.5.0-runtime-logging-output
e41b8d527ad4e0484263bd65b245affe0763140d
```

Therefore fresh strict `origin/main` is tree-identical to the former feature tip. The six post-usage file-logging correction commits that were feature-only during initial research are now part of strict latest `main` through merge PR #16.

## 2. Updated strict-main inventory

Measured against fresh `origin/main` `eed7931cc889afc706bab2466c0042e1226e16a6`:

```text
production Java files: 83
test Java files: 22
@Test annotations: 109
exact production // WRITE section comments: 4
tracked plan paths: 1
tracked .env/*.env paths: 9
```

File-logging constants now present in strict `main`:

```text
MODE_ALL_IN_ONE
MODE_PER_TYPE
MODE_MIXED
```

## 3. Consequences for the approved plan

1. The implementation base remains strict latest `origin/main`, exactly as the user decided. The baseline hash must now be `eed7931cc889afc706bab2466c0042e1226e16a6` unless a future fetch advances it again.
2. `MIXED`, corrected `<run>`/date-index file-logging behavior, the partial-rebuild correction, `FileLoggingRebuildIntegrationTest`, and the corrected file-logging docs are baseline facts, not feature-only exclusions.
3. Prior plan text that says those corrections are excluded or must not be documented is stale and must be amended before restarting `impl-00`.
4. Test inventory returns to the feature-tree counts already visible in early research: 22 test files and 109 `@Test` annotations.
5. Strict `main` now tracks one legacy plan path, almost certainly `plan/2026-12-08-file-logging-post-usage-corrections.md`. Because the user confirmed that `plan/` remains local-only, open-source hygiene planning must explicitly handle removal or sanitization of this tracked legacy plan file before publication. The untracked initiative plan tree remains local-only.
6. Nine env-template paths remain tracked and unaudited; no `.env` contents were read.
7. The four exact non-CRUD `// WRITE` comments remain present and unchanged as migration targets.

## 4. Required plan amendment before retrying `impl-00`

Before another `impl-00` attempt, the plan must be updated to:

- replace the old researched baseline hash with the fresh hash plus a repeat-fetch gate;
- treat the former six correction commits as baseline content;
- update file-logging documentation requirements from pre-correction strict-main behavior to corrected current strict-main behavior;
- update test counts and audit expectations;
- add the tracked legacy `plan/2026-12-08-file-logging-post-usage-corrections.md` file to public-hygiene scope;
- preserve the hard gate that any future `origin/main` advance requires reanalysis.

No production code was changed for this refresh. No `.env` contents were read. No branch, commit, push, or publication action was performed.
