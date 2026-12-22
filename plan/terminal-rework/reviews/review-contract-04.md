# Review — contract-04 (implementation, round 1)

- Step: contract-04 — Contract amendment bundle: `fetchCommandNames` + `docs.group` + `argSpec.sensitive`
- Stage: implementation | Review round: 1 | Date: 2026-12-22
- Reviewer verdict: **APPROVED**

## Evidence inspected (all produced by direct inspection this round)

- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCommandDocs.java` (full read)
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCommandArgSpec.java` (full read)
- `core/src/main/java/io/github/dp3510/core/interfaces/terminal/LxTerminalInt.java` (full read)
- `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandInt.java:44-53` (`fetchCommandDocs` default)
- Spec: `plan/terminal-rework/sections/command-contract.md` §1.4 (lines 177-230), §1.6 (line 295), §3 step contract-04 (lines 470-483)
- `plan/terminal-rework/STATUS.md` contract-04 implementer notes + deviation log
- Greps: `TerminalCommandDocs.of|empty`, `new TerminalCommandArgSpec`, `fetchCommandNames`, `fetchGroup|fetchSensitive` across `core/src`
- Reviewer-produced compile evidence:
  - `javac -nowarn -proc:none -cp core/target/classes -sourcepath core/src/main/java` on both DTO files → **EXIT 0**
  - `javac` on `terminal/available_commands/status/MainStatusCommand.java` (a `TerminalCommandDocs.of` caller) with `-sourcepath` → **EXIT 0**, proving the new 6-arg `of` signature is source-compatible with landed callers

## Acceptance criteria verification

1. **`TerminalCommandDocs.group` + `DEFAULT_GROUP`** — PASS.
   - `public static final String DEFAULT_GROUP = "Application"` (line 34) — exact spec value.
   - Constructor param order `group, shortDescription, longDescription, args, examples, notes` (lines 45-52) matches spec §1.4 field order exactly; `GROUP` stored first.
   - `empty(String)` signature UNCHANGED (line 67-68); passes `null` group → `fetchGroup()` resolves `null → DEFAULT_GROUP` (lines 116-118), so the getter **never returns null**. Existing `empty()` callers (`LxCommandInt.java:53`, `TerminalStatsCommand.java:61`) compile untouched.
   - `of(...)` gained `group` as first param (lines 92-99); javadoc documents `null → DEFAULT_GROUP`.
   - Class javadoc documents built-in group names `Main` / `Status` / `Modules & secrets management` per spec.

2. **`TerminalCommandArgSpec.sensitive`** — PASS.
   - Ctor param order `name, aliases, required, positional, sensitive, description, example` (lines 47-55) matches spec §1.4 exactly — `sensitive` sits after `positional`, before `description`.
   - `fetchSensitive()` present (line 78) with javadoc stating the masking obligation: approval rendering, `--change-args` echoes, `--help` examples, session-capture `maskedSegment` (lines 70-77) — exceeds the acceptance minimum (approval + help examples) by covering all four spec'd surfaces.
   - Class javadoc cites `env-edit`'s value arg as the motivating case per spec.

3. **`fetchCommandNames` single declaration** — PASS. Exactly one declaration at `LxTerminalInt.java:53` (landed in contract-02 per deviation log, orchestrator-adjudicated); contract-04 correctly did NOT re-add it. No duplicate anywhere in `core/src`.

4. **Caller compatibility** — PASS.
   - `empty()` 1-arg callers: `LxCommandInt.java:53`, `TerminalStatsCommand.java:61` — unaffected.
   - `of()` callers: all 14 sites under `terminal/available_commands/status/` (cmd-02/cmd-03 files) pass `"Status"` as the new first arg + 5 remaining = 6 args, matching the new signature. `MainStatusCommand.java` javac-verified clean.
   - `new TerminalCommandArgSpec` usages: **zero** in `core/src` (grep-verified) — the added ctor param breaks no existing caller.
   - Engine consumer already honors the flag: `TerminalCommandLineParserModule.java:657` calls `spec.fetchSensitive()` — the new getter is consumed as spec'd.

5. **Style conformance** — PASS. UPPER_SNAKE private finals, `// VARIABLES`/`// CONSTRUCTORS`/`// GETTERS`/`// TOOLS` section markers, immutable copy-on-construct lists exposed as unmodifiable views, `ProcessingResult.error` boundary handling in copy helpers, no lambdas/streams/`var`, javadoc on every public member. Consistent with sibling DTOs in the same package.

## Findings

**Blocking:** none.

**Non-blocking observations:**

- `TerminalStatsCommand` (config-01's file) uses `TerminalCommandDocs.empty(...)` → resolves to group `"Application"` though it is a status command. Already flagged by cmd-02's agent notes for cmd-05/orchestrator adjudication; `empty()` itself is spec-correct — not a contract-04 defect.
- `empty()`'s own javadoc does not explicitly mention that the group defaults to `"Application"`; the guarantee is documented on `fetchGroup()`/`of()`/class javadoc. Cosmetic only.
- `GROUP` field stores `null` internally and resolves at the getter — correct and immutable; alternatively could normalize in ctor, but current form keeps `empty()` honest and is thread-safe (final field, pure getter).

## Re-review requirement

None — no changes requested.
