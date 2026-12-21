# CORE-01 review — Freeze public API additions

- Step: CORE-01 (stage EXECUTE, review round 1 — fresh review after previous reviewer died with app crash)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java` and `LxTerminalProgressRendererResolverInt.java` (full diff read).
- Full current contents of both interface files.
- `git diff` on `LxTerminalProgressInt.java` — empty (unchanged).
- `git diff` on `TerminalProgressController.java` (+48 lines: stub implementations of the new interface methods, disclosed in `reports/CORE-01.md`).
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java` — untracked minimal stub class (empty constructor) so the resolver overload compiles; disclosed deviation.
- Implementer report: `plan/nested-progress-bars/reports/CORE-01.md`.
- Contract: `plan/nested-progress-bars/sections/core-nested-bars.md` §2 Public API design + CORE-01 step-table row.
- Command run by reviewer: `mvn -B -ntp -f core/pom.xml -q compile` → exit 0, BUILD SUCCESS (121 sources, javac 21). Evidence produced by this reviewer, not reused.

## Findings

No blocking findings.

### Acceptance criteria check

1. **Signatures match §2 exactly.** `startProgress(String progressName, String progressDescription, LxTerminalProgressInt parentProgress)` and `startStepProgress(String progressName, long totalSteps, String progressDescription, LxTerminalProgressInt parentProgress)` — param order name → totalSteps/description → parentProgress matches the approved section verbatim; `parentProgress == null` = innermost is documented in the contract comment (lines 31–32). `fetchActiveStates()` returns `List<TerminalProgressState>` with root→leaf ordering and empty-when-idle semantics documented (line 51–52). The resolver `default` overload `processing(TerminalProgressDisplayController)` delegates to `processing()` so external resolver implementations stay source-compatible — matches §2 lines 149–152.
2. **`LxTerminalProgressInt` unchanged; backward compat.** `git diff` on `LxTerminalProgressInt.java` is empty. All four existing starter signatures (`startProgress` 1/2-arg, `startStepProgress` 2/3-arg) are intact and unmodified; additions are purely additive.
3. **`fetchActiveStates()` contract.** Declared `List<TerminalProgressState>`; ordering/empty semantics documented in comment. Compile-level contract only — behavior lands in CORE-06 per plan.
4. **Style compliance.** Interface methods keep the file's existing `public` modifier convention; multi-line signatures use one-param-per-line with `) {`/`) ;` style; no Javadoc; `//` contract comments are javadoc-free as the step table requires; `import java.util.List` placed under the `// java` section. Default method body follows try-free simple delegation — appropriate for an interface default.
5. **Nothing else touched in the two interface files.** The diff contains only the additions listed above; no reordering or modification of existing members.
6. **Compile passes.** `mvn -B -ntp -f core/pom.xml -q compile` → BUILD SUCCESS, verified by this reviewer.

## Non-blocking observations

- `TerminalProgressDisplayController.java` is a new untracked stub (empty class) added by the CORE-01 implementer — a disclosed, necessary deviation since the resolver `default` overload signature references the type before CORE-05 creates the real class. CORE-05 must extend/replace it; its current javadoc-style `//` comment already notes this.
- `TerminalProgressController` stub implementations return `ProcessingResult.error(LogStatus.WARNING, "Nested terminal progress sessions are not supported yet.")` after arg validation — the step table explicitly sanctions this alternative ("land signatures + stubs returning ProcessingResult.error in same commit"). `fetchActiveStates()` returns a correct 0-or-1-element list for the current single-session model.
- Working tree also contains CORE-02 changes (`TerminalFooterBlock`, `TerminalInputStream`, tests) and other modified files — outside CORE-01 scope, owned by other steps; not a concern for this verdict.
- Anonymous `LxTerminalProgressRendererResolverInt` implementations in tests (`TerminalProgressControllerTest` lines 232/249, `RecordingTerminalProgressRendererResolver`) compile unchanged thanks to the `default` method — backward-compat goal confirmed by successful compile.

## Follow-up

No further review pass required for CORE-01. CORE-05/CORE-06 implementers must note: the resolver overload is a `default` — `TerminalProgressRendererResolver` should override it to actually wire the display controller; `TerminalProgressDisplayController` is a stub awaiting the composite implementation.
