# Section — Ecosystem command renames, docs, docker, publication

Naming rule + verb/prefix dictionary: `commands-and-output.md` (normative).
`-status` is banned; `-stats` for reports, `-state` for live-state commands.

## Per-repo rename tables

### sdks/infra-plane-integration-sdk (L1CommandSetter.java)

| old | new |
| --- | --- |
| `$ infrastructure-stats`, `$ infr-stats` | `$ infra-stats` |
| `$ load-infrastructure-secrets`, `$ load-infr-secrets` | `$ ld-infr-sec` |

Files: `setters/L1CommandSetter.java`, `commands/main/L1HelpCommand.java`
(embedded names :23-27), `L1CommandSetterTest` (asserts old names — update).

### apps/infra-plane (L1CommandSetter.java)

| old | new |
| --- | --- |
| `$ list-services`, `$ saved-services` | `$ ls-services` |
| `$ list-configs`, `$ saved-configs` | `$ ls-configs` |
| `$ list-reports`, `$ saved-reports` | `$ ls-reports` |
| `$ list-tokens`, `$ saved-tokens` | `$ ls-tokens` |
| `$ list-entities`, `$ saved-entities` | `$ ls-entities` |
| `$ reload-services` … `$ reload-entities` | `$ rl-services`, `$ rl-configs`, `$ rl-reports`, `$ rl-tokens`, `$ rl-entities` |
| `$ purge-services` … `$ purge-entities` | `$ pg-services`, `$ pg-configs`, `$ pg-reports`, `$ pg-tokens`, `$ pg-entities` |

Files: `additional_modules/setters/L1CommandSetter.java`,
`command/main/L1HelpCommand.java` (:23-41), any setter/help tests.

### apps/market-data-collector (L2CommandSetter.java)

| old | new |
| --- | --- |
| `$ load-binance-spot-market-data` | `$ ld-bn-spot` |
| `$ load-binance-usdm-market-data` | `$ ld-bn-usdm` |
| `$ load-binance-coinm-market-data` | `$ ld-bn-coinm` |
| `$ validate-integrity` | `$ val-integrity` |
| `$ reload-remote-config` | `$ rl-rem-cfg` |
| `$ remote-config-stats` | `$ rem-cfg-stats` |
| `$ reload-remote-report` | `$ rl-rem-rpt` |
| `$ remote-report-stats` | `$ rem-rpt-stats` |
| `$ mdc-modules-stats` | `$ mdc-mod-stats` |
| `$ modules-stats` (putIfAbsent no-op vs core) | REMOVED — core `$ mod-stats` covers it; update L2HelpCommand text |

Files: `additional_modules/setters/L2CommandSetter.java`,
`commands/main/L2HelpCommand.java` (:22-34), related tests.

### apps/feature-engine (L2CommandSetter.java)

| old | new |
| --- | --- |
| `$ parse-binance-market-data` | `$ prs-bn-md` |
| `$ delete-parsed-features` | `$ del-parsed-feat` |
| `$ strategies-stats` | `$ strat-stats` |
| `$ startup-stats` | `$ boot-stats` |
| `$ reload-remote-config` | `$ rl-rem-cfg` |
| `$ remote-config-stats` | `$ rem-cfg-stats` |
| `$ reload-remote-report` | `$ rl-rem-rpt` |
| `$ remote-report-stats` | `$ rem-rpt-stats` |
| `$ performance-stats`, `$ parallelism-stats` | `$ perf-stats` |
| `$ modules-stats` + `$ feature-engine-modules-stats` (replaceCommand) | `$ mod-stats` via replaceCommand (keeps override semantics) |

HARD-CODED NAME REFERENCES (must update, tests will fail otherwise):
- `L2CommandSetter.java:39-66` key arrays.
- `L2StartupValidator.REQUIRED_COMMANDS` (:40-48) — startup FAILS if names
  drift; update to new names.
- `TerminalRuntimeTest.java:93-124` asserts ~15 command names — update.
- `commands/main/L2HelpCommand.java` (:28-45) embedded names.

### apps/quant-research-engine (L2CommandSetter.java)

| old | new |
| --- | --- |
| `$ reload-remote-config`, `$ reload-remote-configs` | `$ rl-rem-cfg` |
| `$ remote-config-stats`, `$ remote-configs-stats` | `$ rem-cfg-stats` |
| `$ reload-remote-report`, `$ reload-remote-reports` | `$ rl-rem-rpt` |
| `$ remote-report-stats`, `$ remote-reports-stats` | `$ rem-rpt-stats` |
| `$ modules-stats`, `$ qre-modules-stats` | `$ qre-mod-stats` (avoids putIfAbsent loss to core `$ mod-stats`) |
| `$ workspace-create/use/current/list/inspect/archive/reactivate` | `$ ws-create`, `$ ws-use`, `$ ws-current`, `$ ws-list`, `$ ws-inspect`, `$ ws-archive`, `$ ws-reactivate` |
| `$ run-random-simulation` | `$ rn-rand-sim` |
| `$ run-mirror-simulation` | `$ rn-mirror-sim` |
| `$ run-candidate-simulation` | `$ rn-cand-sim` |
| `$ research-candidates` alias | REMOVED |
| `$ run-ideal-search` | `$ rn-ideal` |
| `$ run-optimization` | `$ rn-optim` |
| `$ run-validation`, `$ validate-candidate` | `$ rn-valid` |
| `$ record-validation-outcome` | `$ rec-valid-res` |
| `$ clone-candidate-weights` | `$ cln-cand-w` |
| `$ graceful-stop` | `$ g-stop` |
| `$ resume-processing` | `$ res-proc` |
| `$ inspect-simulation` | `$ insp-sim` |
| `$ inspect-candidate` | `$ insp-cand` |
| `$ analyze-simulation` | `$ ana-sim` |
| `$ simulation-report` | `$ sim-rpt` |
| `$ simulation-balance-chart` | `$ sim-bal` |
| `$ simulation-drawdown-chart` | `$ sim-dd` |
| `$ simulation-results-chart` | `$ sim-res` |
| `$ simulation-positions`, `$ inspect-positions` | `$ sim-pos` |
| `$ inspect-position` | `$ insp-pos` |
| `$ simulation-actions` | `$ sim-act` |
| `$ compare-simulations` | `$ cmp-sim` |
| `$ analyze-candidate` | `$ ana-cand` |
| `$ analyze-ideal-search-run` | `$ ana-ideal` |
| `$ analyze-optimization-run` | `$ ana-optim` |
| `$ analyze-validation-run` | `$ ana-valid` |
| `$ verify-audit-chain` | `$ ver-audit` |

Files: `additional_modules/setters/L2CommandSetter.java`,
`commands/main/L2HelpCommand.java` (:21-98), command tests.
DOCS SCOPE (in scope for rename commit): `AGENTS.md` (:32,:34),
`notes/` tree incl. `notes/docs/05-usage/01-commands.md` and the
operational runbook — update command names where they appear as `$ …`
references. Plan-doc historical mentions may stay (they are history).

### apps/runtime-market-data-collector (L2CommandSetter.java)

| old | new |
| --- | --- |
| `$ runtime-start` / `$ runtime-stop` | `$ rtm-start` / `$ rtm-stop` |
| `$ runtime-status` | `$ rtm-state` (NOT `-stats`: it's live state, and `rtm-stats` would collide with core's putIfAbsent) |
| `$ collection-start/stop/status` | `$ col-start` / `$ col-stop` / `$ col-state` |
| `$ force-catch-up` | `$ f-catch-up` |
| `$ reload-remote-config` | `$ rl-rem-cfg` |
| `$ remote-config-stats` | `$ rem-cfg-stats` |
| `$ apply-remote-config` | `$ app-rem-cfg` |
| `$ reload-remote-report` | `$ rl-rem-rpt` |
| `$ remote-report-stats` | `$ rem-rpt-stats` |
| `$ flush-remote-report` | `$ flsh-rem-rpt` |

Also normalize `L2HelpCommand`: `LxCommandInt`+`System.out.print` →
`LxNonInteractiveCommandInt`+`LogOutput.printCommandOutput`.
Files: setter, `commands/main/L2HelpCommand.java` (:21-37,:54-56), tests.

### apps/binance-data-collector (legacy, no `$` prefix, `Command_Int`, pins core 1.0-SNAPSHOT)

| old | new |
| --- | --- |
| `all-status` (replaceCommand) | `all-stats` — MECHANISM: legacy `Terminal.replaceCommand` is `Map.replace` = no-op if `all-stats` absent in pinned core 1.0. Implementer MUST first check what names core 1.0 registers (decompile/jar or repo history): if `all-stats` doesn't exist there, use `placeCommand("all-stats")` + `removeCommand("all-status")` instead; if it does, keep replaceCommand. |
| `load-remote-config` | `ld-rem-cfg` |
| `remote-config-status` | `rem-cfg-stats` |

CRITICAL: `AdditionalCoreStarter_Impl.java:32` calls
`Terminal.fetchCommand("load-remote-config")` programmatically — update to
`ld-rem-cfg` or it NPEs. Also `UpdatedHelpCommand` text. Repo tree is
DIRTY (`pom.xml`, `ProcessingController.java` modified) — commit ONLY the
command-rename files; do not touch or sweep the dirty files. Build may pin
an old core — if `clean verify` fails for unrelated reasons, report it;
string renames are safe regardless.

### sdks/core-test-layer (test repo — WILL BREAK)

`Command_SetterTest`/`L1CommandSetterTest` assert every old core command
name + hidden aliases. Update assertions to the new canonical set (this is
a required step, not optional — its `clean verify` fails otherwise).

### Out of scope (verified: no commands / non-`$` console / libraries)

runtime-feature-engine, network-controller, runtime-decision-engine,
runtime-exchanges-order-messenger, order-execution-clients-messenger-tlg,
hyperliquid-order-execution (unregistered AllMidsCommand stays),
console-controller (custom `>` console), quant-sdk, market-data-sdk,
custom-strategy-parser-01-sdk, hyperliquid-java-sdk,
silver-bullet-strategy-parser-sdk, docker-images.

## Core `<run>`→`current-run` extras (folded into step C1)

- `FileLoggingController`: `RUN_FOLDER_NAME = "current-run"`; collisions
  `current-run-2`, `current-run-3`…; archive names `yyyy.MM.dd-NN` / `!…`
  unchanged.
- `recoverInterruptedRuns` + `fetchUniquePath`/archive scan must ALSO
  recognize legacy `<run>`/`<run>-N` dirs (treat as interrupted → `!…`)
  so pre-upgrade runs don't orphan.
- Tests: `FileLoggingIntegrationTest` (9 refs), `TerminalTest:299`,
  `PerformanceMonitorTest:482`.
- Docs/expl/docker comment updates (list below).

## Docs / expl / docker updates

Core repo:
- `docs/1.5.0/terminal/README.md:79-110` — command table: new names +
  `env`, `env-var`, `env-edit`, `log-audit` rows.
- `docs/1.5.0/components/FileLogging.md` — 26× `<run>`→`current-run`.
- `docs/1.5.0/platform-support.md:75-93` — simplify Windows caveat.
- `docs/1.5.0/getting-started.md:236`, `README.md:77,134-135`,
  `CHANGELOG.md` (new entry incl. removed command names),
  `docs/1.5.0/usage/logging-and-diagnostics.md:33-38`,
  `docs/1.5.0/usage/configuration.md:62`,
  `docs/1.5.0/arguments/file-logging/FILE_LOGGING_BASE_DIRECTORY.md`,
  `FILE_LOGGING_ENABLED.md`.
- `docs/1.5.0/components/TerminalProgress.md` — new line grammar, 9-decimal
  percent, ETA field, name/desc max lengths (24/48), `~` marker, caption
  removal.
- `expl/environment/file-logging.env.example:45-52` — `current-run` rewrite,
  drop Windows note. `expl/README.md:124`.
- `docker/java-21/core-env/debugging.env.example:25-27` — comment.

Consumer repos: update their own docs/AGENTS.md/notes command references
(QRE enumerated above; others: grep `$ <old-name>` per repo during their step).

## docker-images repo (`own/other/docker-images`, own dev + push)

- `java-21/README.md:81-86` — name `current-run`.
- `java-21/core-env/debugging.env:25-27` — "`current-run` directory"
  (mirrors core's `docker/java-21/core-env/debugging.env.example`).

## Build / verify per repo

Pom layout is uniformly `<repo>/<module>/pom.xml` (e.g. `core/core/pom.xml`,
`market-data-collector/market-data-collector/pom.xml` — implementer MUST
locate the actual pom, do not assume). Command:
`mvn -B -ntp -f <repo>/<module>/pom.xml clean verify`.

Downstream SNAPSHOT chain: consumers pin `1.5.1-beta-01-SNAPSHOT` of
core/SDKs — after core changes run `mvn -B -ntp -f core/core/pom.xml clean install`
(skipTests ok for propagation? NO — install runs tests; use plain install),
then SDK `clean install`, then each app `clean verify`. Other SNAPSHOT deps
(market-data-sdk, quant-sdk, custom-strategy-parser-01-sdk) must already be
installed — if a consumer build fails on missing SNAPSHOT, `mvn install` that
sdk first. POISONED-SNAPSHOT ROLLBACK: if a core install breaks downstream,
rebuild+reinstall the last-good core commit (`git stash`/checkout) before
continuing; record in STATUS.

Order: core → infra-plane-integration-sdk → infra-plane →
market-data-collector / feature-engine / runtime-market-data-collector /
quant-research-engine (any order) → core-test-layer → binance-data-collector
(legacy; build best-effort) → docker-images.

## Commit split per repo (on `dev`, push at end — user authorized push)

Core commits (dependency order):
1. `<run>`→`current-run` + legacy-dir migration + tests.
2. AnsiText helpers + Output.formatTable.
3. Strict progress format impl.
4. Progress tests.
5. Environment override tracking.
6. env/env-var/env-edit/log-audit commands + audit engine.
7. Command renames + HelpCommand strict tables.
8. Docs/expl/docker-env + CHANGELOG.

Each consumer repo: (a) command renames + help text + hardcoded refs/tests,
(b) docs/notes command references — split only if both exist.
docker-images: single commit.

Push: `git push origin dev` per repo after its verify passes. NO merges.
Dirty-tree rule: `git status` first; stage ONLY files this initiative
touched (binance-data-collector and quant-research-engine have pre-existing
dirty files — never sweep them). Rejected push → fetch+rebase, retry once;
conflict → stop and report.

## Verification strategy

- Core: `mvn -B -ntp -f core/core/pom.xml clean verify` then `clean install`.
- SDK: `mvn -B -ntp -f infra-plane-integration-sdk/<module>/pom.xml clean install`.
- Each app: `clean verify` after upstream installs.
- core-test-layer: `clean verify`.
- Post-rename grep per repo for removed names → zero hits in src (docs/notes
  updated where in scope).
- Final report: `plan/strict-output-commands/FINAL-REPORT.md`.
