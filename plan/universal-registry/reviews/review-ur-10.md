# Review — ur-10 (log event model + interception SPI)

**Verdict: CHANGES-NEEDED** — the code deliverables are correct, additive,
and well-designed; the single required fix is factual: the "canonical"
channel inventory (§2) is already stale — it misses at least one real
`System.*` file and its totals no longer match the tree, which breaks the
artifact's stated purpose (ur-12 dispositions "every" site from this
table).

## Scope reviewed

- New: `tools/debugging/LogEvent.java`, `interfaces/logging/LxLogEventGeneratorInt.java`,
  `LxLogInterceptorInt.java`, `LxLogProcessorInt.java`, `LxLogRouterInt.java`,
  tests `LogEventTest.java` + `LogEventPipelineContractsTest.java`,
  `plan/universal-registry/research/log-channel-inventory.md`
- Modified (Javadoc-only, verified via `git diff`): `LxLoggerInt`,
  `LxLogSinkInt`, `LxLogAuditTargetResolverInt`, `LxLogAuditVisitorInt`,
  `LxLogFileReaderInt`, `LxLogLineParserInt` — comment additions only, no
  signature or behavior changes.
- Cross-checked: `ProcessingResult.java` (defaults parity :96-112),
  `LogOutputModule.java` (OUTPUT_LOCK :33, stream-failure bypass comment
  :15-23), spec `01-architecture-plan.md` ur-10/ur-11/ur-12 (~:315-400),
  `stage1-inventory.md` §2, `STATUS.md`.
- `mvn -B -ntp -f core/pom.xml test -Dtest='LogEventTest,LogEventPipelineContractsTest'`
  — re-run by reviewer: **6 tests, 0 failures**, BUILD SUCCESS.

## Verified correct

1. **LogEvent immutability/typing.** All 8 fields `final`; `ZonedDateTime`
   and `String` are immutable; `data` is stored as a reference exactly as
   documented ("payload REFERENCE, not a rendered string") and exactly as
   `ProcessingResult` stores `data` — no defensive copy needed or expected.
   Generic `<T>` is sound; wildcard `LogEvent<?>` at stage boundaries is the
   right erasure point. Defaults match `ProcessingResult` semantics:
   `message null → "-"` (:112 vs ProcessingResult :109), `createdAt null →
   now()`, `logStatus null → INFO on success / ERROR otherwise` (:110 vs
   ProcessingResult :101). Minor, acceptable divergence: LogEvent uses
   `Boolean.TRUE.equals(success)` (null success → ERROR) where
   ProcessingResult unboxes (`success ?`) and would NPE — LogEvent is
   strictly safer; "parity" claim holds for all non-null inputs.
2. **Stage separation is clean and non-overlapping.** Generator:
   raw→`ProcessingResult<LogEvent<T>>`, formatting and sink writes
   explicitly forbidden. Interceptor: observe/replace, **error = DROP**,
   no-recursive-emission rule documented (deadlock rationale cites the
   stream-failure reporter correctly). Processor: policy/gating
   (`*_OUT_PUT`/`FILE_LOGGING_*`), **error = SUPPRESS**, formatting
   explicitly forbidden. Router: owns formatting, error-stream derivation
   from `LogStatus`, `OUTPUT_LOCK` serialization, sink failures via
   `printStreamFailure` reporter. Drop-vs-suppress live at different
   pipeline stages — coherent, no double-suppression ambiguity. Javadoc on
   all four interfaces is accurate and complete (D29 satisfied).
3. **Package placement.** Decision recorded in the ur-10 block of
   `01-architecture-plan.md` (~:341): existing `interfaces/logging/` per
   D-UR-5 precedent. Reasonable — D-UR-5 concerned the *registry*
   subpackage; logging contracts already live here, so a new subpackage
   would fragment the family. `LogEvent` in `tools/debugging/` mirrors the
   `audit/LogEntry` precedent.
4. **Additive only.** ur-10 rewires nothing: `LogOutputModule` and
   `ProcessingResult` diffs in the worktree are Javadoc/pointer comments
   from earlier steps (ur-09 concurrency pointer, ProcessingResult class
   doc), not pipeline changes. No `ProcessingResult`-in-lock violations
   introduced — the new code performs no I/O and takes no locks.
5. **FORBIDDEN verdicts verified against code.** `FileLoggingControllerModule`
   is a lifecycle controller (`ACTIVE_CONTROLLER`, `LIFECYCLE_LOCK`,
   shutdown hook) — not an event channel; FORBIDDEN correct.
   `printStreamFailure` bypass is a documented deadlock-avoidance design
   (`LogOutputModule.java:15-23` lock-order comment, dedicated daemon
   reporter thread, ThreadLocal reentrancy guard) — intercepting it would
   reintroduce the cycle; FORBIDDEN correct. External frameworks: zero
   slf4j/jul/log4j imports confirmed.
6. **Tests non-vacuous.** `LogEventTest` asserts field carriage
   (`assertSame` on payload/timestamp), all three default derivations, and
   status-derivation both explicit and derived. Contract test asserts the
   four stages are pairwise-unrelated interfaces and not sink supertypes —
   guards the no-god-interface acceptance criterion.

## Required fix

### F1 — `log-channel-inventory.md` §2 table is stale: misses
`RuntimeDegradedModeModule` and undercounts totals

The doc declares itself "the authoritative channel catalog" and ur-12's
acceptance is "every one of the 41 sites has a recorded disposition" — but
the current tree does not match the table:

- Re-running the stage1 grep (`System\.out\.|System\.err`) over
  `core/src/main/java` today yields **43 occurrences across 14 files**
  (excluding the new Javadoc mention in `LxLogRouterInt`), not 41/13.
- **`tools/debugging/RuntimeDegradedModeModule.java` is absent from the
  table entirely.** It has a real emission site at `:75`
  (`System.err.println(EMERGENCY_OUT_OF_MEMORY_LINE)` — the emergency OOM
  fallback that must allocate nothing; plus a comment match at `:18`).
  This site needs an explicit verdict — almost certainly
  STREAM-LEVEL-ONLY/FORBIDDEN-adjacent (emergency path deliberately
  bypasses everything), but it must be recorded or ur-12 will either miss
  it or have to re-audit.
- Borderline: `TerminalProgressRendererResolverModule.java:59` passes
  `System.out` as a constructor arg (no member call, so the stage1 grep
  pattern misses it). It is a stream hand-off, arguably STREAM-LEVEL-ONLY —
  worth a row or an explicit note that bare `System.out`/`System.err`
  references (not just `.*` calls) are in scope for ur-12.

Fix: update §2 header count, add the missing row(s), and state the grep
pattern used so ur-12 can reproduce the enumeration exactly.

## Non-blocking observations for ur-11 (no contract change required now)

- `LogEvent` carries no `outputSuppressed`/quiet flag. ur-11 can keep the
  `*WithoutOutput` check in `ProcessingResult` before generation (quiet
  results never enter the pipeline) — simplest path; just don't assume the
  event alone expresses suppression.
- `LxLogInterceptorInt` exposes `getInterceptorId` but no ordering key;
  "ordered chain" semantics will need a defined order source (registration
  order or an external comparator) when ur-11 wires the chain.
- `LxLogRouterInt.route(LogEvent)` has no route-key parameter and `LogEvent`
  has no route-hint field — fine for the console+file default fan-out, but
  if ur-11 needs per-event route targeting (e.g. task-log sessions), either
  router-internal policy (ThreadLocal task context) or a contract tweak
  will be required. Watch item, not a defect — spec leaves route selection
  to the implementation.
- `LxLogRouterInt.registerRoute` Javadoc says the table "MAY be
  registry-backed" per the ur-02 depends_on note — consistent with ur-05
  sequencing in ur-11's depends_on.

## Style

D29 Javadoc present on all public contracts and the model; import-section
comments, `ProcessingResult`-wrapped signatures, kebab-case id convention,
`@since 2.0.0-beta` — all consistent with DP-3510 conventions. Interfaces
use `public` modifiers on methods matching the existing
`interfaces/logging/` house style.
