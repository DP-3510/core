# Review — engine-01 (implementation, round 2 — focused re-review of B1)

- Step: engine-01 — TerminalCommandLineParserModule + TerminalMetaFlagControllerModule
- Stage: implementation → review round 2 (focused: B1 fix only)
- Date: 2026-12-22
- Reviewer: reviewer subagent (independent inspection + own javac/harness evidence)
- Prior verdict: round 1 CHANGES_REQUESTED (`reviews/review-engine-01.md`), one blocking finding B1.

## Verdict: APPROVED

B1 is fixed correctly and verified by reviewer-produced execution. No other
behavior changed; all round-1 verified criteria stand.

## Evidence inspected

- `prepareLogicalLine` (`TerminalCommandLineParserModule.java:850-867`), read in
  full: now
  `logicalLine.replaceAll("\\\\\\s+", " ").replaceAll("\\\\\\s*$", "")`
  — `\`+whitespace collapses to ONE space (token separator preserved), a
  `\`+whitespace run at end-of-line is stripped entirely. Class/method javadoc
  updated to document the joiner semantics. No other code in the method or
  file touched for logic (file grew 1137→1143 lines = comment + split regex).
- Scope check: `TerminalMetaFlagControllerModule.java` mtime 17:46 predates the
  fix (parser 17:57); `engine/metaflags/` untouched since 17:42 — fix is
  scoped to the one claimed area.
- Reviewer-produced evidence (fresh compile, not reused):
  - `javac -nowarn -proc:none -cp core/target/classes -d /tmp/eng01classes
    TerminalCommandLineParserModule.java` → exit 0 clean.
  - New harness `/tmp/Eng01Repro.java` (lenient no-terminal path; tokenization
    identical either way) run against fresh classes:
    - `ping &&\<newline>deploy` → **2 segments** `[FIRST:ping]
      [ON_SUCCESS:deploy]`, `maskedLine=[ping && deploy]` — B1 fixed, matches
      spec §2.2 literal example and round-1 required outcome exactly.
    - `ping && \<newline>deploy` and `ping \<newline>&& deploy` → 2 segments,
      same maskedLine.
    - `ping arg\<newline>more && deploy` → 2 segments; first segment tokens
      `arg`,`more` stay SEPARATE (joiner preserved the separator — no gluing).
    - `ping deploy\` and `ping deploy \` → 1 segment `ping deploy`, trailing
      `\` stripped.
    - `ping &&*\<newline>deploy` → 2 segments, `ALWAYS` gate, maskedLine
      `ping &&* deploy`.
    - `loa\<newline>d-data` → tokens `loa`,`d-data` (TWO tokens, not glued to
      `load-data`). Spec check (§2 rule 1-2): whitespace-split grammar has NO
      quoting/escaping; `\` is a joiner only before whitespace/EOL and the
      join collapses to one space. There is no spec mechanism for intra-token
      gluing — collapse-to-space is the only reading consistent with the
      §2.2 `&&\<newline>` example (gluing would recreate B1). Correct.
  - Round-1 harness `/tmp/Eng01Smoke.java` re-run against fresh parser:
    24/25 PASS — chains/gates/caps/`$`/meta flags/SHOW_HELP/masking/lenient
    all unchanged. The single FAIL ("backslash joiner") is a STALE /tmp harness
    expectation, not a regression: it asserts `parse("ping \\\n deploy
    --value z9")` yields commandName `deploy`, which is nonsensical — the
    correct parse is one segment `ping` with unexpected positional `deploy`
    (ping declares no args → REJECT "Unexpected argument [deploy]"), which is
    exactly what the fixed code produces. The joiner itself worked (single
    logical line). /tmp harnesses are not committed; engine-05 owns the real
    JUnit regression suite.
  - `/tmp/Eng01Smoke2.java` re-run: `ping &&\<newline> deploy` → 2 segments,
    maskedLine `[ping && deploy]`; `ping\` → 1 segment; lone-dash case fine.

## Findings

None blocking. B1 resolved.

## Non-blocking observations

1. `loa\<newline>d-data` yields two tokens (`loa`, `d-data`), not bash-style
   `load-data`. This is spec-consistent (no escape semantics exist; the
   joiner exists to preserve token separation, per the round-1 adjudicated
   fix options). Worth one line in loop-06 user docs so users don't expect
   bash line-continuation gluing inside a token.
2. The stale "backslash joiner" expectation in the throwaway /tmp smoke
   harness should not be copied into engine-05's suite; the correct
   assertion is "one logical line → arg validation applies normally".
3. Round-1 non-blocking observations 1-5 stand unchanged (no new issues
   introduced by the fix).

## Re-review

Not required — B1 was the only blocking finding; all other round-1 criteria
were already verified and the fix touched nothing else.
