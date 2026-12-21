# Review r2 — ur-10 (log event model + interception SPI)

**Verdict: APPROVED** — the r1 F1 fix is complete and accurate. The
canonical enumeration reproduces exactly, every emission site carries an
explicit verdict, the §2.2 machinery split is correct, and the three r1
watch items are pinned in Javadoc without signature changes.

## Independent re-verification

### 1. Enumeration re-run

```
grep -rEn 'System\.(out|err)\.(print|println|printf|write|flush|append)' \
  core/src/main/java --include='*.java'
```

Result: **29 sites / 10 files** — matches the doc's claimed canonical
count exactly. Per-file breakdown matches §2.1 row-for-row:

| sites | file | doc row |
|---|---|---|
| 10 | EditEnvironmentVariableCommand | 10 ✓ |
| 4 | TerminalModule (:351,:365,:422,:424) | 4 ✓ |
| 4 | EnvVarInspectCommand | 4 ✓ |
| 2 | LogOutputModule (:149,:166) | 2 ✓ |
| 2 | ConsoleLogSinkModule (:15,:17) | 2 ✓ |
| 2 | LogsAuditCommand (:282,:296) | 2 ✓ |
| 2 | ClearCommand (:24,:25) | 2 ✓ |
| 1 | RuntimeDegradedModeModule (:75) | 1 ✓ |
| 1 | TerminalProgressModule (:486) | 1 ✓ |
| 1 | LoadNetworkSecretsCommand (:18) | 1 ✓ |

All 29 matches are executable code — none sit inside `//` or block
comments (each was eyeballed in context; e.g. `RuntimeDegradedModeModule:75`
is the catch-`Throwable` fallback emitting the preallocated
`EMERGENCY_OUT_OF_MEMORY_LINE` constant, `RuntimeDegradedModeModule:31`).

Pattern-coverage check for emission sites the canonical regex might
miss:

- `printStackTrace` — zero hits in `core/src/main/java`.
- `System.console()` — two hits (`TerminalProgressRendererResolverModule:45`,
  `ConsoleControllerModule:169`), both null-check capability probes, not
  emission; correctly out of scope.
- `System.out.append` / `printf` / `write` chains — none exist beyond the
  29; the alternation covers them anyway.
- Bare stream references — enumerated separately in §2.2 (below).

The grep pattern is now stated verbatim in the doc, so ur-12 can
reproduce the enumeration exactly (r1 F1 sub-requirement satisfied).

### 2. log-channel-inventory.md disposition check

- **§2.1** — every one of the 29 emission sites has a row with file,
  count, category and verdict. `RuntimeDegradedModeModule:75` is present
  with an honest **FORBIDDEN** verdict framed as a deliberate
  last-resort exception (preallocated constant, fires only when the OOM
  report itself failed, must allocate nothing) — verified against the
  code: the constant is `static final String` (:31), the call sits in a
  nested `catch (Throwable)` after `emergencyReporter.report` fails.
  This is the correct disposition, not a loophole.
- **§2.2 machinery table** — spot-verified every count:
  - `TerminalSessionCaptureControllerModule`: 4 stream refs
    (:199,:200,:278,:281) + 4 `setOut/setErr` (:204,:205,:279,:282) ✓
  - `TransientProgressFooterControllerModule`: 5 refs
    (:364,:371,:372,:422,:425) + 4 `setOut/setErr` (:390,:393,:423,:426) ✓
    — and confirmed no direct `System.*.print*` hides behind them
    (renders go through wrapped stream fields).
  - `ConsoleControllerModule`: 1 ctor hand-off (:97, includes `System.in`
    as documented) + 4 `setOut/setErr` (:183,:184,:218,:219) ✓
  - `TerminalProgressRendererResolverModule:59` bare `System.out` ctor
    arg ✓ — the r1 borderline case is now dispositioned.
- **Comment-only mentions** — all real comment hits are listed
  (LogOutputModule :23/:128, RuntimeDegradedModeModule :18,
  TerminalSessionCapture :21/:623, FileLogSinkModule :224,
  TransientProgress :367/:421). See nit N1 below.
- **§4 summary** — consistent with §1/§2 verdicts; no contradictions.
- `stage1-inventory.md` §2.4 carries the SUPERSEDED banner pointing at
  the canonical catalog with the corrected 29/10 figure ✓.

### 3. Javadoc watch items on the contracts

The three r1 non-blocking watch items are pinned, accurately, in Javadoc
— no signature changes (the four stage interfaces are new files;
the pre-existing `LxLoggerInt`/`LxLogSinkInt` diffs remain comment-only
per r1 verification):

- **Suppressed-flag / quiet producers** → `LxLogEventGeneratorInt` class
  Javadoc: "Quiet producers (`*WithoutOutput` fabrics) bypass generation
  entirely — output suppression is decided BEFORE an event exists, so
  `LogEvent` carries no suppressed flag" — accurate and resolves the
  ur-11 design question.
- **Interceptor ordering** → `LxLogInterceptorInt` class Javadoc:
  `getInterceptorId()` "is an identity/diagnostics key, NOT an ordering
  key: chain order is defined by the pipeline wiring" — accurate.
- **Route hint / per-event targeting** → `LxLogRouterInt.route` Javadoc:
  "`LogEvent` carries no route hint — per-event route targeting … is
  router-internal policy … extend this contract rather than overloading
  `routeKey` semantics" — accurate and gives ur-11 the escape hatch.

## ur-12 readiness

Yes — an agent can disposition every site from this artifact alone:
§2.1 gives per-file counts, representative line numbers, categories and
explicit verdicts (STREAM-LEVEL-ONLY with the "ur-12 confirms" caveat,
NEEDS-UR-11 pointers to §1.4/§1.5, and the single FORBIDDEN exception);
§2.2 covers every non-emission `System.out/err` touchpoint including the
bare-reference cases r1 flagged; the closing paragraph states the
disposition rules. No site requires re-auditing.

## Non-blocking nit

- **N1:** `LxLogRouterInt.java:27` contains a Javadoc `{@code System.out}`
  mention that is absent from the §2.2 comment-only list (the other seven
  comment hits are all listed). It is inside Javadoc text, not a `//`
  comment, and the actionable emission/machinery enumerations are
  complete — cosmetic completeness only. Fix opportunistically if the doc
  is touched again; does not block.

## Files/commands

- Re-ran the canonical grep over `core/src/main/java` (29/10 confirmed),
  plus `printStackTrace`/`System.console()`/`System\.(out|err)\b`
  sweeps; read `log-channel-inventory.md`, `stage1-inventory.md` §2.4,
  the four `interfaces/logging/LxLog*Int.java` contracts, `LogEvent.java`,
  and `RuntimeDegradedModeModule.java` :31,:60-80.
- No files modified except this review.
