# NET-03 review — Detailed error messages + retry/progress wiring (round 1)

- Step: NET-03 (implementation), depends_on NET-02 (APPROVED)
- Review round: 1 — Date: 2026-12-15
- Reviewer: independent subagent review

## Verdict: APPROVED

## Evidence inspected

- Plan spec: `plan/execution-management/sections/03-network-adapter.md` §1.3 (message
  contract), §1.4 (progress bars), Step NET-03 acceptance; `sections/13` §4 (CNV-02
  owns MESSAGE→WARNING flip of the retry message).
- Implementation: `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java`
  (full read, 664 lines), `NetworkRequestStage.java`, `HttpResponseBodyReaderModule.java`,
  `BufferedHttpResponse.java`.
- Tests: `core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestFailureClassificationTest.java`
  (514 lines, 14 tests), `NetworkRequestSenderModuleTest.java` (6 tests).
- APIs verified against: `ProcessingResult` (`errorWithoutOutput`/`successWithoutOutput`
  signatures, lines 144–211 — no Throwable overload on WithoutOutput variants),
  `LxProgressControllerInt`/`LxProgressSessionInt` (implicit innermost-parent attach
  documented on the interface), `TerminalProgressRunnerModule.finalizeProgress`
  (rules mirrored), `ModuleManager.get/set/initTerminalProgressController`.
- Commands run by reviewer:
  - `git status --short` + `git log` — HEAD `295d4cd`, branch `2.0.0-beta-01`, no commits;
    NET-03 scope = `tools/network/**` + mirroring test + STATUS.md only.
  - `grep -rn "catch (Exception" core/src/{main,test}/.../tools/network/` → 0 hits.
  - `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 618,
    Failures: 0, Errors: 0, Skipped: 0** (~23s), jar built. Surefire:
    NetworkRequestFailureClassificationTest 14/14, NetworkRequestSenderModuleTest 6/6.

## Acceptance criteria check

1. **§1.3 message contract** — `buildFailureMessage` (lines 314–330) emits exactly
   `HTTP request failed at stage [<kebab-tag>], attempt [N/M], target [<sanitized>].
   <Local|Remote|Unclassified> cause [<Class>: <msg>]. <retry note>` with the three
   retry-note variants (`Retry scheduled in [X] ms.` / `Retrying immediately.` /
   `No retry will follow; this was the last attempt.`). Scope via `describeCause`:
   `InterruptedException` + `java.util.concurrent.TimeoutException` → Local; all
   network-stack causes → Remote; unmatched chain → `Unclassified cause [...]` at
   EXCEPTION. Matches the step's claimed contract (superset of the §1.3 example,
   which §1.3 itself requires to identify "local vs remote cause").
2. **Sanitization** — `sanitizeUri` (URI parse, rebuilds scheme://host[:port]/path —
   userinfo/query/fragment structurally dropped) + `scrubRawUri` fallback on
   URISyntaxException (strips `?`/`#` tail and `user@` authority prefix). Test
   `testTargetIsSanitizedOfUserInfoAndQuery` asserts `target [http://unit.test:8080/path]`
   and absence of `secret`/`abc123`/`user:`.
3. **Progress wiring §1.4** — `startRequestProgress` uses the 3-arg
   `startStepProgress(name, totalSteps, description)` overload whose interface
   contract attaches to the innermost live session (correct for a non-engine call
   site; explicit-parent overloads are for engine internals). Name
   `http-request-<host>` via `resolveProgressHost` (fallback `"target"`). Silent
   skip on null controller / failed start / RuntimeException. `advanceRequestProgress`
   per loop iteration; `finalizeRequestProgress` in `finally` mirrors
   `TerminalProgressRunnerModule.finalizeProgress` (interrupted-state →
   `completeInterrupted`, failure → `completeFailed`, success → `complete`) plus a
   justified `[interrupted]`-tag fallback for consumed interrupt flags.
4. **Retry semantics** — `classifyFailure` now always returns `errorWithoutOutput`
   (per-attempt quiet); `toFinalResult` promotes the last-attempt/interrupt result
   to a single printed `error` (keeps stackTrace for send-window causes via the
   `(LogStatus, String, Throwable)` overload). Intermediate attempts `continue`
   silently; body-read path fully quiet internally (`successWithoutOutput`/
   `errorWithoutOutput`), wrapper propagates logStatus + message so tags survive.
   Last-attempt classified result still returned (NET-02 semantics preserved).
5. **NET-02 observations absorbed** — body-read interrupt early-return now goes
   through `toFinalResult` so `[interrupted]` survives; body-stall tagged
   `Local cause [body-stall: ...]` at `[body-read]`; unused imports removed (own
   grep of import block — all remaining imports used).
6. **Scope** — no docs produced (DOC-07 owns); `ProcessingResult` untouched
   (body-read stackTrace limitation correctly flagged, cannot be fixed inside
   touches). `git status` shows only network sources/tests/STATUS.md for this step.
7. **Tests real** — new assertions cover stage+attempt+target+scope+retry-note,
   `[3/3]` exhaustion, `[2/2]` last-attempt, userinfo/query sanitization,
   interrupt Local-cause + flag restore, and a recording
   `LxProgressControllerInt`/`LxProgressSessionInt` fake verifying
   `http-request-unit.test`, totalSteps=2, advanceStep×2, completeFailed×1, with
   ModuleManager controller save/restore in `@AfterEach`.
8. **Style** — no `catch (Exception)` in tools/network; only `catch (RuntimeException)`
   safety nets + specific catches; ProcessingResult returns throughout; 4-space
   indent, `catch`/`else` on new lines; stage vocabulary documented in
   `NetworkRequestStage` + module class comment for DOC-07; no Javadoc/Lombok/
   records/`var`/streams in main code.

## Findings

No blocking findings.

## Non-blocking observations

1. `sleepBeforeRetry` still emits `LogStatus.MESSAGE` per retry — correct per
   sequencing: sections/13 §4 assigns the MESSAGE→WARNING conversion to CNV-02
   (`depends_on [CNV-01, NET-01]`), and the message was enriched (target+attempt)
   rather than left stale.
2. Body-read failures carry no stackTrace (`errorWithoutOutput` has no Throwable
   overload; `ProcessingResult` is outside touches). Documented by implementer;
   message detail is complete. Acceptable.
3. `sanitizeUri` on opaque/non-hierarchical URIs (e.g. `mailto:`) yields a
   cosmetic `scheme://` artifact; http(s) request targets are unaffected.
4. Plan §1.4 assumed the progress controller "returns error result when
   unavailable"; current `TerminalProgressControllerModule` instead falls back to
   `SimpleTerminalProgressRendererModule` and creates sessions. Headless render
   behavior is progress-subsystem scope (FND/CNV steps); the sender side correctly
   silent-skips on null controller and failed start, and never logs progress
   failure as request failure.
5. Test file uses lambdas (`Executor.submit`, thread factory) — consistent with
   existing test conventions in this repo (other test classes do the same);
   main code stays lambda-free.

## Follow-up

No further review pass required for NET-03. Next step: NET-04 (failure-matrix
verification, tests stage).
