# Review — app-qre-docs r1

- Step: `app-qre-docs` (docs)
- Repo: `/home/main/Projects/Repositories/own/apps/quant-research-engine` (branch `dev`)
- Date: 2026-12-12 (review round 1)
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git status` / `git diff` on the QRE repo: docs diff is limited to exactly the 6 claimed files — `notes/docs/01-getting-started.md`, `notes/docs/04-configuration/01-remote-configurations.md`, `notes/docs/05-usage/01-commands.md`, `notes/docs/07-troubleshooting.md`, `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md`, `notes/next-gen-qre/04-delivery/10-operational-instructions.md`. The 6 modified `.java` files are residual uncommitted `app-qre-rename` work already REVIEWED-ACCEPTED; `simulation-to-validate/` is untracked fixtures (same as prior review noted). `plan/` untouched; no commits.
- Acceptance grep run by reviewer: `grep -rn 'reload-remote-configs\|remote-configs-stats\|reload-remote-reports\|remote-reports-stats\|qre-modules-stats' notes/ docs/ presets/ README.md CHANGELOG.md` → zero hits (exit 1). Matches implementer claim.
- Alias grep: `research-candidates` / `validate-candidate` appear only in `notes/docs/05-usage/01-commands.md:42,44` marked `(hidden alias)` and in `10-operational-instructions.md:155,157` as `# (= $ ... alias)` comments. `inspect-positions` has zero doc hits (never documented — fine, it stays a hidden alias per §3.7).
- Diff correctness: all plural→singular renames match naming-spec §3.7 rows (`reload-remote-config`, `remote-config-stats`, `reload-remote-report`, `remote-report-stats`, `modules-stats`); the embedded error string `[$ reload-remote-configs]` in `04-configuration/01-remote-configurations.md:129` and `07-troubleshooting.md:12` correctly updated to `[$ reload-remote-config]`, matching the already-accepted code change at `NextGenCommandSupport.java:388`. Alias demotion in `05-terminal-commands.md` (aliases removed from the indicative list) is consistent with §4.3.
- `presets/README.md`, `docs/`, `README.md`, `CHANGELOG.md`, `notes/docs/05-usage/02-workflows.md` contain no renamed-name references — zero hits confirmed by the same grep scope.
- Historical/dated docs untouched: no modifications under `plan/**` or dated `notes/` entries; only the 6 current-doc files changed.

## Findings (ordered by severity)

### Blocking

1. **`notes/next-gen-qre/04-delivery/10-operational-instructions.md` documents core commands with the alias direction backwards (lines ~102 and ~122).**
   - Line 102: `` `$ edit-env` (alias `$ edit-env-var`) `` … `` `$ rebuild-conf` then rebuilds … ``
   - Line 122: `` Output-toggle-only changes made through `$ edit-env` + `$ rebuild-conf` … ``
   - Per naming-spec §3.1 (REVIEWED-ACCEPTED core rename), the canonical names are now `$ edit-env-var` and `$ rebuild-config`; `$ edit-env` and `$ rebuild-conf` are hidden aliases. The doc presents the hidden aliases as canonical and the canonicals as the alias — factually wrong post-rename, and it teaches users the deprecated spellings as primary.
   - **In-scope ruling:** YES, blocking. §5 explicitly names `notes/next-gen-qre/04-delivery/10-operational-instructions.md` as a current operational doc to be updated; §3.7 lockstep covers `notes/next-gen-qre/**` operational docs; the file is in this step's declared touch domain; and the step's goal is canonical naming across the current operational surface. Core renames (§3.1) are part of the same initiative whose canonical surface this doc describes — a current runbook that instructs operators to type the alias spellings as canonical contradicts the unified surface the plan ratified. This is not a historical/dated doc (§5 carve-out does not apply).
   - **Required fix:** rewrite both spots to canonical names — e.g. `` `$ edit-env-var` (hidden alias `$ edit-env`) `` … `` `$ rebuild-config` `` at line ~102, and `` `$ edit-env-var` + `$ rebuild-config` `` at line ~122 (hidden-alias parenthetical optional but consistent with the file's alias-note style).

### Non-blocking observations

1. `10-operational-instructions.md:155,157` still annotate `# (= $ research-candidates alias)` / `# (= $ validate-candidate alias)` without the word "hidden". Technically true (aliases still resolve) but inconsistent with `01-commands.md`'s `(hidden alias)` marking. Optional consistency fix while the file is open; not required.
2. No `CHANGELOG.md` entry was added for the doc rename. Not required by §3.7 lockstep or §5 (sdk-rename-docs added one because its spec row called for it; QRE's row does not). No action.

## Verification commands run by reviewer

- `git status --short`, `git diff --stat`, `git diff` on all 6 docs files (evidence above).
- Acceptance greps quoted above over `notes/ docs/ presets/ README.md CHANGELOG.md` (exit 1 = zero hits).
- `grep -rn` for all §3.1/§3.2/§3.7 renamed names and alias names across the same scope (only hits: the flagged `edit-env`/`rebuild-conf` lines and the two alias comments).

## Required after fixes

Another review pass (r2) is required — re-check the two corrected lines and confirm no other core-command references in the file drifted.
