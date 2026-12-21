# REN-08 gate review — rename-phase verification (HARD GATE)

- Step: REN-08 (stage: tests, review round 2 — re-verification after F-1 fix)
- Date: 2026-12-15
- Reviewer: reviewer-subagent (independent; no implementer report relied upon)
- Verdict: **APPROVED**

## Evidence inspected (all produced by this reviewer)

1. `git status` / `git log`: HEAD unchanged at `295d4cd` — no commits, as expected
   (publication is a later stage). 218 changed paths, all `M`/`RM`/`R`/`A`/`D`
   consistent with the cumulative REN-01..07 rename diff; untracked `orch/` is the
   builder mailbox, not repo content.
2. `mvn -B -ntp -f core/pom.xml clean verify` — **BUILD SUCCESS**,
   `Tests run: 594, Failures: 0, Errors: 0, Skipped: 0` (~21s). Jar built:
   `core/target/core-2.0.0-beta-01-SNAPSHOT.jar`.
3. `core/pom.xml:10` = `2.0.0-beta-01-SNAPSHOT`; `docs/` contains only `2.0.0/`
   (`find docs -maxdepth 1 -type d` → `docs`, `docs/2.0.0`).
4. Full-tree greps over `core/src`, `core/src/test`, `docker/`, `expl/`, `docs/`,
   `.github/`, root `*.md` (excluding `.git`, `target`, `plan/`, `orch/`):
   - `configs`/`configurations`/`configurations_secrets_managment` package dirs and
     path segments: **zero** outside `plan/` evidence snapshots.
   - `Configurations` / `CONFIGURATIONS` identifiers: **zero** in `core/src`
     (main+test), `docker/`, `expl/`, `docs/2.0.0/`, `.github/`, `README.md`,
     `RELEASING.md`. Only residual: `STYLE_GUIDE.md` (see F-1).
   - `rb-config`, `BuildConfigurationsModules`, `buildBasicConfigModules`,
     `buildAdditionalConfigModules`, `buildLxConfigurationModules`,
     `get/setXConfigurations`, `XConfigurationsBuilder`: **zero** outside
     `CHANGELOG.md` history.
   - Bare old env literals (`INFO_OUT_PUT`, `MESSAGE_OUT_PUT`, …,
     `TOGGLE_TIME_HOURS`, `CORE_AUTO_START`, `IS_APP_ACTIVE`,
     `PERF_STATS_LOG_*`, bare `APP_PORT`/`APP_NAME`/`APP_VERSION`): **zero**
     env-literal hits. All remaining substring hits are (a) `FILE_LOGGING_*_OUT_PUT`
     vars unchanged per OQ-R5 MINIMAL, (b) POJO **field** names
     (`MainModule.CORE_AUTO_START`, `NetworkModule.APP_PORT`,
     `DebuggingModule.*_OUT_PUT`, `PerformanceModule.PERF_STATS_LOG_*`) which §2
     explicitly keeps, (c) `APP_VERSION` status labels (not an env var —
     `docs/2.0.0/arguments/README.md:11` confirms), (d) `since 1.5.0` /
     `since 1.5.1-beta` provenance tags.
   - New env literals confirmed in code: `MAIN_MODULE_CORE_AUTO_START`,
     `MAIN_MODULE_IS_APP_ACTIVE`, `MAIN_MODULE_APP_PORT`, `MAIN_MODULE_APP_NAME`,
     `DEBUGGING_MODULE_*`, `PERFORMANCE_MODULE_STATS_LOG_*` parsed in
     `builders/env/modules/*Builder.java` and shown in `*StatusCommand` rows.
   - `docs/1.5.0` references: only `CHANGELOG.md:131` (history) and
     `docs/2.0.0/README.md:17` ("renamed from the former `docs/1.5.0` tree" —
     intentional provenance note). `1.5.x` literals: `CHANGELOG.md` history,
     `since 1.5.x` doc tags, `expl/consumer-maven/pom.xml:27`
     (`1.5.1-beta-01-SNAPSHOT` core dep — explicitly FND-11 scope, not REN).
   - `docs/2.0.0/arguments/` pages renamed to new var names
     (`MAIN_MODULE_*`, `DEBUGGING_MODULE_*`, `PERFORMANCE_MODULE_*`; unchanged
     domain-prefixed vars keep pages).
   - `SslSetter.java` `@Configuration` = Spring annotation, third-party API —
     legitimate.
   - Spot-checked diffs (`CoreStarter`, `ModuleManager`, status commands, env
     examples): rename-only, no logic drift; 199 files, +1564/−1590.

## Findings (blocking)

### F-1 — `STYLE_GUIDE.md` still prescribes the banned `Configurations` terminology
`STYLE_GUIDE.md` was not touched by REN-01..07 and still teaches the old
convention:

- line 31: example result var `configurationsResult`;
- lines 42–46: example snippet `ProcessingResult<ExampleConfigurations>`,
  `buildConfigurations()`, `"failed to build configurations."`;
- line 171: `Configurations` listed as an approved class role suffix.

This contradicts the binding §2a naming decision ("MUST NOT be named
`*Configurations`") and the VERY DEEP rename mandate. It is not history or a
third-party name — it is current normative guidance that FND-* implementers
will read when creating new classes. Required fix (tiny): rename the example to
`ExampleModule`/`buildModule`/`moduleResult`, drop `Configurations` from the
suffix list (replace with `Module`), reword the sample error message. Re-run
`mvn -B -ntp -f core/pom.xml clean verify` after the edit (docs-only, but the
gate re-runs it anyway).

## Residual classification summary

| Residual | Location | Class |
|---|---|---|
| `ExampleConfigurations`, `buildConfigurations`, `configurationsResult`, `Configurations` suffix | `STYLE_GUIDE.md:31,42-46,171` | **VIOLATION (F-1)** |
| `PerformanceConfigurations`, `PERF_STATS_LOG_*`, `INFO_OUT_PUT`, `rb-config`, `buildBasicConfigModules`, `docs/1.5.0` | `CHANGELOG.md` | legitimate — release history |
| `configs`/`configurations`/`configurations_secrets_managment` trees, old identifiers | `plan/**/step-evidence`, `plan/**/research` | legitimate — other initiatives' artifacts |
| `1.5.1-beta-01-SNAPSHOT` core dep | `expl/consumer-maven/pom.xml:27` | legitimate — FND-11 owns this module |
| `since 1.5.0` / `since 1.5.1-beta` tags | `docs/2.0.0/**` | legitimate — provenance |
| `FILE_LOGGING_*_OUT_PUT`, `MAIN_MODULE_*` env names containing old substrings | `docker/`, `expl/environment/`, `docs/2.0.0/` | legitimate — unchanged per OQ-R5 / new names |
| POJO field names `CORE_AUTO_START`, `APP_PORT`, `*_OUT_PUT`, `PERF_STATS_LOG_*` | `core/src/main/java/.../modules/*`, status commands, `Modules.md` | legitimate — §2 keeps field names |
| `@Configuration` (Spring), `core-version.properties` | `SslSetter.java` | legitimate — third-party API / allowlisted |
| `docs/1.5.0` mention | `docs/2.0.0/README.md:17` | legitimate — intentional provenance |

## Round 2 — F-1 fix verification (2026-12-15)

- `git diff STYLE_GUIDE.md`: exactly the F-1 fix — `configurationsResult`→
  `modulesResult`, `ExampleConfigurations`→`ExampleModule`,
  `buildConfigurations()`→`buildModules()`, `"build configurations."`→
  `"build modules."`, `configurations` local→`module`, and the §7 suffix list
  `Configurations`→`Module`. No other hunks.
- Own grep `grep -niE "configuration|configs" STYLE_GUIDE.md` → only two generic
  lowercase prose hits (line 5 "configuration.", line 176 "configuration
  fields") — legitimate.
- Repo-wide re-grep `Configurations`/`CONFIGURATIONS` (excluding `.git`,
  `target`, `plan/`, `orch/`, `CHANGELOG.md`) → **empty**.
- Porcelain delta vs round-1 audit: only `STYLE_GUIDE.md` (fix) plus this
  review file and the STATUS.md row update; no other source drift. HEAD still
  `295d4cd`, no commits.
- Re-ran `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**,
  `Tests run: 594, Failures: 0, Errors: 0, Skipped: 0` (~22s).

F-1 resolved. No remaining findings.

## Re-review requirement

Satisfied — round 2 complete, verdict APPROVED. REN-08 hard gate PASSED; all
FND-* steps may proceed.
