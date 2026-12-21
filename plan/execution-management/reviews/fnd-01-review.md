# FND-01 review — Role-interface catalog skeleton (round 1)

- Step: FND-01 (implementation)
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` on branch `2.0.0-beta-01` (HEAD `295d4cd`, no commits).
- All 17 new files under `core/src/main/java/io/github/dp3510/core/interfaces/` (untracked `??`):
  `LxBuildableInt`, `LxConfigurableInt`, `LxEnvironmentInt`, `LxExecutableInt`,
  `LxInitializableInt`, `LxLogSinkInt`, `LxLoggerInt`, `LxMetricsRowProviderInt`,
  `LxModuleRegistryInt`, `LxNetworkClientInt`, `LxProcessingInt`,
  `LxProgressControllerInt`, `LxProgressSessionInt`, `LxSecretStoreInt`,
  `LxStartableInt`, `LxStoppableInt`, `LxTerminalInt`.
- `docs/2.0.0/architecture/module-orientation.md` (new, 94 lines).
- `plan/execution-management/sections/01-foundation-module-orientation.md` §1.1–1.4 + FND-01 block.
- `plan/execution-management/STATUS.md` FND-01 row + deviation/evidence logs.
- Reviewer-run build: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**,
  Tests run: 594, Failures: 0, Errors: 0, Skipped: 0 (~21.5s); jar
  `core-2.0.0-beta-01-SNAPSHOT.jar` built; jacoco analyzed 152 classes.
- Greps: `implements Lx*` over `core/src/main` shows only pre-existing interface
  implementations; zero references to any of the 17 new interfaces outside
  `interfaces/` itself (additive-only confirmed).

## Findings

### Blocking

None.

### Verified against acceptance criteria

1. **Catalog completeness** — The §1.1 taxonomy defines 21 role rows; 4
   (`LxCommandInt`, `LxNonInteractiveCommandInt`, `LxInterruptibleCommandInt`,
   `LxCommandControllerInt`) already existed as tracked files and are correctly
   left for redesign in their owning FND steps. The remaining 17 new contracts
   are all present with exact `Lx...Int` names in
   `io.github.dp3510.core.interfaces`. No missing, extra, or renamed interfaces.
   Matches the FND-01 outputs list (+ catalog additions).
2. **Style/conventions** — All interfaces follow the established interface-file
   shape: `package` + `// java`/`// mvn`/`// own` import sections, `public`
   modifiers on members, one-param-per-line signatures. `ProcessingResult<T>`
   payloads used where the catalog specifies them (`execute`, `initialize`,
   `start`, `stop`, `build`, registry `requireModule`, progress/session ops,
   secret store ops, network `trySend`). `LxProgressSessionInt` mirrors the
   existing `LxTerminalProgressInt` method set — good consistency. Generics sane:
   `LxBuildableInt<T>`, generic `<T>` registry methods, `BodyHandler<T>` on
   `LxNetworkClientInt`.
3. **Additive-only** — No production class implements the new interfaces yet
   (correct: implementations land in FND-02b..FND-10). Existing tracked
   interfaces untouched by this step.
4. **Docs** — `module-orientation.md` covers the required content: full
   role→implementor mapping table (incl. existing interfaces and the
   `LxTerminalProgress*Int` family), the binding `XModule`-vs-service-`Module`
   naming rule with the `*Command` exception, the fixed-vs-replaceable boundary
   table, and the `ModuleManagerModule` self-hosting/registry evolution.
   Content faithfully mirrors §1.1–1.4.
5. **Build** — Reviewer independently ran `clean verify`: green, 594 tests.
6. **Parallel-step isolation** — FND-02a's `main/`→`core/` package move is
   disjoint: it did not touch `interfaces/` or the new docs file; FND-01 added
   only untracked files + the docs page. No interference either direction.
   (The one tracked modification inside `interfaces/` —
   `LxModuleBuilderControllerInt.buildLxConfigurationModules`→`buildLxModules` —
   is a REN-02-era rename leftover, not attributable to FND-01 or FND-02a.)

### Non-blocking observations

- `LxBuildableInt.build()` is no-arg while §1.1 sketches `build(...)`. The
  section explicitly states the catalog is "contract vocabulary, not a frozen
  API" and signatures are finalized per-package in later steps; no-arg is a
  reasonable skeleton default. Acceptable.
- `LxLogSinkInt.print(...)` returns `void` (with a `default` 3-arg overload
  delegating to it). Justified: a sink is fire-and-forget output; the richer
  `LxLoggerInt` facade carries the status-aware contract. Acceptable.
- `LxConfigurableInt` is an empty marker interface — exactly what §1.1 specifies
  ("marker/role for module-owned configuration access"). Correct.
- `module-orientation.md:60` references `conventions/command-naming.md`, which
  does not exist yet (owned by pending NMT-01). Forward reference; acceptable
  since the doc itself notes the exception is recorded there, but DOC-*/NMT-01
  should ensure the link resolves by publication.
- STATUS.md has no FND-01 implementer deviation/evidence-log entries (only the
  step row). The claimed `mvn clean verify` green was independently reproduced
  by this review, so evidence is sound; the missing log lines are a process
  nit for the orchestrator, not a step defect.

## Recommendation

Approve FND-01. No re-review required. FND-02b (depends on FND-01 + FND-02a) is
unblocked pending its own review of FND-02a.
