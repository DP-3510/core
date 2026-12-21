# Review — CORE-03 ConsoleController block APIs

- Step: CORE-03 (stage EXECUTE, review round 1)
- Date: 2026-12-14
- Verdict: **APPROVED**

## Evidence inspected

- Diff of `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java` (uncommitted) — full file re-read (1154 lines).
- New test `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterBlockTest.java` (8 tests, read in full).
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterBlock.java` (CORE-02 artifact, read for contract).
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java` diff + `appendProgressRowsUnsafe`/`appendRedrawSequenceUnsafe`/`eraseFooterUnsafe`/`markFooterRowsErasedUnsafe` (CORE-02 artifact the block APIs drive).
- `TerminalFooterLineValidator` (validateStructure rejects null coloredText; validateWidth checks allocated width vs terminal width).
- Callers: `InteractiveTerminalProgressRenderer` still uses `renderFooterLine`/`commitFooterLine`/`releaseFooterLease` — delegation keeps them source- and behavior-compatible.
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml -q test -Dtest='ConsoleFooterBlockTest,TerminalInputStreamTest,TerminalProgress*Test,TransientProgressFooterControllerTest'` → exit 0; surefire: ConsoleFooterBlockTest 8/8, TerminalInputStreamTest 6/6, all TerminalProgress*Test green, TransientProgressFooterControllerTest 21/21, 0 failures/errors.
  - `mvn -B -ntp -f core/pom.xml -q test -Dtest='ConsoleFooterCompositionTest,TerminalFooterLineValidatorTest,ConsoleFooterBlockTest'` → ConsoleFooterCompositionTest 32/32, TerminalFooterLineValidatorTest 6/6, ConsoleFooterBlockTest 8/8 — legacy single-line lease/byte behavior fully preserved.
- Implementer's full-suite claim (477 tests green) reused as reported evidence; focused suites independently re-run green.

## Findings by review point

1. **Lease semantics — PASS.** Single static `ACTIVE_FOOTER_OWNER` + `FOOTER_LEASE_LOCK` unchanged. `renderFooterBlock` rejects a foreign live owner (`footerIsOwnedByAnotherSession` → WARNING, no state mutation); stale-lease reclaim (`fetchLeaseOwnerAlive` false) now also clears `footerLineColoredText`/`footerLineActive` and calls `setFooterBlock(null)` before installing the new owner — strictly better than before. `commitFooterBlockInternal` preserves the same ownership check; foreign commit rejected without touching stored block (test `testFooterBlockLeaseRejectsForeignOwner` asserts block identity retained). Invalid-args commit calls `releaseFooterLease(resolvedFooterOwner)` — releases only when the caller actually owns the lease, then returns "Wrong input args." (test `testCommitFooterBlockWithInvalidArgsStillReleasesLease`). Owner-only `commitFooterBlock(Object)` routes through the same internal path, so it cannot steal a foreign live lease.
2. **Block lifecycle — PASS.** `TERMINAL_INPUT_STREAM.setFooterBlock(footerBlock)` is called inside the lease critical section before the repaint decision. `setFooterBlock(null)` is present at every footer-teardown site: `commitFooterBlockInternal` (line ~1036), `releaseFooterLease` (~480), `restoreConsole` (~239), and stale-reclaim in `renderFooterBlock` (~360). All four `footerLineActive = false` sites are paired with a block clear — no path leaves a stale block drawable. `clearConsole` correctly keeps the block (footer stays live).
3. **Single-line byte-equivalence — PASS.** `renderFooterLine`/`commitFooterLine` delegate via `toFooterBlock` (singleton list). For a 1-row block, `appendProgressRowsUnsafe` emits the identical `\n`-separator logic and `progressRowsDrawn = 1` reproduces the old `footerLineDrawn` erase math. Verified by `testSingleLineRenderDelegatesAsOneRowBlock` (byte-identical output vs explicit 1-row block) and the untouched 32-test `ConsoleFooterCompositionTest` suite. Cosmetic delta: success/warning log strings now say "footer block" instead of "footer line" on the delegated path — acceptable, non-blocking.
4. **Validation — PASS.** `validateFooterBlock` (placed in VALIDATORS section after getters) rejects null block, empty line list, and runs `validateStructure` + `validateWidth` per line; `TerminalFooterBlock`'s constructor additionally rejects null/empty/null-element lists. Invalid render writes nothing and stores nothing (test asserts zero output bytes).
5. **Lock ordering — PASS.** All block paths keep `synchronized(this)` → `synchronized(FOOTER_LEASE_LOCK)`; `TerminalInputStream.setFooterBlock`/`fetchFooterBlock` synchronize on `CONSOLE_CONTROLLER`, which is the same `this` monitor (reentrant) — a leaf acquisition, no new ordering, no deadlock path vs `TerminalInputStream`.
6. **Style — PASS.** Validators after getters/setters, helpers (`toFooterBlock`, `commitFooterBlockInternal`) in TOOLS section, `ProcessingResult<T>` returns with `LogStatus` discipline, one-param-per-line signatures, import sections ordered, comments match file conventions. `commitFooterBlockInternal` correctly returns meaningful payloads.
7. **Test quality — PASS.** 8 tests cover: N-row root→leaf draw, erase count on log write (`\u001B[2A` for 3 rows), commit erase + lease release + re-acquire, foreign-owner render/commit rejection with block identity check, single↔block byte equivalence, invalid-block rejection (null/empty/over-wide), invalid-commit lease release, owner-only commit. `@AfterEach` lease cleanup handles the static lease correctly.

## Non-blocking observations

- `commitFooterBlock(Object footerOwner)` (owner-only commit) is additive beyond plan §2's listed signatures, but is a reasonable enabler for CORE-05's composite display (final commit without re-supplying payload). It cannot bypass lease ownership.
- `commitFooterBlock(null)` literal resolves to the `(TerminalFooterBlock)` overload (more specific) → validation failure path → lease release attempt + "Wrong input args." — safe.
- `footerWasDeactivated` now also counts a stored-but-inactive block (`fetchFooterBlock() != null`); consistent with the widened state model, no behavioral regression.
- `footerLineColoredText` exposes the leaf (last) line for single-line getter compatibility — deliberate, commented, and test-asserted.

## Blocking findings

None.

## Follow-up

No second review pass required for CORE-03. CORE-05+ should call `renderFooterBlock`/`commitFooterBlock(block, owner)`/`commitFooterBlock(owner)` and rely on `TerminalInputStream.fetchFooterBlock()` for the stored payload.
