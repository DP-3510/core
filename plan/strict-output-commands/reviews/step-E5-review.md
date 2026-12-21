# Step E5 review — runtime-market-data-collector command renames + L2HelpCommand normalization

- Step: E5 (impl stage, ecosystem rename wave)
- Review round: r1
- Date: 2026-12-15
- Repo: `/home/main/Projects/Repositories/own/apps/runtime-market-data-collector`
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` in the target repo: only two modified files —
  `runtime-market-data-collector/src/main/java/io/github/dp3510/runtime_market_data_collector/additional_modules/setters/L2CommandSetter.java`
  and `.../commands/main/L2HelpCommand.java`. No other files touched; no scope creep.
- Spec table: `plan/strict-output-commands/sections/ecosystem-and-publication.md:118-135`.
- Full diff of both files (36 insertions, 29 deletions).
- Repo-wide greps for every old command name and every new name across `*.java`, `*.md`, `*.txt`.
- `LxNonInteractiveCommandInt` interface at `sdks/core/core/src/main/java/io/github/dp3510/core/interfaces/LxNonInteractiveCommandInt.java:6` (extends `LxCommandInt`, marker interface) and `LogOutput.printCommandOutput` at `core/tools/debugging/LogOutput.java:144` — both exist in the installed core.
- Reference pattern: `apps/market-data-collector/.../commands/main/L2HelpCommand.java` (already normalized in an earlier step).
- Collision check: core `CommandSetter` registers `$ rtm-stats` (core/core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java:41) — confirms the spec note that `rtm-state` must NOT be `rtm-stats`; SDK `L1CommandSetter` registers only `$ infra-stats`, `$ ld-infr-sec`, `$ all-stats`, `$ help` — no collision with any new name.
- Build evidence (reviewer-inspected artifacts, not re-run): `target/classes/.../L2CommandSetter.class` and `L2HelpCommand.class` recompiled 2026-12-15 01:14:22; `target/surefire-reports/*.txt` written 01:14:24–25 — 13 test classes, **Tests run: 50, Failures: 0, Errors: 0, Skipped: 0** summed across reports. Reproduces the implementer's "clean verify 50 tests green" claim with fresh artifacts.

## Acceptance criteria check

1. **Renames match spec table exactly** — verified line-by-line against ecosystem-and-publication.md:120-131:
   - `$ runtime-start`/`$ runtime-stop` → `$ rtm-start`/`$ rtm-stop` (L2CommandSetter.java:34-35; help :22-23)
   - `$ runtime-status` → `$ rtm-state` — correctly NOT `-stats` (setter :36, help :24); avoids collision with core's `$ rtm-stats`
   - `$ collection-start/stop/status` → `$ col-start`/`$ col-stop`/`$ col-state` (setter :37-39, help :27-29)
   - `$ force-catch-up` → `$ f-catch-up` (setter :40, help :30)
   - `$ reload-remote-config` → `$ rl-rem-cfg` (setter :41, help :33)
   - `$ remote-config-stats` → `$ rem-cfg-stats` (setter :42, help :34)
   - `$ apply-remote-config` → `$ app-rem-cfg` (setter :43, help :35)
   - `$ reload-remote-report` → `$ rl-rem-rpt` (setter :44, help :36)
   - `$ remote-report-stats` → `$ rem-rpt-stats` (setter :45, help :37)
   - `$ flush-remote-report` → `$ flsh-rem-rpt` (setter :46, help :38)
   - Help table rows are 1:1 with the registered command set; group titles (Runtime / Collection / Infrastructure) preserved.
2. **Help normalization** — `L2HelpCommand` now `implements LxNonInteractiveCommandInt` (was `LxCommandInt`), `System.out.print(commandText)` replaced by `LogOutput.printCommandOutput(this.commandText)` with a null guard emitting `ProcessingResult.error(LogStatus.ERROR, ...)`. Matches the spec requirement and the market-data-collector pattern.
3. **Old names zero in command surface** — grep for all 12 old names across `*.java`: remaining hits are exclusively HTTP REST endpoint paths (`EndPointConfigurations.java:21-29`, `CollectionController.java:102,108`, `InfrastructureController.java:43-98`, `HttpControlContractTest.java:35,37`) which the plan explicitly leaves unchanged. No `placeCommand`/`replaceCommand`/`fetchCommand` references old names; `L2CommandSetter` is the only command-registration site in the repo.
4. **Name length** — all 12 new names are 8–13 chars, well under the 24-char cap.
5. **Style** — DP-3510 conventions preserved: `ProcessingResult` error/success returns, try/catch wrappers, import sections, getter one-liner, `@Override` added on `processing()`. `rtm-state` naming consistent with the `-state` live-state convention.
6. **Build** — fresh surefire artifacts show 50/50 green compiled against the renamed sources.

## Findings

None blocking.

## Non-blocking observations

- `L2HelpCommand.processing()` uses a null-check + `ProcessingResult.error` early-return without a try/catch, whereas market-data-collector's normalized version wraps the call in try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, ...)`. `processing()` is an interface-fixed `void` signature (narrow exception to the try/catch rule), and `LogOutput.printCommandOutput` on a non-null composed string is not an expected failure path — acceptable as implemented; noted only for cross-repo consistency.
- Command class names (`RuntimeStatusCommand`, `ForceCatchUpCommand`, etc.) intentionally unchanged — the spec renames command strings only, consistent with the E2 precedent in infra-plane.
- `fetchCommandText()` retained on `L2HelpCommand`, matching the `L1HelpCommand` composition pattern already in use.

## Re-review required

No — approved as-is.
