# Review — app-qre-rename (round 1)

- Step id: app-qre-rename
- Stage: implementation
- Review round: 1
- Date: 2026-12-12
- Verdict: APPROVED

## Evidence inspected

- `sections/naming-spec.md` §3.7 — all 5 rename rows plus 3 alias demotions.
- `sections/execution-plan.md` step `app-qre-rename` (~line 248) — goal, touches, acceptance.
- `git diff` of all 6 modified files in `apps/quant-research-engine` (branch `dev`):
  - `quant-research-engine/src/main/java/io/github/dp3510/quant_research_engine/additional_modules/setters/L2CommandSetter.java` — 5 new canonical `placeCommand` primaries added at :61-65 (`$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`, `$ remote-report-stats`, `$ modules-stats`) BEFORE the 5 hidden aliases at :68-72 (`$ reload-remote-configs`, `$ remote-configs-stats`, `$ reload-remote-reports`, `$ remote-reports-stats`, `$ qre-modules-stats`), each alias instantiating the same command class. `$ research-candidates` (:91 → `RunIdealSearchCommand`), `$ validate-candidate` (:94 → `RunValidationCommand`), `$ inspect-positions` (:106 → `SimulationPositionsCommand`) remain registered as hidden aliases.
  - `commands/main/L2HelpCommand.java` — infrastructure group now lists the 5 canonical singular names only; `research-candidates`, `validate-candidate`, `inspect-positions` entries removed. Diff shows exactly those 3 removals + 5 name substitutions, nothing else.
  - `commands/common/NextGenCommandSupport.java:388` — message now `[$ reload-remote-config]`.
  - `commands/processing/RunRandomEntriesSimulationCommand.java:89,101` — messages now `[$ reload-remote-config]` / `[$ reload-remote-report]`.
  - `commands/infrastructure/reload/ReloadRemoteConfigurationsCommand.java:17` and `ReloadRemoteReportsCommand.java:17` — log strings now singular.
- Registration-vs-help consistency: extracted all `[$ ...]` keys from L2HelpCommand (36 canonical) and all `placeCommand` names from L2CommandSetter (36 canonical + 8 hidden aliases + `$ help` replaceCommand). Canonical sets match exactly; the only names in setter but not help are the 8 intentional hidden aliases. No `L2StartupValidator`/guard list exists in this repo (that lockstep item belongs to feature-engine §3.6).
- `grep -rn 'remote-configs\|remote-reports\|qre-modules-stats\|research-candidates\|validate-candidate\|inspect-positions' quant-research-engine/src/main/java/` → hits only at L2CommandSetter.java:68-72,91,94,106 (alias registrations) plus one dev-test comment `dev_tests/NextGenPersistenceDevTest.java:1165` naming a historical notes doc file (`07-remote-reports`), not a command. `src/test/` → zero hits.
- `grep -rn 'reload-remote-config\b\|remote-config-stats\|reload-remote-report\b\|remote-report-stats\|modules-stats'` outside setter/help → only the 5 intentionally updated embedded strings.
- `simulation-to-validate/` — untracked directory of JSON report fixtures, not part of this step's diff; untouched.
- Independently ran `cd quant-research-engine/quant-research-engine && mvn -q clean compile` → exit 0.
- Independently ran `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` from repo root → BUILD SUCCESS (6.6s, repackaged boot jar).

## Findings

No blocking findings. Every §3.7 row verified: 5 plural/prefixed names became canonical singular with old spellings kept as working hidden aliases; 3 demoted commands remain functional aliases but are absent from help; all embedded `[$ ...]`/`[...]` name strings updated to canonical; help shows canonical only.

## Non-blocking observations

- `NextGenPersistenceDevTest.java:1165` comment references `07-remote-reports` — a notes doc filename (historical record), correctly left alone per naming-spec §5; doc updates belong to `app-qre-docs`.
- Hidden aliases are placed immediately after their canonical primaries under a `// hidden aliases of the infrastructure commands` comment — consistent with the step's alias-grouping intent; the 3 pre-existing aliases (research-candidates, validate-candidate, inspect-positions) remain inline in their groups rather than regrouped, which is acceptable since they were already alias placements.

## Further review

No further review pass required.
