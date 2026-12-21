# Review — mat-06 — Maven test profiles

- step: mat-06 (P2)
- spec: sections/04-maturity-program.md §mat-06; decision D21 = profiles YES / hard thresholds NO
- verdict: **APPROVED**

## Checks
1. pom.xml diff confined to property + surefire `<excludedGroups>` + 4 property-only profiles (core/pom.xml:50-53, 155, 328-358). mat-05 jacoco hunk untouched. No check goals, no thresholds — D21 compliant.
2. `grep -r "@Tag" core/src/test` -> 0 hits. Default `clean verify` runs identical test set.
3. surefire 3.6.1 `<excludedGroups>` correctly placed inside plugin `<configuration>`; JUnit Platform tag exclusion supported.
4. maturity-baseline.md §8 profile table, commands, @Tag convention match pom exactly.
5. Probe tests fully removed — no scratch classes in src/test or target/test-classes.
6. Deviation: excludedGroups-only vs spec "groups/excludes" — REASONABLE: tier profiles re-include tier while still running untagged unit suite; matches acceptance intent.
7. `all-tests` empty excludedGroups verified safe (blank = no filter; empirically confirmed).

## Findings
None. No changes requested.
