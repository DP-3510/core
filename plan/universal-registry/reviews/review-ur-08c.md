# Review — ur-08c: progress-session store disposition (SESSIONS)

Verdict: **CHANGES-NEEDED**

Reviewer scope: `tools/progress/TerminalProgressControllerModule.java`
SESSIONS disposition, `plan/universal-registry/research/ur-08-disposition.md`,
spec `sections/01-architecture-plan.md` ur-08 (~257-290), stage1-inventory §1.6.

## What was verified

### 1. NOT-A-REGISTRY reasoning — technically CORRECT

- **Identity + depth lookups do not map to keyed/typed ops.**
  `fetchSessionByProgressUnsafe` (TerminalProgressControllerModule.java:454-463)
  is an object-identity scan over live sessions;
  `fetchInnermostSessionUnsafe` (:439-450) is a max-depth scan with
  latest-wins tie-break. `RegistryModule` offers `get(key)` /
  `get(key, type)` / `getEntries()` metadata snapshots — no value-identity
  lookup, and the innermost-session semantic would have to be re-implemented
  as a consumer-side scan over `getEntries()` payloads anyway.
- **Tombstone retention is real and decisive.** `RegistryModule.applyTypedRemove`
  (:1051-1068) and `applyKeyedRemove` (:1171-1183) replace the ACTIVE entry
  with a `RegistryEntryModule` in state `REMOVED` that copies
  `registryEntry.getEntry()` verbatim — the payload is retained. The code
  comment itself states tombstones "accumulate for the registry lifetime
  with no eviction yet"; the only purge is `clearForTests()` (:730), which is
  test-scoped. Session churn (one entry per completed progress bar, forever)
  would grow `ENTRIES` unboundedly — a genuine RAM leak, not a theoretical
  one. Honest assessment: a keyed store keyed by a reused slot could avoid
  tombstone *count* growth via `replace` on a REMOVED entry, but sessions are
  concurrent (multiple live sessions at once), so per-session unique keys are
  required and tombstones would accumulate per completed session. The
  tombstone argument stands on its own; combined with the other two it is
  decisive.
- **Single-lock critical section is real.** `startProgressInternal`
  (:346-377) holds `CONTROLLER_LOCK` across purge → parent resolution →
  `nextProgressId` increment → `TerminalProgressModule` construction →
  `controllerDisplay.registerSession` → `SESSIONS.add`. Read paths
  (`hasActiveProgress` :262, `fetchActiveState` :270, `fetchActiveStates`
  :285, `fetchLiveSessionCount` :298) each do purge + scan under the same
  monitor. Moving storage into a `RegistryModule` would nest `MUTATION_LOCK`
  inside `CONTROLLER_LOCK` (ABBA exposure vs. any path that locks in the
  other order) and cannot express purge+resolve+register+add atomically —
  `mutateUnlocked` batches registry ops but cannot include the display
  registration or the `SESSIONS`-equivalent read-modify-write. Every registry
  op also constructs a `ProcessingResult` (log emission) on what is the
  hottest path in the progress subsystem (per-step `fetchState`/render
  cadence). Claim (3) verified.

### 2. Comment-only diff — CONFIRMED

`git diff` on `TerminalProgressControllerModule.java`: exactly one hunk,
+10 lines, all comment. Whole `tools/progress/` diff: 46 insertions, 0
deletions, every changed line a `//` comment (verified by filtering
non-comment changed lines → 0). ki-14/ki-15 progress code untouched
behaviorally.

### 3. Tests — GREEN

`mvn -B -ntp -f core/pom.xml test -Dtest='TerminalProgressControllerModuleTest,TerminalProgressNestingTest'`
→ Tests run: 40, Failures: 0, Errors: 0. BUILD SUCCESS. (Subset per review
instructions; implementer claims 194 across the full progress suite —
plausible, not independently re-run.)

## Blocking issue — missing deliverable

**`plan/universal-registry/research/ur-08-disposition.md` contains NO
ur-08c section.** The file is 43 lines and ends with the ur-08b "Net result"
paragraph; only `## ur-08b` exists. The in-code comment at
TerminalProgressControllerModule.java:26-27 explicitly states the
disposition is "documented in
plan/universal-registry/research/ur-08-disposition.md" — that pointer is
currently dangling for ur-08c.

Consequences vs. the ur-08 acceptance criterion ("every inventory §1
mechanism → MIGRATED / ADAPTED / NOT-A-REGISTRY(reason)"):

- §1.6 `SESSIONS` — disposition exists only as an abbreviated in-code
  comment; no table row with mechanism/reason/lock-discipline note.
- §1.6 `TerminalProgressModule` `STATE_LOCK`/`RENDER_LOCK` + volatile
  `state`/`frontierCellFilled` — claimed "documented NOT-A-REGISTRY" but no
  code comment and no doc row found anywhere (grep for `ur-08` /
  `NOT-A-REGISTRY` across `tools/progress/` hits only the SESSIONS block).
- §1.6 `TerminalProgressState` and the renderer chain
  (`TerminalProgressRendererResolverModule`, Nested/PreTerminal/Interactive/
  Simple renderers, `TransientProgressFooterControllerModule`,
  `TerminalProgressDisplayControllerModule`) — same gap.
- §1.6 closing row "Registry of sessions = the controller's SESSIONS list
  (not a named-key registry)" — not dispositioned anywhere.

## Required changes (small, mechanical)

1. Append a `## ur-08c` section to `ur-08-disposition.md` in the same
   table format as ur-08b, covering ALL §1.6 mechanisms listed above with
   per-mechanism disposition + reason + lock-discipline note, and a "Net
   ur-08c result" paragraph. The file header already specifies the
   append-don't-edit-siblings convention, so sibling sections (ur-08a/08b)
   are unaffected — format is compatible.
2. Optionally mirror the STATE_LOCK/RENDER_LOCK/renderer-chain
   NOT-A-REGISTRY notes as comments at those structures (ur-08b set that
   precedent), or state in the doc section that code comments were deemed
   unnecessary — but the doc section itself is mandatory.

No code changes required: the SESSIONS disposition comment is accurate and
the technical reasoning is sound.
