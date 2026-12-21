# Review — app-fe-verify (round 1)

- Step: app-fe-verify | stage: tests | repo: /home/main/Projects/Repositories/own/apps/feature-engine (branch `dev`)
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

### Name lists vs naming-spec §3.6 canonical set

naming-spec §3.6 marks every registered name `unchanged`; the canonical set is:
`$ help` (replace), `$ parse-binance-market-data`, `$ delete-parsed-features`,
`$ strategies-stats`, `$ startup-stats`, `$ parallelism-stats`,
`$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`,
`$ remote-report-stats` (10 names total).

Verified directly in source:

- `L2CommandSetter.java`:
  - `NONINTERACTIVE_COMMAND_KEYS` (:38-45): `$ help`, `$ strategies-stats`, `$ remote-config-stats`, `$ remote-report-stats`, `$ startup-stats`, `$ parallelism-stats`.
  - `INTERRUPTIBLE_COMMAND_KEYS` (:46-51): `$ reload-remote-config`, `$ reload-remote-report`, `$ parse-binance-market-data`, `$ delete-parsed-features`.
  - `L2_COMMAND_KEYS` (:52-62): the 9 non-help names.
  - `placedCommands` puts (:217-226) and `placeCommand`/`replaceCommand` calls (:228-237): identical 10-name set, all canonical.
- `L2StartupValidator.java` `REQUIRED_COMMANDS` (:40-49): 8-name subset — `$ help`, `$ parse-binance-market-data`, `$ strategies-stats`, `$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`, `$ remote-report-stats`, `$ startup-stats`. Excludes `$ delete-parsed-features` and `$ parallelism-stats`; §3.6 only requires this set to be *unchanged*, and verify-only steps do not mandate edits, so this is conformant.
- `L2HelpCommand.java` (:28-44): lists all 9 non-help canonical names (`[$ parse-binance-market-data]`, `[$ delete-parsed-features]`, `[$ strategies-stats]`, `[$ reload-remote-config]`, `[$ remote-config-stats]`, `[$ reload-remote-report]`, `[$ remote-report-stats]`, `[$ startup-stats]`, `[$ parallelism-stats]`).
- `L2StartupValidatorTest.java` (:211-218): mirrors the same 8 `expectedCommands` names.
- `TerminalRuntimeTest.java` (:91-99, 225-226): asserts canonical names only.

### Stale/plural names

- `grep -rn 'reload-remote-configs\|remote-configs-stats\|remote-reports-stats\|reload-remote-reports' feature-engine/src/` → zero hits (exit 1).
- `grep -rn '\[\$ '` over `src/` outside help: embedded refs use only unchanged canonical names — `startup-stats` (Processing.java:94; ParseBinanceMarketDataCommand.java:105; DeleteParsedFeaturesCommand.java:85) and `strategies-stats` (ParseBinanceMarketDataCommand.java:216; DeleteParsedFeaturesCommand.java:195). Matches §3.6 "no message edits needed".

### Repo cleanliness

- `git status --porcelain` on `dev`: only untracked `plan/core-sdk-150-transfer/` and `plan/warmup-report-ranged-delete/` (other initiatives' plan dirs, untouched). Zero source modifications — consistent with verify-only step.

### Build evidence (produced by reviewer)

- `mvn -B -ntp -f feature-engine/pom.xml clean verify` → BUILD SUCCESS; `Tests run: 491, Failures: 0, Errors: 0, Skipped: 0`; total 16.7s. Matches implementer's claim.

## Findings

None blocking.

## Non-blocking observations

- `REQUIRED_COMMANDS` intentionally omits `$ delete-parsed-features` and `$ parallelism-stats` — pre-existing design, unchanged per §3.6; not a gap introduced by this step.
- `git status` shows two unrelated untracked `plan/` directories inside the feature-engine repo; not part of this step, left alone.

## Recommendation

No further review pass required. Step accepted; proceed to next pipeline step.
