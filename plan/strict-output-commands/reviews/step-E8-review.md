# Step E8 review — binance-data-collector command renames (legacy)

- Step: E8 (impl stage), ecosystem repo `apps/binance-data-collector` (pins core 1.0-SNAPSHOT, no `$` prefix, `Command_Int`).
- Review round: r1. Date: 2026-12-15.
- Verdict: **APPROVED**

## Evidence inspected

Spec: `sections/ecosystem-and-publication.md` ~:137-151 — `all-status`→`all-stats` (mechanism must be verified against pinned core), `load-remote-config`→`ld-rem-cfg`, `remote-config-status`→`rem-cfg-stats`; `fetchCommand` call site must be updated; dirty `pom.xml`/`ProcessingController.java` must not be touched by the rename commit.

1. `git status` / `git diff` in `/home/main/Projects/Repositories/own/apps/binance-data-collector`:
   - `AdditionalCommands_Setter.java`: `replaceCommand("all-status", …)` replaced by `placeCommand("all-stats", new UpdatedAllStatus_Command())` + `removeCommand("all-status")`; `placeCommand("ld-rem-cfg", …)`; `placeCommand("rem-cfg-stats", …)`. Correct.
   - `AdditionalCoreStarter_Impl.java:32`: `Terminal.fetchCommand("load-remote-config")` → `fetchCommand("ld-rem-cfg")`. Correct — fetchCommand returns null for unknown names (verified bytecode below), so the old name would NPE.
   - `UpdatedHelpCommand.java:19,22`: help rows updated to `[$ rem-cfg-stats]` / `[$ ld-rem-cfg]`, descriptions unchanged.
   - Dirty files `pom.xml` and `ProcessingController.java` carry pre-existing modifications NOT part of this change (pom restructure, import removals) — the implementer did not sweep them into the rename edits; they remain dirty for the E10 commit step to handle selectively.

2. Independent javap verification of the implementer's claim (reviewer-produced evidence):
   - Extracted `BOOT-INF/lib/core-1.0-SNAPSHOT.jar` from the repo's own fat jar `binance-data-collector/target/binance-data-collector-1.0-SNAPSHOT.jar` (dated 2026-06-23, built against the pinned core).
   - `javap -p core/terminal/Terminal.class`: built-in command table contains `ldc "all-status"` (#64); **no** `all-stats` string anywhere; `all-secrets-status`, `src-status`, etc. listed. Confirms core 1.0 registers `all-status`, not `all-stats` → `replaceCommand("all-stats")` would be a no-op; place+remove mechanism is REQUIRED and correct.
   - `removeCommand(String)`, `placeCommand(String, Command_Int)`, `replaceCommand`, `fetchCommand` all exist as static methods in core 1.0 `Terminal`. `removeCommand` bytecode: null/empty guard, `containsKey` check, then `LinkedHashMap.remove` — safe no-op if absent.
   - `fetchCommand` bytecode returns `aconst_null` when key absent → updating the call site was mandatory; done correctly.

3. Ordering: `AdditionalCoreStarter_Impl.tryToStart()` calls `Terminal.setBuildInCommands()` (line 21) BEFORE `setAdditionalCommands()` (line 24), so `all-status` exists when `removeCommand("all-status")` runs and `all-stats` placement is not clobbered. Ordering is correct.

4. Stale-name sweep: `grep -rn "load-remote-config|remote-config-status|all-status"` across the repo (excluding target/) — only hits are the intentional `removeCommand("all-status")` call and an explanatory comment in `AdditionalCommands_Setter.java:15`. No stale references. `grep` for new names confirms consistent usage in setter, starter, and help text.

5. Class/type check: `UpdatedAllStatus_Command`, `ReloadRemoteConfigurations`, `RemoteConfigurationsStatus_Command` all implement `Command_Int` — signatures match `placeCommand(String, Command_Int)`.

6. Build claim plausibility: implementer reported `javac` COMPILED_OK (maven `clean verify` impossible — core 1.0-SNAPSHOT absent from `~/.m2`, confirmed by `find ~/.m2 -name "core-1.0*.jar"` → empty). Plausible: all invoked APIs verified present in the extracted core 1.0 jar with matching signatures; the rename is string-literal-only plus one existing-method swap. No new imports needed.

## Findings

None blocking.

## Non-blocking observations

- `UpdatedHelpCommand` rows use `[$ name]` bracket style while the repo is described as "no `$` prefix" — this matches the PRE-EXISTING style (old rows were also `[$ remote-config-status]`); not introduced by this step, and core's built-in help uses the same convention. Left as-is correctly.
- `pom.xml`/`ProcessingController.java` remain dirty — expected; spec assigns them to the E10 selective-commit step.
- Help text still lists only the two app-specific commands; `all-stats` is a core built-in replacement and not listed — consistent with prior behavior (old `all-status` was also not listed).

## Follow-up

No further review pass required. E10 must stage ONLY the three rename files (plus any other step's approved files per its own plan) — the dirty pom/ProcessingController hunks are unrelated user work.
