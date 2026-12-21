# Review — app-qre-docs r2

- Step: `app-qre-docs` (docs)
- Repo: `/home/main/Projects/Repositories/own/apps/quant-research-engine` (branch `dev`)
- Date: 2026-12-12 (review round 2)
- Verdict: **APPROVED** (REVIEWED-ACCEPTED)

## Evidence inspected

- `git status --short` / `git diff --stat`: docs diff still limited to exactly the 6 declared files (`notes/docs/01-getting-started.md`, `notes/docs/04-configuration/01-remote-configurations.md`, `notes/docs/05-usage/01-commands.md`, `notes/docs/07-troubleshooting.md`, `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md`, `notes/next-gen-qre/04-delivery/10-operational-instructions.md`). The 6 modified `.java` files are residual uncommitted `app-qre-rename` work already REVIEWED-ACCEPTED; `simulation-to-validate/` remains untracked fixtures; `plan/` untouched; no commits.
- `git diff notes/next-gen-qre/04-delivery/10-operational-instructions.md` (full diff re-read):
  - Line ~102 now reads `` `$ edit-env-var` (hidden alias `$ edit-env`) `` … `` `$ rebuild-config` (hidden alias `$ rebuild-conf`) `` — canonical names primary, hidden aliases correctly demoted.
  - Line ~122 now reads `` `$ edit-env-var` + `$ rebuild-config` `` — canonical.
  - Alias comments at ~155/157 now say `hidden alias` (`= $ research-candidates hidden alias`, `= $ validate-candidate hidden alias`) — r1 non-blocking observation also addressed.
- Acceptance grep re-run by reviewer: `grep -rn 'reload-remote-configs\|remote-configs-stats\|reload-remote-reports\|remote-reports-stats\|qre-modules-stats' notes/ docs/ presets/ README.md CHANGELOG.md` → zero hits (exit 1).
- Core-name drift check: `grep -rn 'edit-env\|rebuild-conf' notes/ docs/ presets/ README.md CHANGELOG.md` → only the two `(hidden alias …)` parentheticals at line 102 remain; no other file references. `grep` for all canonical names (`reload-remote-config`, `remote-config-stats`, `reload-remote-report`, `remote-report-stats`, `modules-stats`) → every hit uses the canonical spelling; zero plural/prefixed remnants.

## Findings

None. The single r1 blocking finding is fully resolved; no regressions introduced; diff scope unchanged.

## Non-blocking observations

None remaining (the r1 optional consistency note about "hidden alias" wording was adopted).

## Required after fixes

No further review pass required — step is complete.
