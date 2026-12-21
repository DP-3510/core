# Review — Step E2 (infra-plane command renames)

- Step: E2 — infra-plane `list-*`/`saved-*`→`ls-*`, `reload-*`→`rl-*`, `purge-*`→`pg-*` (services/configs/reports/tokens/entities)
- Stage: EXECUTE / review round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status`/`git diff` in `/home/main/Projects/Repositories/own/apps/infra-plane`: exactly two modified files —
  `infra-plane/src/main/java/io/github/dp3510/infra_plane/additional_modules/setters/L1CommandSetter.java` and
  `infra-plane/src/main/java/io/github/dp3510/infra_plane/additional_modules/command/main/L1HelpCommand.java`.
  No other files touched.
- `sections/ecosystem-and-publication.md:18-28` — the approved per-repo rename table for apps/infra-plane.
- Full content of both modified files re-read (not just diff hunks).
- Grep of the whole repo for old names `(list|saved|reload|purge)-(services|configs|reports|tokens|entities)`:
  zero hits in `*.java` (src and test). Non-Java grep for `$ <old>-*` outside `plan/`: zero hits.
  Remaining old-name occurrences are only inside `apps/infra-plane/plan/{core-alignment,qre-patterns-rollout}/`
  historical planning docs — outside the step's touch domain and explicitly not source/test references.
- `placeCommand` audit: `L1CommandSetter.java` is the only registration site in the repo; it now registers
  exactly the 15 canonical commands (`ls-*` ×5, `rl-*` ×5, `pg-*` ×5) plus `$ help` via `replaceCommand`.
  Both legacy aliases (`$ list-*`, `$ saved-*`) removed — matches "zero aliases" convention and the spec table.
- Help rows: `L1HelpCommand.java` shows all 15 new names via `Output.formatSection("INFRA-PLANE commands", …)`
  under groups "List entities" / "Reload entities" / "Purge entities" — consistent with the registered set,
  1:1 mapping, no stale rows.
- Naming: all names ≤ 24 chars, kebab-case, verb prefixes per spec (`ls-` list, `rl-` reload, `pg-` purge).
- Style: no functional change beyond string literals; existing structure/imports/style untouched.
- Reviewer-run verification: `mvn -B -ntp -f infra-plane/pom.xml test` → **BUILD SUCCESS,
  Tests run: 27, Failures: 0, Errors: 0** (~10s). Reproduces implementer's clean-verify claim
  (note: `test` goal, not full `clean verify` — sufficient for a string-rename step; no API changes).

## Findings

None blocking.

## Non-blocking observations

- Command class names remain `SavedServicesListCommand`, `ReloadSaved*Command`, `PurgeSaved*Command` and
  variable names like `savedServicesListCommand` — spec renames command *strings* only; class renames are
  not in the E2 table. Consistent with other ecosystem steps.
- Help descriptions still say "saved services …" etc. — descriptive text, not command names; unchanged
  per spec (spec table covers command strings only).
- `apps/infra-plane/plan/` docs still reference old names — historical plan artifacts; per
  `ecosystem-and-publication.md:259` the post-rename grep requirement is "zero hits in src (docs/notes
  updated by their own steps)". No infra-plane notes/README command refs found outside `plan/`.

## Follow-up

No further review pass required for E2. E10 publication must split these two files as the infra-plane
rename commit on `dev` (per publication plan), keeping them separate from any concurrent-step changes.
