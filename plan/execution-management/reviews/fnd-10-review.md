# FND-10 review — module-orientation verification & docs sweep

- Step: FND-10 (docs stage), review round 1, 2026-12-15
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git status` / `git log`: HEAD `295d4cd`, branch `2.0.0-beta-01`, no commits by this step; worktree changes are the whole in-flight initiative (sibling turbulence acknowledged).
- Step spec: `plan/execution-management/sections/01-foundation-module-orientation.md` §FND-10 (goal/acceptance); STATUS.md FND-10 row + implementer notes.
- Artifacts: `docs/2.0.0/architecture/README.md` (rewritten), `docs/2.0.0/architecture/module-orientation.md` (new, untracked).
- Independent source audit: scripted sweep of all public top-level types under `core/src/main/java` (305 found), per-package interface census, implements/extends classification, exception-list cross-check.
- Spot-verified against source: `ModuleManagerModule.FIXED_ROOT_KEYS` (exactly the 4 documented keys, lines 25–34), `CoreBootstrapProgressModule.TOTAL_STEPS = 14` (line 17), `ModuleBuilderControllerModule` `BASIC_MODULE_KEYS`/`ADDITIONAL_MODULE_KEYS` (lines 52–64 — byte-identical to doc), `CoreStarterModule.processing` full body vs both boot-phase lists, `ModuleManager` facade (singular `addAdditionalModule`/`replaceAdditionalModule`/`removeAdditionalModule` only; plural write APIs gone), `LxAppStarterInt` (only self-reference repo-wide → zero implementors, flag TRUE), `ProcessingControllerModule` (implements `LxExecutableInt`, merely *holds* an `LxProcessingInt`), all 87 `Lx*Int`/`...Int` names cited in module-orientation.md resolve to real files, `EnvironmentModule` overlay API (`with`/`withAll`/`isOverridden`/`fetchOverriddenKeys`/`asMap`/typed parses), `LogOutputModule implements LxLoggerInt, LxLogSinkInt` + `getInstance`/`setSink`/`setFileSink`, `SecretManagerModule implements LxSecretStoreInt`, `ShutdownControllerModule implements LxStoppableInt` + `setShutdownHandler`, `TerminalModule implements LxTerminalInt,LxStartableInt,LxStoppableInt`, `TerminalCommandControllerModule implements LxCommandControllerInt`, `ExecutionModule` `EXECUTION_MODULE_*` fields, all `ModuleManager.get*` accessors cited.
- Verified the 15 documented `*Module` exceptions are exactly the set of `Module`-suffixed public classes with no role interface (3 composition root + 6 terminal I/O + 4 progress internals + 2 perf MXBean readers). Zero unclassified public types — the audit's substantive goal is met.
- `mvn clean verify` (948 tests) not re-run by reviewer: docs-only step, sibling EXE-18/LOG-07 in flight; implementer's green evidence accepted per turbulence note.

## Findings (blocking)

1. **Orientation-audit numbers do not match the audited tree** (`module-orientation.md` §Orientation audit):
   - Claims **303** public top-level types; independent count = **305**. (Drift from in-flight siblings is plausible for the total, but see the structural errors below which cannot be drift.)
   - Claims **12** engine-internal `...Int` in `execution/spi/`; actual = **11** (verified: 11 `*Int.java` files + `package-info.java`). The doc's own SPI table lists exactly those 11 names — internal contradiction. The 91-interface total is only reached via `MemoryAllocationProbeInt` (`modules/perf/`), a public interface outside `interfaces/` and `execution/spi/` that the breakdown does not account for (78 + 11 + `ShutdownHandler` + `MemoryAllocationProbeInt` = 91).
   - Claims **116** classes implementing ≥1 interface directly; actual = **118**.
   - Claims **10 classes conforming via `extends`: 5 data-strategy modules** via `AbstractDataStrategyModule`; actual top-level `extends` = **8 total**: 4 data-strategy modules (`CopyPerTask`, `ReloadPerTask`, `SharedMutable`, `SharedReadOnly`) + `ExecutionCancellationTokenModule` + 3 JDK `InputStream` wrappers (which are documented *exceptions*, not conforming). Role-conforming-via-extends = **5**, not 10; data strategies via extends = **4**, not 5 (`AbstractDataStrategyModule` itself implements `LxDataStrategyInt` directly and belongs to the direct-impl bucket).
   - Required fix: re-run/correct the audit counts at freeze time (or annotate sibling-drift), fix the spi breakdown (11 spi + `MemoryAllocationProbeInt`), and correct the extends/conforming figures so the section's arithmetic is internally consistent.

2. **`LxProcessingInt` / `Processing` catalog row lists a non-existent implementor** (`module-orientation.md` Lifecycle & composition table): "Typical implementors: starters, `ProcessingControllerModule`". Repo-wide grep shows **zero** classes implement `LxProcessingInt` or `Processing`; `ProcessingControllerModule` implements `LxExecutableInt` and only *holds* an `LxProcessingInt` field (ctor-injected). This is the same reserved-contract situation the implementer correctly documented for `LxAppStarterInt` — it should be documented consistently (e.g., "reserved/consumer-implemented contract; `ProcessingControllerModule` consumes it") rather than listing a module that does not implement it.

3. **command-naming reference is not a working link** (`module-orientation.md:113`): written as inline code `` `conventions/command-naming.md` `` — not a markdown link, and the path is wrong relative to `architecture/` (resolves to `docs/2.0.0/architecture/conventions/…`; correct is `../conventions/command-naming.md`). Step acceptance requires the NMT-01 doc to be "linked, not duplicated". Fix: convert to `[command-naming.md](../conventions/command-naming.md)` (duplication check itself passes — no R1–R10 rules copied).

## Non-blocking observations

- Package-layout line lists `tools/{…,audit,…}`; the audit package actually lives at `tools/debugging/audit` (no top-level `tools/audit`). Cosmetic; fix while touching the file.
- Phase-2 step 4 omits the `ModuleManager.getCustomHttpClient() == null` guard present in `CoreStarterModule.java:154`; harmless simplification, acceptable.
- Read-side facade names `existAdditionalModules`/`getAdditionalModules`/`getAdditionalModulesKeySet` retain plural forms; doc's "plural removed" claim refers to the write APIs, which is accurate.
- `LxAppStarterInt` zero-implementors flag verified TRUE and documenting it as a reserved contract is acceptable vs the plan (no plan requirement for an implementor); same treatment now needed for `LxProcessingInt`/`Processing` per finding 2.
- Everything else verified clean: FIXED_ROOT_KEYS = the exact 4 documented keys; TOTAL_STEPS = 14; BASIC/ADDITIONAL key lists and both boot-phase narratives match `CoreStarterModule.processing`/`ModuleBuilderControllerModule` line-for-line in substance; ModuleManager facade claims accurate; all cited interface/class names exist; no code changes attributable to this step; command-naming rules not duplicated.

## Recommended next action

Return to implementer for a focused docs fix: correct the audit-section counts/breakdown, fix the `LxProcessingInt`/`Processing` row, and make the command-naming reference a real relative link. No re-review of unaffected content needed; a short round-2 pass on the three findings suffices.
