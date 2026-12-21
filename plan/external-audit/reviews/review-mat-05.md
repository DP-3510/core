# Review — mat-05 (JaCoCo coverage report wiring)

- reviewer: independent review subagent
- verdict: **APPROVED**
- spec: sections/04-maturity-program.md §mat-05; decision D21 = no thresholds

## Findings
1. pom.xml diff confined to jacoco `report` execution: comment (mat-05/D21 cite) + explicit `<formats>` HTML/XML/CSV (core/pom.xml:183-192). No `check` goal, no limits — D21 compliant.
2. maturity-baseline.md §7 accurate: awk column map verified against real jacoco.csv header; python DictReader snippet correct; paths exist.
3. CI already uploads core/target/site/jacoco/ (ci.yml:52-57) — no CI change required.
4. jacoco plugin version 0.8.16 and all other config unchanged.
5. Files touched: pom.xml, maturity-baseline.md §7, STATUS.md only.

## Non-blocking observations
- Baseline numbers deliberately not re-measured (filtered test run); re-measure deferred to next full clean verify — documented in §7.
