# Step 4 review — docs sync + full suite

- Step: 4 (docs sync)
- Stage: review, round 1
- Date: 2026-12-19
- Verdict: **APPROVED**

## Evidence inspected

Docs diff (all under `docs/` + `CHANGELOG.md`, uncommitted working tree on `dev`):

- New var pages in BOTH trees: `docs/2.0.0/arguments/main/MAIN_MODULE_NEVER_TERMINATE_MODE.md`, `docs/2.0.0/arguments/modules/{README,CORE_DEFAULT_PRESET_FALLBACK}.md`, `docs/reference/configuration/variables/main/MAIN_MODULE_NEVER_TERMINATE_MODE.md`, `docs/reference/configuration/variables/modules/{README,CORE_DEFAULT_PRESET_FALLBACK}.md` — standard section format (Name/Type/Category/Required when/Default/Purpose/Example/Used by/Stored in/Related variables); evergreen tree pages carry `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19`; frozen `docs/2.0.0/` pages carry no footer per tree convention.
- Updated pages: both `MAIN_MODULE_FAILSAFE_MODE` pages (rewritten — no longer startup-only), both `MAIN_MODULE_IS_CUSTOM` pages, both arguments/variables index READMEs (new `MAIN_MODULE_NEVER_TERMINATE_MODE` row + new "Module build configuration" section), `variables/main/README.md`, `reference/configuration/README.md`, `docs/README.md`, `development/onboarding.md`, `testing/guarantees-registry.md`, both migration docs, component pages (`ShutdownControllerModule`, `ModuleBuilderControllerModule`, `CoreBootstrapModule` in both trees), new `TerminalKeepAliveModule` pages in both component trees + index rows, both terminal READMEs, `api/interfaces/modules.md`, `core/bootstrap-and-lifecycle.md`, `core/environment-and-module-builders.md`, `CHANGELOG.md`.
- Count consistency verified independently: `find docs/reference/configuration/variables -name '*.md' ! -name README.md` = 152 pages; same for `docs/2.0.0/arguments` = 152; diff of page-name lists vs HEAD shows exactly the two additions (`CORE_DEFAULT_PRESET_FALLBACK`, `MAIN_MODULE_NEVER_TERMINATE_MODE`). All "150"→"152" references updated (reference README ×2, variables README, docs README ×2, onboarding ×2, guarantees-registry, environment-and-module-builders).

## Spot-checks against actual code (all verified)

1. `CORE_DEFAULT_PRESET_FALLBACK` — `ModuleBuilderControllerModule.java:430` parses via `environment.parseBoolean("CORE_DEFAULT_PRESET_FALLBACK", false)` once per group call in `buildBasicModules`/`buildAdditionalModules` (lines 107, 129); threaded into `buildRegisteredModules` → `tryPlaceDefaultPreset` (lines 465, 485–509). WARNING texts match docs verbatim: `"The module [key] failed to build; fell back to the default preset."` (line 501) and `"...failed to build and its default preset is not available."` (line 497). No exclusions — fallback applies to every key in `BASIC_MODULE_KEYS` (9) + `ADDITIONAL_MODULE_KEYS` (3). Exactly 12 env builders override `buildDefaultPreset()` (grep-verified; each is `new XBuilder(EnvironmentModule.of(Map.of())).build()`, e.g. `MainModuleBuilder.java:75-82`); HTTP client builders have no override and inherit the interface default error (`LxBuildableInt.java:41`).
2. `MAIN_MODULE_NEVER_TERMINATE_MODE` — `ShutdownControllerModule.java:185` reads it first via `isShutdownModeFlagEnabled` (call-time `ModuleManager.getEnvironment().parseBoolean(name, false)`, null-guarded, lines 220–242); no `MainModule` field (grep of `modules/` + `MainModuleBuilder` confirms). Suppression returns WARNING naming flag+status (line 207), never claims latch, `SHUTDOWN_RESULT` stays null; `status == 0` claims immediately inside the lock (line 94–99); evaluation outside `SHUTDOWN_LOCK` after stored-result/in-progress checks (lines 85–133). Matches docs exactly.
3. `MAIN_MODULE_FAILSAFE_MODE` expanded semantics — gated on `ModuleManager.isKeepAliveTerminalEngaged() || !ModuleManager.isNormalTerminalSessionEstablished()` (line 192–193); markers are one-way volatile latches cleared only by `resetForTests()` (`ModuleManager.java:220-251`); `TerminalModule.start()` latches NORMAL only when `!isKeepAliveTerminalEngaged()` (line 299); `KEEP_ALIVE_TERMINAL_ENGAGED` marked before `start()` in `TerminalKeepAliveModule.java:71`. FAILSAFE pages in both trees describe all of this — no stale startup-only description remains (grep of all `FAILSAFE_MODE` mentions across `docs/` shows every hit updated or intentionally unchanged, e.g. `Modules.md` correctly lists only the `MainModule.FAILSAFE_MODE` field).
4. `TerminalKeepAliveModule` + `ensureNonDaemon()` — helper is single-flight under `KEEP_ALIVE_LOCK`, `stopAndWait(5000)` before in-place upgrade, treats `data=false` "already running" as failure (`TerminalKeepAliveModule.java:36-85`); `TerminalModule.ensureNonDaemon()` is synchronized, rejects a live thread, idempotent (`TerminalModule.java:363-378`); `daemonThread` is `volatile` (line 41). Component pages match, including the per-command worker-thread daemon caveat (accurate — `TerminalCommandControllerModule` is constructed with the daemon flag at `TerminalModule.java:65,74`).

## Commands run

- `bash tools/docs/check-docs.sh` → **green**: markdownlint 0 issues (576 files), check-links OK (0 violations), mermaid OK (22 blocks), freshness OK (0 warnings). Evidence produced by this reviewer.
- `find`/`diff`/`grep` page-count and content checks as described above — evidence produced by this reviewer.
- Implementer's full-suite evidence (`mvn test` → 1621 tests, 0 failures) reused, not re-run; step 4's acceptance is docs-vs-code accuracy, and the code itself was already verified green in steps 1–3 reviews.

## Findings

None blocking.

## Non-blocking observations

1. `docs/core/modules/ModuleBuilderControllerModule.md` — the new fallback paragraph's link *text* reads `../reference/configuration/variables/modules/CORE_DEFAULT_PRESET_FALLBACK.md` while the link *target* is the correct `../../reference/...`; cosmetic only, target resolves and check-links passes.
2. New `modules/` doc group is a deviation from the plan's "group TBD" but is well-reasoned (the var is consumed by `ModuleBuilderControllerModule`, not a single `*ModuleBuilder`; `main/` READMEs claim `MainModuleBuilder` ownership) and is documented in STATUS.md and the var page itself.
3. `docs/2.0.0/components/TerminalKeepAliveModule.md` and `docs/core/bootstrap/TerminalKeepAliveModule.md` are near-duplicates across the frozen and evergreen trees — consistent with the existing dual-tree convention for component pages.

## Re-review

Not required — no changes requested.
