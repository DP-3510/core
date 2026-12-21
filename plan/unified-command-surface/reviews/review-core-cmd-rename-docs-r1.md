# Review — core-cmd-rename-docs (round 1)

- Step: core-cmd-rename-docs (stage: docs)
- Date: 2026-12-12 (review round r1)
- Verdict: **APPROVED**

## Evidence inspected

1. `git status --porcelain` / `git diff --stat` (repo root, branch `dev`): 42 files changed,
   127 insertions / 88 deletions. All doc-side changes are confined to `docs/1.5.0/**` (37 files)
   and `CHANGELOG.md`. The 5 modified files under `core/src/**` (`CommandSetter.java`,
   `HelpCommand.java`, `EditEnvironmentVariableCommand.java`, `TerminalTest.java`,
   `TerminalCommandControllerTest.java`) belong to the already REVIEWED-ACCEPTED
   `core-cmd-rename-impl` and `core-cmd-rename-tests` steps — cumulative uncommitted work on `dev`,
   no commits made (`git log` unchanged at `60056b2`). No untracked files added.

2. Acceptance grep (run by reviewer, word-boundary aware — old names are prefixes of canonical
   ones, e.g. `rebuild-conf` ⊂ `rebuild-config`, `edit-env` ⊂ `edit-env-var`):
   `grep -rPn '\$( +)?(rebuild-conf|add-modules-stats|load-ntw-secrets|all-secrets-stats|run-stats|src-stats|stats|dbg-stats|ntw-stats|vlt-stats|clnts-stats|clnt-stats|edit-env)([^-a-z]|$)' docs README.md`
   → **zero hits (exit 1)**. A second bare-name sweep (`rebuild-conf|...|edit-env` without `$`,
   excluding canonical `rebuild-config`/`edit-env-var`) → only the English word "stats" in prose.
   docs/ contains only `1.5.0/` + `README.md`; root `README.md` and `docs/1.5.0/usage/terminal.md`,
   `docs/1.5.0/README.md` are unmodified and already canonical — consistent with implementer claim.

3. `docs/1.5.0/terminal/README.md` command tables (lines 77-108): exactly **20 canonical rows** —
   6 Main (`help`, `clear`, `start`, `stop`, `interrupt`, `terminate`), 8 Status
   (`all-stats`, `main-stats`, `runtime-stats`, `debugging-stats`, `network-stats`, `vault-stats`,
   `clients-stats`, `secrets-stats`), 6 Management (`edit-env-var`, `rebuild-tools`,
   `rebuild-config`, `modules-stats`, `load-network-secrets`, `remove-secrets`). No alias spellings
   remain; matches naming-spec §3.1's 20 canonical names.

4. `CHANGELOG.md` handling verified against the step criterion ("historical release entries MAY
   retain old names as dated records; current/unreleased entry uses canonical names"):
   - New `[1.5.1] - Unreleased` → `### Changed` bullet (lines 25-33) documents the canonical names,
     the hidden-alias policy, and the `run-stats`/`src-stats` removals — canonical-first.
   - `[1.5.0] - Unreleased` retains `$ edit-env` (line 70), `$ rebuild-conf` (lines 79, 85, 121),
     `$ run-stats` (line 159); `[1.4.5] - Unreleased` retains `$ run-stats` (line 159).
     Each verified to describe what that past line introduced (e.g. `$ run-stats` added in the
     1.4.5 line, `$ edit-env`/`$ rebuild-conf` introduced by the 1.5.0 line) — dated records,
     permitted by the criterion. Same convention as the accepted `sdk-rename-docs` step.

5. Deviation check: implementer extended touches to `arguments/{clients,network,main}/*.md`,
   `components/CoreRuntimeStatus.md`, `integration/README.md`. Reviewer inspected every diff hunk
   in those files (`git diff` on each): all are pure old→canonical substitutions or alias-column
   removals (e.g. `ClientsStatusCommand ... / $ clnt-stats` → canonical only,
   `CoreRuntimeStatus.md` drops the `$ run-stats` example line, `integration/README.md`
   `ntw-stats`/`clnt-stats` → `network-stats`/`clients-stats`). The extension is justified — those
   files contained hidden-alias spellings the docs/-wide zero-hit acceptance requires removing.
   No unrelated content edits found in any hunk.

6. User's concurrent edits preserved: `architecture/README.md` and `getting-started.md` diffs show
   only the rename applied on top of existing text (`$ edit-env` → `$ edit-env-var`,
   `$ rebuild-conf` → `$ rebuild-config`, `$ add-modules-stats` → `$ modules-stats`); surrounding
   user-authored content untouched — not clobbered.

7. `docs/1.5.0/arguments/**` diff sweep (`git diff docs/1.5.0/arguments/`): every changed line is a
   command-name substitution (`$ rebuild-conf`→`$ rebuild-config`, `/ $ clnt-stats` alias suffixes
   dropped, `Alias: $ edit-env-var` line removed in favor of canonical `$ edit-env-var`).

## Findings

Blocking: none.

Non-blocking observations:
- `getting-started.md` line ~248: `$ modules-stats   registered additional and typed modules`
  lost column alignment vs sibling rows (`$ all-stats           ...`) because the shorter canonical
  name kept the old padding — cosmetic only, inside a plain-text command list.
- `arguments/README.md`: the "Alias: `$ edit-env-var`" sentence was removed entirely rather than
  reworded; reads cleanly, no action needed.

## Re-review required?

No. Step is accepted as-is.
