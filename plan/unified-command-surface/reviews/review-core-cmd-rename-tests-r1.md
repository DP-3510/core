# Review — core-cmd-rename-tests (round 1)

- Step: `core-cmd-rename-tests` (stage: tests)
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

1. `git diff` on test files (working tree, branch `dev`):
   - `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java` — two hunks only.
   - `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerTest.java` — one label change `$ edit-env` → `$ edit-env-var` at line ~170.
   - `git status --short` shows the only modified test files are these two; the three modified production files (`CommandSetter.java`, `HelpCommand.java`, `EditEnvironmentVariableCommand.java`) belong to the already-accepted `core-cmd-rename-impl` step, not this one.
2. `plan/unified-command-surface/sections/naming-spec.md` §3.1 (lines 93–128) — the contract under test.
3. `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java:24-75` — re-grepped registrations: 31 `placeCommand` calls = 20 canonical + 11 hidden aliases; `run-stats`/`src-stats` absent.
4. Reviewer-run verification: `cd core && mvn -q test` → exit 0. Surefire reports aggregate: **Tests run: 293, Failures: 0, Errors: 0, Skipped: 0** (40 report files). `TerminalTest.txt`: 10 tests, 0 failures.
5. `grep -rn 'run-stats\|src-stats' core/src/` → only the two `assertNull` lines in `TerminalTest.java:89-90` (negative assertions, correct).

## Contract coverage check (naming-spec §3.1)

- Canonical names asserted `assertNotNull`: 20/20 —
  - main (6): `help`, `clear`, `start`, `stop`, `interrupt`, `terminate`
  - status (8): `all-stats`, `main-stats`, `runtime-stats`, `debugging-stats`, `network-stats`, `vault-stats`, `clients-stats`, `secrets-stats`
  - management (6): `edit-env-var`, `rebuild-tools`, `rebuild-config`, `modules-stats`, `load-network-secrets`, `remove-secrets`
- New `testHiddenAliasesResolveAndRemovedNamesDoNot` asserts all 11 hidden aliases resolve: `stats`, `dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`, `clnt-stats`, `all-secrets-stats`, `edit-env`, `rebuild-conf`, `add-modules-stats`, `load-ntw-secrets` — exact match to §3.1 alias list.
- Removals asserted absent: `assertNull` on `$ run-stats` and `$ src-stats` — exact match to §3.1.
- `TerminalCommandControllerTest` now drives the canonical `$ edit-env-var` spelling.
- Every asserted name corresponds to a real registration in `CommandSetter.java`; no assertion references a name the spec does not define.

## Findings

None blocking. No findings.

## Non-blocking observations

- Tests assert presence/absence via `fetchCommand`, not alias→same-instance identity; acceptable coverage for the contract (instance sharing is an impl detail already covered by review of `core-cmd-rename-impl`).
- Implementer report's "50 tests" targeted-run claim was not independently reproduced, but the full-suite evidence (293 tests green) is stronger and was reproduced by the reviewer.

## Follow-up

No further review pass required. Step may proceed to `core-cmd-rename-docs`.
