# Review — app-infra-plane-rename (round 1)

- Step id: `app-infra-plane-rename`
- Stage: implementation
- Review round: 1
- Date: 2026-12-12
- Repo: `/home/main/Projects/Repositories/own/apps/infra-plane` (branch `dev`)
- Verdict: **APPROVED**

## Evidence inspected (all produced by this reviewer)

- `git status` / `git diff` in apps/infra-plane: exactly two modified files —
  `infra-plane/.../setters/L1CommandSetter.java` and
  `infra-plane/.../command/main/L1HelpCommand.java`. No other source files touched.
- `L1CommandSetter.java:26-58` full read: `$ help` `replaceCommand` untouched;
  for each of the five list commands a single command instance is registered
  under BOTH the canonical `$ list-*` name and the old `$ saved-*` name via
  `placeCommand` (same instance → hidden alias semantics per naming-spec §3.3):
  - `SavedServicesListCommand` → `$ list-services` + `$ saved-services` (:28-30)
  - `SavedConfigsListCommand` → `$ list-configs` + `$ saved-configs` (:32-34)
  - `SavedReportsListCommand` → `$ list-reports` + `$ saved-reports` (:36-38)
  - `SavedTokensListCommand` → `$ list-tokens` + `$ saved-tokens` (:40-42)
  - `SavedEntitiesListCommand` → `$ list-entities` + `$ saved-entities` (:44-46)
  - All five `reload-*` (:48-52) and five `purge-*` (:54-58) registrations unchanged.
- `grep -rn 'saved-cofngis' infra-plane/src/` → zero hits (hard removal confirmed).
- `grep -rn 'saved-services|saved-configs|saved-reports|saved-tokens|saved-entities' infra-plane/src/`
  → only `L1CommandSetter.java` (the alias registrations). No embedded `[$ saved-*]`
  name strings in any command class.
- `grep -rn 'placeCommand|replaceCommand' infra-plane/src/main/java` → only
  `L1CommandSetter.java`; no other setter/guard duplicates command names.
- `L1HelpCommand.java` diff: help map now lists `[$ list-services]`,
  `[$ list-configs]`, `[$ list-reports]`, `[$ list-tokens]`, `[$ list-entities]`
  only; group renamed "List entities"; `saved-*` absent from help.
- `mvn -q -B -ntp -f infra-plane/pom.xml compile` run by reviewer from repo root
  → exit 0 (BUILD SUCCESS, quiet).
- `plan/` inside the infra-plane repo is an untracked pre-existing directory
  (file mtimes 2026-12-11, before this step); sdks/core `plan/unified-command-surface/`
  untouched by the implementer.

## §3.3 row-by-row check

| Row | Result |
|---|---|
| `$ saved-services` → `$ list-services`, old → hidden alias | PASS (same instance, :28-30) |
| `$ saved-configs` → `$ list-configs`, old → hidden alias | PASS (:32-34) |
| `$ saved-cofngis` → REMOVED | PASS (zero hits) |
| `$ saved-reports` → `$ list-reports`, old → hidden alias | PASS (:36-38) |
| `$ saved-tokens` → `$ list-tokens`, old → hidden alias | PASS (:40-42) |
| `$ saved-entities` → `$ list-entities`, old → hidden alias | PASS (:44-46) |
| 5× `reload-*` unchanged | PASS (:48-52) |
| 5× `purge-*` unchanged | PASS (:54-58) |
| `$ help` replace untouched | PASS (:26) |

## Findings

None blocking.

Non-blocking observations:
- Alias `placeCommand` lines do not repeat the `// entities list commands`
  comment per pair; style is consistent with the file's existing grouped-comment
  convention. No action required.
- Acceptance criterion mentions `mvn ... clean verify`; reviewer ran `compile`
  (exit 0) as instructed by the orchestrator. Module has no test sources
  (`find infra-plane/src -type d -name test` → none), so `verify` adds nothing
  beyond compile; implementer's compile evidence is sufficient.

## Follow-up

No further review pass required for this step.
