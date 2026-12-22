# Review — contract-01 (implementation, round 1)

- Step: `contract-01` — Rework `LxCommandInt` and add invocation/docs DTOs
- Stage: implementation
- Review round: 1
- Date: 2026-12-22
- Reviewer: reviewer subagent (independent; implementer report not treated as proof)

## Verdict: APPROVED

All acceptance criteria are satisfied on inspection. The module intentionally
does not compile mid-rework (ruling R7); acceptance is inspection-based.

## Evidence inspected

Diff/artifacts inspected directly (not reused from implementer report):

- `git diff HEAD` on
  `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandInt.java`
  (rewritten, +128/-~40 net) and
  `interfaces/lifecycle/LxExecutableInt.java` (javadoc touch only).
- `git show HEAD:` of the two deleted interfaces
  (`LxInterruptibleCommandInt.java`, `LxNonInteractiveCommandInt.java`) —
  confirmed `D` in `git status`.
- All six new files under
  `core/src/main/java/io/github/dp3510/core/terminal/invocation/`:
  `ChainGate.java`, `TerminalCommandArgSpec.java`, `TerminalCommandChain.java`,
  `TerminalCommandDocs.java`, `TerminalCommandInvocation.java`,
  `TerminalCommandSegment.java` — read in full.
- `ProcessingResult.java` (`tools/debugging/`) — confirmed the constructor
  emits the log line, so the discarded `ProcessingResult.error(...)` calls in
  the DTO copy helpers / segment constructor ARE the documented log idiom,
  not swallowed errors.
- Repo convention checks: `grep @since` → `2.0.0-beta` is the dominant tag
  (159 files; pom is `2.0.0-beta-01-SNAPSHOT`); UPPER_SNAKE `private final`
  fields + `// VARIABLES`/`// CONSTRUCTORS` section comments + `fetch*`
  getters match e.g. `CoreOperationEvent.java`; explicit `public` on
  interface members matches `LxTerminalInt.java`; no lambdas/streams/`var`
  in new files (grep scan clean).
- `grep` for `LxNonInteractiveCommandInt|LxInterruptibleCommandInt` under
  `interfaces/`: only javadoc `{@link}` references remain in
  `LxCommandControllerInt.java` (contract-02's declared touch — non-blocking
  per assignment); `LxCommandInt.java` references are plain `{@code}` text —
  no compile dependency.

## Acceptance-criteria verification

1. **Signatures match spec §1.2 exactly** — `LxCommandInt.java`:
   - `ProcessingResult<Boolean> processing(TerminalCommandInvocation)` —
     abstract, correct.
   - `default ProcessingResult<Boolean> interrupt()` — default returns
     `ProcessingResult.success(LogStatus.INFO,
     "The command does not handle cooperative interruption.", true)` —
     byte-identical to spec pseudocode.
   - `default boolean fetchInteractiveInput()` returns `true` — ruling R5
     default preserved; javadoc documents the inverted-semantics migration
     trap for former `LxNonInteractiveCommandInt` implementers.
   - `default TerminalCommandDocs fetchCommandDocs()` →
     `TerminalCommandDocs.empty(getClass().getSimpleName())` — matches spec.
   - `execute()` bridge → `execute(TerminalCommandInvocation.EMPTY)`;
     `execute(invocation)` delegates to `processing`, maps throwable →
     `LogStatus.EXCEPTION` error result, plus a null-result guard (extra
     safety, harmless).
2. **DTOs match spec §1.4** — all six types present in
   `io.github.dp3510.core.terminal.invocation` (implementation-side package,
   per spec):
   - `TerminalCommandInvocation`: `invocationId`, `commandName`,
     `arguments` copied into unmodifiable `LinkedHashMap` (encounter order
     preserved), `approved`, `rawSegment`, `maskedSegment`; `EMPTY` constant
     with `invocationId="programmatic"`, empty name/segments, `approved=false`.
     Convenience 5-arg ctor defaults `maskedSegment=rawSegment`.
   - `TerminalCommandArgSpec`: name/aliases/required/positional/
     description/example; `sensitive` absent — **by design** (contract-04).
   - `TerminalCommandDocs`: short/long description, args, examples, notes;
     `empty(String)` + `of(...)` factories; `group` absent — **by design**
     (contract-04).
   - `ChainGate`: `FIRST`/`ON_SUCCESS`(`&&`)/`ALWAYS`(`&&*`) — matches §1.4.
   - `TerminalCommandSegment`: invocation + gate, null-degrades to
     `EMPTY`/`FIRST` with logged errors.
   - `TerminalCommandChain.maskedLine()`: re-renders full line — each
     non-first segment preceded by its own gate token (`" && "`,
     `" &&* "`, plain `" "` for a `FIRST` gate on non-first position,
     documented as tolerated parser-invariant violation). Verified
     `a && b &&* c` renders correctly; uses every segment's
     `fetchMaskedSegment()` — satisfies critic C2r2-2 (later-segment secret
     masking).
3. **Immutability/copy-on-construct** — all DTOs `final`, all collection
   fields defensively copied into `Collections.unmodifiable*` wrappers at
   construction; verified in every file.
4. **No dangling references in touched files** — no `instanceof` or imports
   of the deleted interfaces anywhere under `interfaces/`; remaining
   `{@link}` javadoc links in `LxCommandControllerInt.java` are contract-02
   scope (explicitly non-blocking). References in
   `terminal/available_commands/**`, `TerminalCommandControllerModule`,
   `TerminalProgressCommandAdapter` are owned by cmd-*/loop-*/engine-04b
   steps — expected mid-rework breakage per R7.
5. **DP-3510 style** — `ProcessingResult` boundaries respected (the
   discarded-result logging idiom is the documented pattern); no
   lambdas/streams/`var`; exceptions converted inside copy helpers;
   javadoc complete on all public members; `@since 2.0.0-beta` on new DTOs
   matches repo convention; `LxCommandInt`/`LxExecutableInt` keep their
   original `@since 1.5.0` (interface introduction version — consistent).
6. **Scope** — touches exactly the declared set: `LxCommandInt.java`, two
   deleted marker interfaces, six new DTO files, `LxExecutableInt.java`
   javadoc-only. Other dirty files in `git status`
   (`ProgressModule*`, `TerminalProgress*`, `plan/README.md`) belong to
   prog-01/02 agents — no scope creep in contract-01's domain.

## Findings

### Blocking

None.

### Non-blocking observations

1. `TerminalCommandInvocation`'s 5-arg convenience constructor silently
   defaults `maskedSegment = rawSegment`. If a future caller builds an
   invocation carrying sensitive arg values without supplying a masked
   variant, session capture could persist secrets. The parser/engine
   (engine-01) will always supply `maskedSegment`, so this is latent, not
   active. Consider a javadoc caution or making the convenience ctor
   package-private later — no change required for this step.
2. `TerminalCommandChain.maskedLine()` appends the gate token before
   checking `maskedSegment != null`; a null masked segment in a non-first
   position yields a trailing/leading dangling gate token. Parser always
   supplies non-null segments; tolerated edge case, documented behavior of
   null-tolerant DTOs.
3. `LxCommandControllerInt.java:15,32,50` still `{@link}`s the two deleted
   interfaces — will produce javadoc warnings until contract-02 rewrites
   the file (its declared scope). Confirmed non-blocking per assignment.
4. `fetchArguments()` returns `Map<String,String>` (field backed by
   `LinkedHashMap`) rather than the literal `LinkedHashMap` type in the
   §1.4 pseudocode — ordering contract preserved; signature-level
   difference is immaterial.

## Verification evidence produced by this reviewer

- Direct file reads of all 8 touched/new files (listed above).
- `git status` / `git diff HEAD` / `git show HEAD:` inspections.
- Grep scans: `@since` convention, lambda/stream/`var` absence,
  deleted-interface references under `interfaces/`.
- `ProcessingResult.java` read to confirm log-on-construct semantics.
- No build/test commands run — impossible mid-rework per ruling R7;
  consolidated `mvn` gate is engine-05/test-05.

## Recommended next action

Proceed to contract-02 (depends_on contract-01 satisfied). No re-review
required for contract-01; the non-blocking observations may be folded into
contract-02/engine-01 review scope if the orchestrator wishes.
